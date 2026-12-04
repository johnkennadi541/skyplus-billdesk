package com.skyplus.billdesk.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.skyplus.billdesk.printing.BluetoothPrinter
import com.skyplus.billdesk.printing.PrinterDevice
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.model.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Today's takings, and the bills behind them. */
@Composable
fun BillHistoryScreen(viewModel: BillHistoryViewModel, modifier: Modifier = Modifier) {
  val state by viewModel.state.collectAsState()
  val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
  val context = LocalContext.current
  val bluetooth = remember { BluetoothPrinter(context) }
  var devices by remember { mutableStateOf<List<PrinterDevice>>(emptyList()) }
  var pendingBillId by remember { mutableStateOf<Long?>(null) }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        devices = bluetooth.pairedPrinters()
        viewModel.askToPrint()
      }
    }

  fun startPrint(billId: Long) {
    if (bluetooth.hasPermission()) {
      devices = bluetooth.pairedPrinters()
      pendingBillId = billId
      viewModel.askToPrint()
    } else {
      pendingBillId = billId
      permissionLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
    }
  }

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Text("Today", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

    Spacer(Modifier.height(8.dp))
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
      Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
        SummaryRow("Bills", state.summary.billCount.toString(), bold = true)
        SummaryRow("Takings", "Rs ${Money.format(state.summary.grossPaise)}", bold = true)
        SummaryRow("Average bill", "Rs ${Money.format(state.summary.averageBillPaise)}")
        SummaryRow("Cash", "Rs ${Money.format(state.summary.cashPaise)}")
        SummaryRow("Card / UPI", "Rs ${Money.format(state.summary.digitalPaise)}")
        SummaryRow("Tax collected", "Rs ${Money.format(state.summary.taxPaise)}")
        SummaryRow("Discounts given", "Rs ${Money.format(state.summary.discountPaise)}")
        if (state.summary.voidedCount > 0) {
          SummaryRow("Voided bills", state.summary.voidedCount.toString())
        }
      }
    }

    Spacer(Modifier.height(10.dp))
    if (state.bills.isEmpty()) {
      Text("No bills yet today.", style = MaterialTheme.typography.bodyMedium)
    }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(state.bills, key = { it.id }) { bill ->
        Card(
          modifier = Modifier.fillMaxWidth().clickable { viewModel.open(bill) },
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(
                bill.billNumber + if (bill.voidedAtEpochMillis != null) "  (voided)" else "",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
              )
              Text(
                timeFormat.format(Date(bill.createdAtEpochMillis)) + "  ·  " + (bill.paymentMode ?: "-"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text("Rs ${Money.format(bill.grandTotalPaise)}", style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    }
  }

  state.openBill?.let { bill ->
    AlertDialog(
      onDismissRequest = viewModel::closeOpenBill,
      title = { Text(bill.billNumber) },
      text = {
        Column {
          state.openBillLines.forEach { line ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("${line.quantity} x ${line.nameSnapshot}")
              Text("Rs ${Money.format(line.unitPricePaise * line.quantity)}")
            }
          }
          Spacer(Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Total", fontWeight = FontWeight.Bold)
            Text("Rs ${Money.format(bill.grandTotalPaise)}", fontWeight = FontWeight.Bold)
          }
        }
      },
      confirmButton = { TextButton(onClick = viewModel::closeOpenBill) { Text("Close") } },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedButton(onClick = { startPrint(bill.id) }) { Text("Print") }
          if (bill.voidedAtEpochMillis == null) {
            OutlinedButton(onClick = { viewModel.voidBill(bill) }) { Text("Void") }
          }
        }
      },
    )
  }

  if (state.printerPrompt) {
    AlertDialog(
      onDismissRequest = viewModel::dismissPrintPrompt,
      title = { Text("Choose a printer") },
      text = {
        Column {
          if (devices.isEmpty()) {
            Text(
              "No paired printer found. Pair the printer in the phone's Bluetooth settings first.",
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          devices.forEach { device ->
            Row(
              modifier = Modifier.fillMaxWidth().clickable {
                pendingBillId?.let { billId -> viewModel.print(billId, device.address) }
              }.padding(vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(device.name, style = MaterialTheme.typography.bodyLarge)
              Text(device.address, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = viewModel::dismissPrintPrompt) { Text("Close") } },
    )
  }

  state.message?.let { message ->
    AlertDialog(
      onDismissRequest = { },
      title = { Text("Printer") },
      text = { Text(message) },
      confirmButton = { TextButton(onClick = viewModel::closeOpenBill) { Text("OK") } },
    )
  }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
  }
}
