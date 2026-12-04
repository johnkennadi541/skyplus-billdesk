package com.skyplus.billdesk.ui.reports

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report ranges decide which bills are counted, so an off-by-one day here makes
 * a month's figures wrong by a day's takings.
 */
class ReportsTest {

  private val zone = ZoneId.of("Asia/Kolkata")

  private fun millisAt(day: Int, hour: Int, minute: Int = 0, month: Int = 12): Long =
    ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

  @Test
  fun `today covers exactly one local day`() {
    val range = ReportsViewModel.rangeFor(ReportPeriod.TODAY, millisAt(4, 15), zone)

    assertTrue("00:01 today is inside", millisAt(4, 0, 1) in range)
    assertTrue("23:59 today is inside", millisAt(4, 23, 59) in range)
    assertTrue("yesterday is outside", millisAt(3, 23, 59) !in range)
    assertTrue("tomorrow is outside", millisAt(5, 0, 1) !in range)
  }

  @Test
  fun `last seven days includes today and the six before it`() {
    // 4 December 2026: the window runs from 28 November to the end of 4 December.
    val range = ReportsViewModel.rangeFor(ReportPeriod.WEEK, millisAt(4, 12), zone)

    assertTrue("the first day of the window is inside", millisAt(28, 0, 1, month = 11) in range)
    assertTrue("yesterday is inside", millisAt(3, 12) in range)
    assertTrue("the end of today is inside", millisAt(4, 23, 59) in range)
    assertTrue("the day before the window is outside", millisAt(27, 23, 59, month = 11) !in range)
    assertTrue("tomorrow is outside", millisAt(5, 0, 1) !in range)
  }

  @Test
  fun `this month starts on the first and runs to the end of today`() {
    val range = ReportsViewModel.rangeFor(ReportPeriod.MONTH, millisAt(4, 12), zone)

    assertTrue("the 1st at 00:01 is inside", millisAt(1, 0, 1) in range)
    assertTrue("last month is outside", millisAt(30, 23, 59) !in range)
    assertTrue("tomorrow is outside", millisAt(5, 0, 1) !in range)
  }

  @Test
  fun `the period labels are the ones the owner asks for`() {
    assertEquals("Today", ReportPeriod.TODAY.label)
    assertEquals("Last 7 days", ReportPeriod.WEEK.label)
    assertEquals("This month", ReportPeriod.MONTH.label)
  }
}
