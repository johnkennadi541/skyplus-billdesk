package com.skyplus.billdesk.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.dao.HourlySalesRow
import com.skyplus.billdesk.data.db.dao.ItemSalesRow
import com.skyplus.billdesk.report.CsvWriter
import com.skyplus.billdesk.ui.history.DaySummary
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The three spans an owner actually asks about. */
enum class ReportPeriod(val label: String) {
  TODAY("Today"),
  WEEK("Last 7 days"),
  MONTH("This month"),
}

data class ReportsUiState(
  val period: ReportPeriod = ReportPeriod.TODAY,
  val summary: DaySummary = DaySummary(0, 0, 0, 0, 0, 0, 0),
  val topItems: List<ItemSalesRow> = emptyList(),
  val hours: List<HourlySalesRow> = emptyList(),
  val message: String? = null,
) {
  val bestHour: HourlySalesRow? get() = hours.maxByOrNull { it.revenuePaise }
  val totalItemsSold: Long get() = topItems.sumOf { it.quantity }
}

/**
 * What sold, when, and for how much.
 *
 * Everything here is read from stored bills, so the report cannot disagree with the
 * till. Voided bills are excluded from the money and the item counts — a voided bill
 * sold nothing.
 */
class ReportsViewModel(
  private val database: AppDatabase,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
  private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

  private val _state = MutableStateFlow(ReportsUiState())
  val state: StateFlow<ReportsUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch { reload() }
  }

  fun selectPeriod(period: ReportPeriod) {
    _state.update { it.copy(period = period) }
    viewModelScope.launch { reload() }
  }

  suspend fun reload() {
    val period = _state.value.period
    val range = rangeFor(period, nowMillis(), zone)
    val bills = database.billDao().billsBetween(range.first, range.last)
    val payments =
      if (bills.isEmpty()) emptyList()
      else database.billDao().paymentsForBills(bills.map { it.id })
    val items = database.billDao().itemSalesBetween(range.first, range.last)
    val hours = database.billDao().hourlySalesBetween(range.first, range.last)

    _state.update {
      it.copy(
        summary = DaySummary.of(bills, payments.groupBy { row -> row.billId }),
        topItems = items,
        hours = hours,
      )
    }
  }

  /** A CSV for the accountant: one row per item, then the day totals. */
  fun csvForCurrentPeriod(): String {
    val state = _state.value
    val rows = mutableListOf<List<String>>()
    rows.add(listOf("Item", "Quantity", "Revenue (Rs)"))
    state.topItems.forEach { row ->
      rows.add(listOf(row.name, row.quantity.toString(), rupees(row.revenuePaise)))
    }
    rows.add(listOf("", "", ""))
    rows.add(listOf("Bills", state.summary.billCount.toString(), ""))
    rows.add(listOf("Takings", "", rupees(state.summary.grossPaise)))
    rows.add(listOf("Tax", "", rupees(state.summary.taxPaise)))
    rows.add(listOf("Discounts", "", rupees(state.summary.discountPaise)))
    rows.add(listOf("Cash", "", rupees(state.summary.cashPaise)))
    rows.add(listOf("Card / UPI", "", rupees(state.summary.digitalPaise)))
    return CsvWriter.write(header = listOf("SkyPlus Billdesk — ${state.period.label}"), rows = rows)
  }

  private fun rupees(paise: Long): String = String.format("%.2f", paise / 100.0)

  companion object {
    fun rangeFor(period: ReportPeriod, nowMillis: Long, zone: ZoneId): LongRange {
      val today = Instant.ofEpochMilli(nowMillis).atZone(zone).truncatedTo(ChronoUnit.DAYS)
      val start =
        when (period) {
          ReportPeriod.TODAY -> today
          ReportPeriod.WEEK -> today.minusDays(6)
          ReportPeriod.MONTH -> today.withDayOfMonth(1)
        }
      val end = today.plusDays(1).toInstant().toEpochMilli() - 1
      return start.toInstant().toEpochMilli()..end
    }

    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ReportsViewModel(database) as T
      }
  }
}
