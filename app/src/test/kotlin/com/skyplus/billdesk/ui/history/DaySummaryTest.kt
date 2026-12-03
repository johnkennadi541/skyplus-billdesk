package com.skyplus.billdesk.ui.history

import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The day summary. These are the numbers an owner checks against the cash drawer,
 * so a voided bill or a payment mode must never be quietly folded in.
 */
class DaySummaryTest {

  private fun bill(
    number: String,
    total: Long,
    mode: String = "CASH",
    tax: Long = 0L,
    discount: Long = 0L,
    voidedAt: Long? = null,
  ) = BillEntity(
    billNumber = number,
    createdAtEpochMillis = 1_000L,
    orderType = "DINE_IN",
    subtotalPaise = total,
    taxPaise = tax,
    serviceChargePaise = 0L,
    discountPaise = discount,
    grandTotalPaise = total,
    paymentMode = mode,
    createdByRole = "CASHIER",
    voidedBy = if (voidedAt != null) "ADMIN" else null,
    voidedAtEpochMillis = voidedAt,
  )

  @Test
  fun `takings split into cash and digital`() {
    val summary =
      DaySummary.of(
        listOf(
          bill("B-1", 10_000L, "CASH"),
          bill("B-2", 6_000L, "UPI"),
          bill("B-3", 4_000L, "CARD"),
        ),
      )

    assertEquals(3, summary.billCount)
    assertEquals(20_000L, summary.grossPaise)
    assertEquals(10_000L, summary.cashPaise)
    assertEquals(10_000L, summary.digitalPaise)
  }

  @Test
  fun `a voided bill is counted but never added to the takings`() {
    val summary =
      DaySummary.of(
        listOf(
          bill("B-1", 10_000L, "CASH"),
          bill("B-2", 5_000L, "CASH", voidedAt = 9_999L),
        ),
      )

    assertEquals(1, summary.billCount)
    assertEquals(1, summary.voidedCount)
    assertEquals("a voided bill must not appear in the takings", 10_000L, summary.grossPaise)
  }

  @Test
  fun `the average bill ignores voids and survives an empty day`() {
    val withVoid =
      DaySummary.of(listOf(bill("B-1", 10_000L), bill("B-2", 20_000L), bill("B-3", 99_000L, voidedAt = 1L)))
    assertEquals(15_000L, withVoid.averageBillPaise)

    val empty = DaySummary.of(emptyList())
    assertEquals(0, empty.billCount)
    assertEquals("an empty day must not divide by zero", 0L, empty.averageBillPaise)
  }

  @Test
  fun `tax and discounts are summed from live bills only`() {
    val summary =
      DaySummary.of(
        listOf(
          bill("B-1", 10_500L, tax = 500L, discount = 1_000L),
          bill("B-2", 5_000L, tax = 250L, discount = 0L, voidedAt = 5L),
        ),
      )

    assertEquals(500L, summary.taxPaise)
    assertEquals(1_000L, summary.discountPaise)
  }

  @Test
  fun `a mixed bill splits cash and digital by its payment rows`() {
    val mixed = bill("B-9", 30_000L, mode = "MIXED")
    val payments =
      mapOf(
        mixed.id to
          listOf(
            PaymentEntity(id = 1, billId = mixed.id, mode = "CASH", amountPaise = 12_000L, paidAtEpochMillis = 1L),
            PaymentEntity(id = 2, billId = mixed.id, mode = "UPI", amountPaise = 18_000L, paidAtEpochMillis = 1L),
          ),
      )

    val summary = DaySummary.of(listOf(mixed), payments)

    assertEquals("the bill's MIXED label must not hide the cash", 12_000L, summary.cashPaise)
    assertEquals(18_000L, summary.digitalPaise)
    assertEquals(30_000L, summary.grossPaise)
  }

  @Test
  fun `the day range covers one local day and excludes the next`() {
    val zone = ZoneId.of("Asia/Kolkata")
    val midMorning = ZonedDateTime.of(2026, 12, 4, 10, 30, 0, 0, zone).toInstant().toEpochMilli()
    val range = DaySummary.dayRange(midMorning, zone)

    val justAfterMidnight = ZonedDateTime.of(2026, 12, 4, 0, 1, 0, 0, zone).toInstant().toEpochMilli()
    val lastMinute = ZonedDateTime.of(2026, 12, 4, 23, 59, 0, 0, zone).toInstant().toEpochMilli()
    val nextDay = ZonedDateTime.of(2026, 12, 5, 0, 1, 0, 0, zone).toInstant().toEpochMilli()

    assertEquals(true, justAfterMidnight in range)
    assertEquals(true, lastMinute in range)
    assertEquals("the next day must not leak in", false, nextDay in range)
  }
}
