package com.skyplus.billdesk.ui.billing

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.ItemSalesRow
import com.skyplus.billdesk.data.local.entity.BillEntity
import com.skyplus.billdesk.data.local.entity.BillItemEntity
import com.skyplus.billdesk.data.local.entity.BillPaymentEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.data.repository.KitchenPosRepository
import com.skyplus.billdesk.domain.billing.BillingService
import com.skyplus.billdesk.domain.report.BasicReportsRepository
import com.skyplus.billdesk.domain.report.CancellationRow
import com.skyplus.billdesk.domain.report.EndOfDayReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

data class BillingUiState(
    val openOrders: List<RestaurantOrderEntity> = emptyList(),
    val bills: List<BillEntity> = emptyList(),
    val selectedBillItems: List<BillItemEntity> = emptyList(),
    val selectedPayments: List<BillPaymentEntity> = emptyList(),
    val endOfDay: EndOfDayReport? = null,
    val itemSales: List<ItemSalesRow> = emptyList(),
    val cancellations: List<CancellationRow> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val busy: Boolean = false
)

class BillingViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KitchenPosDatabase.getInstance(application)
    private val dao = db.dao()
    private val deviceId = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID) ?: UUID.randomUUID().toString()
    private val billing = BillingService(db, dao, deviceId)
    private val reports = BasicReportsRepository(dao)
    private val mutable = MutableStateFlow(BillingUiState())
    val state: StateFlow<BillingUiState> = mutable.asStateFlow()

    init { refresh() }

    fun refresh() = runAction {
        mutable.value = mutable.value.copy(openOrders = dao.openOrders(), bills = dao.allBills())
        val range = todayRange()
        mutable.value = mutable.value.copy(endOfDay = reports.endOfDay(range.first, range.second),
            itemSales = reports.itemSales(range.first, range.second), cancellations = reports.cancellations())
    }

    fun createBill(orderId: String, discountPaise: Long, splits: Int) = runAction {
        val created = billing.createBills(orderId, discountPaise, splits)
        mutable.value = mutable.value.copy(message = "${created.size} bill split(s) created")
        refresh()
    }

    fun recordPayment(billId: String, mode: String, amountPaise: Long) = runAction {
        billing.recordPayment(billId, mode, amountPaise)
        mutable.value = mutable.value.copy(selectedBillItems = dao.billItems(billId), selectedPayments = dao.billPayments(billId), message = "Payment recorded")
        refresh()
    }

    fun selectBill(billId: String) = runAction {
        mutable.value = mutable.value.copy(selectedBillItems = dao.billItems(billId), selectedPayments = dao.billPayments(billId))
    }

    private fun runAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, error = null)
            try { block() } catch (failure: Exception) {
                mutable.value = mutable.value.copy(error = failure.message ?: "Billing operation failed")
            } finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }

    private fun todayRange(): Pair<Long, Long> {
        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val startMillis = start.timeInMillis
        start.add(Calendar.DAY_OF_YEAR, 1)
        return startMillis to start.timeInMillis
    }
}
