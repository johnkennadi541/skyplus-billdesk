package com.skyplus.billdesk.ui.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skyplus.billdesk.data.local.entity.BillEntity

@Composable
fun BillingReportsScreen(viewModel: BillingViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var selectedOrder by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("0") }
    var splits by remember { mutableStateOf("1") }
    var paymentMode by remember { mutableStateOf("CASH") }
    var paymentAmount by remember { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Billing & basic reports", style = MaterialTheme.typography.headlineSmall)
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Text("Open orders")
        state.openOrders.forEach { order ->
            TextButton(onClick = { selectedOrder = order.id }) { Text("${order.orderType} ${order.tableNumber.orEmpty()} · ${order.id.take(8)}") }
        }
        Text("Selected: ${state.openOrders.firstOrNull { it.id == selectedOrder }?.let { it.tableNumber ?: it.id.take(8) } ?: "none"}")
        OutlinedTextField(discount, { discount = it }, label = { Text("Discount (₹)") })
        OutlinedTextField(splits, { splits = it }, label = { Text("Split into bills (1–10)") })
        Button(onClick = { viewModel.createBill(selectedOrder, rupeesToPaise(discount), splits.toIntOrNull() ?: 1) }, enabled = selectedOrder.isNotBlank() && !state.busy) { Text("Create GST bill") }

        Text("Bills / payment")
        state.bills.forEach { bill ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${bill.billNumber} · ${bill.status} · Total ${money(bill.grandTotalPaise)} · Due ${money(bill.grandTotalPaise - bill.paidPaise)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { viewModel.selectBill(bill.id) }) { Text("Details") }
                        TextButton(onClick = { paymentMode = "CASH" }) { Text("Cash") }
                        TextButton(onClick = { paymentMode = "UPI" }) { Text("UPI") }
                        TextButton(onClick = { paymentMode = "CARD" }) { Text("Card") }
                    }
                    OutlinedTextField(paymentAmount, { paymentAmount = it }, label = { Text("Payment amount (₹)") })
                    Button(onClick = { viewModel.recordPayment(bill.id, paymentMode, rupeesToPaise(paymentAmount)) }, enabled = paymentAmount.toDoubleOrNull()?.let { it > 0 } == true && bill.status != "PAID") { Text("Record $paymentMode payment") }
                }
            }
        }
        if (state.selectedBillItems.isNotEmpty()) {
            Text("Selected bill lines")
            state.selectedBillItems.forEach { Text("${it.nameSnapshot} × ${it.quantity} · GST ${it.taxBasisPoints / 100.0}% = ${money(it.taxPaise)}") }
            state.selectedPayments.forEach { Text("${it.mode}: ${money(it.amountPaise)}") }
        }

        Text("End of day")
        state.endOfDay?.let { Text("Bills ${it.bills} · Sales ${money(it.salesPaise)} · GST ${money(it.taxPaise)} · Discounts ${money(it.discountPaise)} · Collected ${money(it.collectedPaise)}") }
        Text("Item-wise sales")
        state.itemSales.forEach { Text("${it.itemName}: ${it.quantity} · ${money(it.amountPaise)}") }
        Text("Cancellation events")
        state.cancellations.forEach { Text("${it.eventType} · ${it.aggregateId} · ${it.detail}") }
    }
}

private fun rupeesToPaise(value: String): Long = ((value.toBigDecimalOrNull() ?: return 0L).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP)).longValueExact()
private fun money(paise: Long): String = "₹${paise / 100}.${(paise % 100).toString().padStart(2, '0')}"
