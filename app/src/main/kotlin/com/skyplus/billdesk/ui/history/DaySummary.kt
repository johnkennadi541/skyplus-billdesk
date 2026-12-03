package com.skyplus.billdesk.ui.history

import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What the day did, from the bills that were saved.
 *
 * Voided bills are counted separately and never added to the takings: a voided bill
 * is still evidence that something went wrong, so hiding it would hide the thing
 * the owner most needs to see.
 */
data class DaySummary(
  val billCount: Int,
  val voidedCount: Int,
  val grossPaise: Long,
  val discountPaise: Long,
  val taxPaise: Long,
  val cashPaise: Long,
  val digitalPaise: Long,
) {
  val averageBillPaise: Long get() = if (billCount == 0) 0L else grossPaise / billCount

  companion object {
    /**
     * Summarises [bills]. [zone] decides where the day starts, which matters: a
     * bill at 00:30 belongs to the next day, and a till that closes at 1 a.m. must
     * still see it in the day it traded.
     */
    fun of(
      bills: List<BillEntity>,
      paymentsByBill: Map<Long, List<PaymentEntity>> = emptyMap(),
      zone: ZoneId = ZoneId.systemDefault(),
    ): DaySummary {
      val live = bills.filter { it.voidedAtEpochMillis == null }
      val liveIds = live.map { it.id }.toSet()

      // A bill paid part cash and part UPI cannot be classified by its paymentMode
      // string, so the split is read from the payment rows when they are available.
      val rows = paymentsByBill.filterKeys { it in liveIds }.values.flatten()
      val cashPaise =
        if (rows.isNotEmpty()) {
          rows.filter { it.mode == "CASH" }.sumOf { it.amountPaise }
        } else {
          live.filter { it.paymentMode == "CASH" }.sumOf { it.grandTotalPaise }
        }
      val gross = live.sumOf { it.grandTotalPaise }

      return DaySummary(
        billCount = live.size,
        voidedCount = bills.size - live.size,
        grossPaise = gross,
        discountPaise = live.sumOf { it.discountPaise },
        taxPaise = live.sumOf { it.taxPaise },
        cashPaise = cashPaise,
        digitalPaise = gross - cashPaise,
      )
    }

    /** The inclusive millisecond range of the day that [nowMillis] falls in. */
    fun dayRange(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LongRange {
      val start = Instant.ofEpochMilli(nowMillis).atZone(zone).truncatedTo(ChronoUnit.DAYS)
      val startMillis = start.toInstant().toEpochMilli()
      val endMillis = start.plusDays(1).toInstant().toEpochMilli() - 1
      return startMillis..endMillis
    }
  }
}
