package com.skyplus.billdesk.data.repository

import androidx.room.withTransaction
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.EventLogEntity
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.domain.kds.KdsItemStatus
import com.skyplus.billdesk.domain.kds.KdsTicket
import com.skyplus.billdesk.domain.kds.KdsTicketLine
import com.skyplus.billdesk.domain.kds.KitchenStationLoad
import com.skyplus.billdesk.domain.kds.LoadBasedEta
import com.skyplus.billdesk.domain.kds.stableKdsEventId
import org.json.JSONObject
import java.util.UUID

/** Basic KDS projections backed by order lines and immutable status events. */
class KitchenDisplayRepository(
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val deviceId: String,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    init { require(deviceId.isNotBlank()) }

    suspend fun load(): Pair<List<KitchenStationLoad>, List<KdsTicket>> {
        val stations = dao.getActiveStations()
        val orders = dao.openOrders()
        val allLines = orders.flatMap { dao.allOrderLines(it.id) }
        val eventsByOrder = orders.associate { order -> order.id to dao.eventsForAggregate(order.id) }
        val tickets = orders.flatMap { order ->
            val lines = allLines.filter { it.orderId == order.id }
            val orderEvents = eventsByOrder[order.id].orEmpty()
            val byStation = lines.groupBy { it.stationId }
            byStation.mapNotNull { (stationId, stationLines) ->
                val station = stations.firstOrNull { it.id == stationId } ?: return@mapNotNull null
                KdsTicket(
                    orderId = order.id,
                    tableOrToken = order.tableNumber ?: "Takeaway ${order.id.take(8)}",
                    stationId = station.id,
                    stationName = station.displayName,
                    lines = stationLines.map { line -> KdsTicketLine(line, resolveStatus(line, orderEvents)) }
                )
            }
        }.sortedWith(compareBy<KdsTicket> { it.stationName }.thenBy { it.orderId })

        val loads = stations.map { station ->
            val stationTickets = tickets.filter { it.stationId == station.id }
            val pending = stationTickets.flatMap { it.lines }
                .filter { it.status == KdsItemStatus.PENDING || it.status == KdsItemStatus.PREPARING }
            KitchenStationLoad(
                stationId = station.id,
                stationName = station.displayName,
                pendingItemCount = pending.sumOf { it.line.quantity },
                pendingKotCount = pending.map { it.line.orderId }.distinct().size,
                staffCount = station.activeStaffCount.coerceAtLeast(1),
                etaMinutes = LoadBasedEta.estimateMinutes(station, pending.map { it.line })
            )
        }
        return loads to tickets
    }

    /** State transitions are appended as events. Cancellation delegates to priority-100 cancellation flow. */
    suspend fun setItemStatus(lineId: String, target: KdsItemStatus) {
        require(target != KdsItemStatus.CANCELLED) { "Use cancelItem so cancellation receives priority 100" }
        database.withTransaction {
            val line = requireNotNull(dao.orderLineById(lineId)) { "KOT line not found" }
            check(line.status != "CANCELLED") { "Cancelled lines cannot be reopened" }
            val order = requireNotNull(dao.orderById(line.orderId)) { "Order not found" }
            check(order.status == "OPEN") { "Only open orders appear on the KDS" }
            val events = dao.eventsForAggregate(order.id)
            check(resolveStatus(line, events) != KdsItemStatus.CANCELLED) { "Cancellation takes precedence" }
            val current = resolveStatus(line, events)
            check(isAllowedTransition(current, target)) { "Invalid KDS transition: $current → $target" }
            val now = nowMillis()
            dao.appendNextEvent(
                deviceId = deviceId,
                eventId = UUID.randomUUID().toString(),
                eventType = "KOT_STATUS_CHANGED",
                aggregateType = "ORDER",
                aggregateId = order.id,
                occurredAtEpochMillis = now,
                payloadJson = JSONObject().put("lineId", lineId).put("status", target.name).toString()
            )
        }
    }

    suspend fun cancelItem(lineId: String, kitchenPosRepository: KitchenPosRepository) {
        // Existing repository appends ITEM_CANCELLED at priority 100 and marks the projection CANCELLED.
        kitchenPosRepository.cancelItem(lineId)
    }

    private fun resolveStatus(line: OrderLineEntity, events: List<EventLogEntity>): KdsItemStatus {
        if (line.status == "CANCELLED") return KdsItemStatus.CANCELLED
        val cancellation = events.any { event ->
            (event.eventType == "ORDER_CANCELLED" || event.eventType == "ITEM_CANCELLED") &&
                (event.eventType == "ORDER_CANCELLED" || runCatching {
                    JSONObject(event.payloadJson).optString("lineId") == line.id
                }.getOrDefault(false))
        }
        if (cancellation) return KdsItemStatus.CANCELLED
        val latest = events.asSequence()
            .filter { it.eventType == "KOT_STATUS_CHANGED" }
            .filter { runCatching { JSONObject(it.payloadJson).optString("lineId") == line.id }.getOrDefault(false) }
            .maxWithOrNull(compareBy<EventLogEntity> { it.occurredAtEpochMillis }.thenBy { it.deviceId }.thenBy { it.sequence })
        return latest?.let { runCatching { KdsItemStatus.valueOf(JSONObject(it.payloadJson).getString("status")) }.getOrNull() }
            ?: KdsItemStatus.PENDING
    }

    private fun isAllowedTransition(current: KdsItemStatus, target: KdsItemStatus): Boolean = when (current) {
        KdsItemStatus.PENDING -> target == KdsItemStatus.PREPARING
        KdsItemStatus.PREPARING -> target == KdsItemStatus.READY
        KdsItemStatus.READY, KdsItemStatus.CANCELLED -> false
    }
}
