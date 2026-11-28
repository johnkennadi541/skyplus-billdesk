package com.skyplus.billdesk.domain.kds

import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import java.util.UUID

/** State is a projection over immutable KOT status/cancellation events. */
enum class KdsItemStatus { PENDING, PREPARING, READY, CANCELLED }

data class KdsTicketLine(
    val line: OrderLineEntity,
    val status: KdsItemStatus
)

data class KdsTicket(
    val orderId: String,
    val tableOrToken: String,
    val stationId: String,
    val stationName: String,
    val lines: List<KdsTicketLine>
)

data class KitchenStationLoad(
    val stationId: String,
    val stationName: String,
    val pendingItemCount: Int,
    val pendingKotCount: Int,
    val staffCount: Int,
    val etaMinutes: Int
)

object LoadBasedEta {
    /**
     * ETA = sum(pending quantity * item prep minutes) / staff count.
     * Missing item overrides use the station's configured average prep seconds.
     * Ready/cancelled items are excluded and at least one active staff member is assumed.
     */
    fun estimateMinutes(
        station: KitchenStationEntity,
        pendingLines: List<OrderLineEntity>,
        itemPrepMinutes: Map<String, Int> = emptyMap()
    ): Int {
        val staff = station.activeStaffCount.coerceAtLeast(1)
        val fallbackMinutes = (station.averagePrepSeconds.coerceAtLeast(0) + 59) / 60
        val workloadMinutes = pendingLines
            .filter { it.status != "CANCELLED" }
            .sumOf { line ->
                val prepMinutes = itemPrepMinutes[line.menuItemId] ?: fallbackMinutes
                prepMinutes.coerceAtLeast(0).toLong() * line.quantity.coerceAtLeast(0)
            }
        if (workloadMinutes == 0L) return 0
        return ((workloadMinutes + staff - 1) / staff).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

internal fun stableKdsEventId(): String = UUID.randomUUID().toString()
