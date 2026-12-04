package com.skyplus.billdesk.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.printing.BluetoothPrinter
import com.skyplus.billdesk.printing.PrintOutcome
import com.skyplus.billdesk.printing.ReceiptFormatter
import com.skyplus.billdesk.printing.ReceiptService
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
  val message: String? = null,
  val printerPrompt: Boolean = false,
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
  private val printer: BluetoothPrinter? = null,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

  private val receipts = printer?.let { ReceiptService(database, it) }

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

  /** Opens the printer chooser. The screen asks for the Bluetooth permission first. */
  fun askToPrint() = _state.update { it.copy(printerPrompt = true) }

  fun dismissPrintPrompt() = _state.update { it.copy(printerPrompt = false) }

  fun print(billId: Long, address: String, width: Int = ReceiptFormatter.WIDTH_58MM) {
    val service = receipts
    if (service == null) {
      _state.update { it.copy(message = "Printing is not available on this device") }
      return
    }
    viewModelScope.launch {
      val outcome = service.printBill(billId, address, width)
      _state.update {
        it.copy(
          printerPrompt = false,
          message = when (outcome) {
            PrintOutcome.Printed -> "Sent to the printer"
            is PrintOutcome.Failed -> outcome.reason
          },
        )
      }
    }
  }

  fun voidBill(bill: BillEntity, role: String = "ADMIN") {
    viewModelScope.launch {
      database.billDao().voidOnce(bill.id, role = role, at = nowMillis())
      closeOpenBill()
      reload()
    }
  }

  companion object {
    fun factory(database: AppDatabase, printer: BluetoothPrinter? = null): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          BillHistoryViewModel(database, printer) as T
      }
  }
}
