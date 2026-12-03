package com.skyplus.billdesk.ui.history

import com.skyplus.billdesk.data.db.entity.BillEntity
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
    fun of(bills: List<BillEntity>, zone: ZoneId = ZoneId.systemDefault()): DaySummary {
      val live = bills.filter { it.voidedAtEpochMillis == null }
      val cash = live.filter { it.paymentMode == "CASH" }
      return DaySummary(
        billCount = live.size,
        voidedCount = bills.size - live.size,
        grossPaise = live.sumOf { it.grandTotalPaise },
        discountPaise = live.sumOf { it.discountPaise },
        taxPaise = live.sumOf { it.taxPaise },
        cashPaise = cash.sumOf { it.grandTotalPaise },
        digitalPaise = live.sumOf { it.grandTotalPaise } - cash.sumOf { it.grandTotalPaise },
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
