package com.skyplus.billdesk.sync.local

import androidx.room.withTransaction
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.EventLogEntity
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.MenuCategoryEntity
import com.skyplus.billdesk.data.local.entity.MenuItemEntity
import com.skyplus.billdesk.data.local.entity.MenuItemTranslationEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.data.local.entity.TableLeaseEntity
import org.json.JSONObject
import java.util.UUID

data class SyncMergeResult(
    val insertedEvents: Int,
    val duplicateEvents: Int,
    val missingSequencesFetched: Int,
    val conflicts: List<String>,
    val cancellationsApplied: Int,
    val lastSequenceByDevice: Map<String, Long>
)

/** Inserts remote facts unchanged and rebuilds/advances local read projections transactionally. */
class LocalEventMerger(
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val localDeviceId: String,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    suspend fun exchange(remote: LocalSyncProtocol.Snapshot): SyncMergeResult = database.withTransaction {
        val before = dao.allEvents(LocalSyncProtocol.MAX_EVENTS_PER_FRAME)
        val knownKeys = before.mapTo(HashSet()) { it.deviceId to it.sequence }
        val incoming = remote.events.distinctBy { it.deviceId to it.sequence }
        var inserted = 0
        var duplicate = 0
        val missing = incoming.count { event ->
            val priorMax = before.asSequence().filter { it.deviceId == event.deviceId }.maxOfOrNull { it.sequence } ?: 0L
            event.sequence > priorMax + 1
        }
        incoming.sortedWith(compareBy<EventLogEntity> { it.deviceId }.thenBy { it.sequence }).forEach { event ->
            require(event.deviceId != localDeviceId || event.sequence <= (before.filter { it.deviceId == localDeviceId }.maxOfOrNull { it.sequence } ?: 0L)) {
                "Peer attempted to introduce events under this device identity"
            }
            if (dao.appendRemoteEvent(event)) inserted++ else duplicate++
        }
        val merged = dao.allEvents(LocalSyncProtocol.MAX_EVENTS_PER_FRAME)
        val cancellations = merged.filter { it.eventType == "ORDER_CANCELLED" || it.eventType == "ITEM_CANCELLED" }
            .sortedWith(compareBy<EventLogEntity> { it.priority }.thenBy { it.occurredAtEpochMillis }.thenBy { it.deviceId }.thenBy { it.sequence })
        val conflicts = mutableListOf<String>()
        val now = nowMillis()
        mergeTableLeases(remote.leases, now, conflicts)

        // First apply LWW configuration projections. The immutable log is the timestamp source.
        merged.filter { it.aggregateType in setOf("KITCHEN_STATION", "MENU_CATEGORY", "MENU_ITEM") }
            .groupBy { it.aggregateType to it.aggregateId }
            .values.forEach { group ->
                val winner = group.maxWithOrNull(compareBy<EventLogEntity> { it.occurredAtEpochMillis }
                    .thenBy { it.deviceId }.thenBy { it.sequence }) ?: return@forEach
                try { applyConfigurationEvent(winner) } catch (failure: Exception) {
                    conflicts += "Configuration ${winner.aggregateId}: ${failure.message ?: "projection rejected"}"
                }
            }

        // Replay order creation and item changes in deterministic device sequence order.
        merged.filter { it.aggregateType == "ORDER" && it.eventType !in CANCELLATION_TYPES }
            .sortedWith(compareBy<EventLogEntity> { it.deviceId }.thenBy { it.sequence })
            .forEach { event ->
                try { applyOrderEvent(event) } catch (failure: Exception) {
                    conflicts += "Order ${event.aggregateId}: ${failure.message ?: "projection rejected"}"
                }
            }

        // Cancellation is monotonic and takes precedence regardless of wall-clock order.
        cancellations.forEach { event ->
            val payload = JSONObject(event.payloadJson)
            when (event.eventType) {
                "ORDER_CANCELLED" -> {
                    val orderId = payload.optString("orderId", event.aggregateId)
                    dao.cancelActiveOrderLines(orderId)
                    dao.setOrderStatus(orderId, "CANCELLED", event.occurredAtEpochMillis)
                }
                "ITEM_CANCELLED" -> payload.optString("lineId").takeIf(String::isNotBlank)?.let(dao::markOrderLineCancelled)
            }
        }
        val perDevice = merged.groupBy { it.deviceId }.mapValues { (_, rows) -> rows.maxOf { it.sequence } }
        SyncMergeResult(inserted, duplicate, missing, conflicts.distinct(), cancellations.size, perDevice)
    }

    private suspend fun applyConfigurationEvent(event: EventLogEntity) {
        val payload = JSONObject(event.payloadJson)
        when (event.eventType) {
            "STATION_SAVED" -> dao.upsertStations(listOf(KitchenStationEntity(
                id = payload.getString("id"), code = payload.getString("code"),
                displayName = payload.getString("displayName"), languageTag = payload.optString("languageTag", "en"),
                sortOrder = payload.optInt("sortOrder", 0), averagePrepSeconds = payload.optInt("averagePrepSeconds", 600),
                activeStaffCount = payload.optInt("activeStaffCount", 1), isActive = payload.optBoolean("isActive", true)
            )))
            "CATEGORY_SAVED" -> dao.upsertCategories(listOf(MenuCategoryEntity(
                payload.getString("id"), payload.getString("name"), payload.optInt("sortOrder", 0), payload.optBoolean("isActive", true)
            )))
            "MENU_ITEM_SAVED" -> {
                val item = MenuItemEntity(payload.getString("id"), payload.getString("code"), payload.getString("name"),
                    payload.getString("categoryId"), payload.getString("stationId"), payload.getLong("pricePaise"),
                    payload.optInt("taxBasisPoints", 0), payload.optBoolean("isActive", true), event.occurredAtEpochMillis)
                dao.upsertMenuItems(listOf(item))
                val translationsObject = payload.optJSONObject("translations")
                if (translationsObject != null) {
                    val translations = listOf("ta", "hi", "en", "ne").mapNotNull { language ->
                        translationsObject.optString(language).takeIf(String::isNotBlank)
                            ?.let { MenuItemTranslationEntity(item.id, language, it) }
                    }
                    if (translations.isNotEmpty()) dao.upsertTranslations(translations)
                }
            }
        }
    }

    private suspend fun applyOrderEvent(event: EventLogEntity) {
        val payload = JSONObject(event.payloadJson)
        when (event.eventType) {
            "ORDER_CREATED" -> {
                val id = payload.getString("orderId")
                if (dao.orderById(id) == null) {
                    val timestamp = event.occurredAtEpochMillis
                    dao.upsertOrder(RestaurantOrderEntity(id, payload.getString("orderType"),
                        payload.optString("tableNumber").takeIf(String::isNotBlank), "OPEN", timestamp, timestamp))
                }
            }
            "ITEM_ADDED" -> {
                val lineId = payload.getString("lineId")
                if (dao.orderLineById(lineId) == null) {
                    dao.upsertOrderLine(OrderLineEntity(lineId, event.aggregateId, payload.getString("menuItemId"),
                        payload.getString("stationId"), payload.getString("name"), payload.getLong("unitPricePaise"),
                        payload.getInt("quantity"), payload.optString("note"), "ACTIVE"))
                }
            }
            "QUANTITY_CHANGED" -> {
                val lineId = payload.getString("lineId")
                val current = dao.orderLineById(lineId)
                if (current != null && current.status != "CANCELLED") {
                    dao.upsertOrderLine(current.copy(quantity = payload.getInt("newQuantity")))
                }
            }
        }
    }

    private suspend fun mergeTableLeases(remote: List<TableLeaseEntity>, now: Long, conflicts: MutableList<String>) {
        remote.filter { it.expiresAtEpochMillis > now }.forEach { incoming ->
            val current = dao.allTableLeases().firstOrNull { it.tableNumber == incoming.tableNumber }
            if (current == null || current.expiresAtEpochMillis <= now) {
                dao.upsertTableLease(incoming)
            } else if (current.ownerDeviceId != incoming.ownerDeviceId) {
                conflicts += "Table ${incoming.tableNumber} lease conflict: ${current.ownerDeviceId} vs ${incoming.ownerDeviceId}"
                val winner = when {
                    incoming.expiresAtEpochMillis > current.expiresAtEpochMillis -> incoming
                    incoming.expiresAtEpochMillis < current.expiresAtEpochMillis -> current
                    incoming.ownerDeviceId < current.ownerDeviceId -> incoming
                    else -> current
                }
                dao.upsertTableLease(winner)
            } else if (incoming.expiresAtEpochMillis > current.expiresAtEpochMillis) {
                dao.upsertTableLease(incoming)
            }
        }
    }

    companion object { private val CANCELLATION_TYPES = setOf("ORDER_CANCELLED", "ITEM_CANCELLED") }
}
