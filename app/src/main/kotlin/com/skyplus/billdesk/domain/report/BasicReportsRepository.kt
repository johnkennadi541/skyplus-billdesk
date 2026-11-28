package com.skyplus.billdesk.domain.report

import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.dao.ItemSalesRow
import com.skyplus.billdesk.data.local.entity.BillEntity
import com.skyplus.billdesk.data.local.entity.EventLogEntity
import org.json.JSONObject

data class EndOfDayReport(val bills: Int, val salesPaise: Long, val taxPaise: Long, val discountPaise: Long, val collectedPaise: Long)
data class CancellationRow(val eventType: String, val aggregateId: String, val occurredAtEpochMillis: Long, val detail: String)

class BasicReportsRepository(private val dao: KitchenPosDao) {
    suspend fun endOfDay(startMillis: Long, endMillis: Long): EndOfDayReport {
        require(startMillis < endMillis)
        val bills: List<BillEntity> = dao.billsInRange(startMillis, endMillis)
        return EndOfDayReport(bills.size, bills.sumOf { it.grandTotalPaise }, bills.sumOf { it.taxPaise },
            bills.sumOf { it.discountPaise }, bills.sumOf { it.paidPaise })
    }

    suspend fun itemSales(startMillis: Long, endMillis: Long): List<ItemSalesRow> = dao.itemSales(startMillis, endMillis)

    /** Cancellation report is sourced from immutable priority cancellation events, not deleted rows. */
    suspend fun cancellations(): List<CancellationRow> = dao.cancellationEvents().map { event: EventLogEntity ->
        val detail = runCatching { JSONObject(event.payloadJson).toString() }.getOrDefault(event.payloadJson)
        CancellationRow(event.eventType, event.aggregateId, event.occurredAtEpochMillis, detail)
    }
}
