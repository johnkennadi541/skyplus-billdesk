package com.skyplus.billdesk.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BillHistoryUiState(
  val bills: List<BillEntity> = emptyList(),
  val summary: DaySummary = DaySummary(0, 0, 0, 0, 0, 0, 0),
  val openBill: BillEntity? = null,
  val openBillLines: List<BillItemEntity> = emptyList(),
)

/**
 * Today's bills, and the money they brought in.
 *
 * The list is read from the database rather than kept in memory: a till that shows
 * only the bills saved since the app was opened is a till whose day summary is wrong
 * every time the app restarts.
 */
class BillHistoryViewModel(
  private val database: AppDatabase,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

  private val _state = MutableStateFlow(BillHistoryUiState())
  val state: StateFlow<BillHistoryUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch { reload() }
  }

  suspend fun reload() {
    val range = DaySummary.dayRange(nowMillis())
    val bills = database.billDao().billsBetween(range.first, range.last)
    val payments =
      if (bills.isEmpty()) {
        emptyList()
      } else {
        database.billDao().paymentsForBills(bills.map { it.id })
      }
    _state.update {
      it.copy(bills = bills, summary = DaySummary.of(bills, payments.groupBy { row -> row.billId }))
    }
  }

  fun open(bill: BillEntity) {
    viewModelScope.launch {
      val lines = database.billDao().linesFor(bill.id)
      _state.update { it.copy(openBill = bill, openBillLines = lines) }
    }
  }

  fun closeOpenBill() = _state.update { it.copy(openBill = null, openBillLines = emptyList()) }

  fun voidBill(bill: BillEntity, role: String = "ADMIN") {
    viewModelScope.launch {
      database.billDao().voidOnce(bill.id, role = role, at = nowMillis())
      closeOpenBill()
      reload()
    }
  }

  companion object {
    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          BillHistoryViewModel(database) as T
      }
  }
}
