package com.skyplus.billdesk.ui.khata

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.skyplus.billdesk.data.db.dao.KhataRow
import com.skyplus.billdesk.model.Money
import com.skyplus.billdesk.ui.theme.SkyPlusPill
import com.skyplus.billdesk.ui.theme.SkyPlusTheme

/**
 * The credit book. Names at the top owe the most, because that is the list the
 * owner wants when they open this screen at closing time.
 */
@Composable
fun KhataScreen(viewModel: KhataViewModel, modifier: Modifier = Modifier) {
  val state by viewModel.state.collectAsState()
  var showAdd by remember { mutableStateOf(false) }
  var entering by remember { mutableStateOf<KhataRow?>(null) }

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text("Khata", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
          "Outstanding: Rs ${Money.format(state.totalOutstandingPaise)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Button(onClick = { showAdd = true }) { Text("Add customer") }
    }

    Spacer(Modifier.height(8.dp))
    if (state.rows.isEmpty()) {
      Text("No khata yet. Add a regular to start a credit book.", style = MaterialTheme.typography.bodyMedium)
    }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(state.rows, key = { it.id }) { row ->
        Card(
          modifier = Modifier.fillMaxWidth().clickable { entering = row },
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(row.name, style = MaterialTheme.typography.bodyLarge)
              Text(row.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (row.balancePaise > 0) {
              SkyPlusPill(
                text = "Rs ${Money.format(row.balancePaise)}",
                background = SkyPlusTheme.colors.warningContainer,
                foreground = SkyPlusTheme.colors.warning,
              )
            } else if (row.balancePaise < 0) {
              SkyPlusPill(
                text = "Advance Rs ${Money.format(-row.balancePaise)}",
                background = SkyPlusTheme.colors.successContainer,
                foreground = SkyPlusTheme.colors.success,
              )
            } else {
              Text("Settled", style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }

    state.message?.let { message ->
      Spacer(Modifier.height(6.dp))
      Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
    }
  }

  if (showAdd) {
    AddCustomerDialog(
      onDismiss = { showAdd = false },
      onConfirm = { name, phone ->
        viewModel.addCustomer(name, phone)
        showAdd = false
      },
    )
  }

  entering?.let { row ->
    EntryDialog(
      row = row,
      onDismiss = { entering = null },
      onConfirm = { type, amountPaise, note ->
        viewModel.record(row.id, type, amountPaise, note)
        entering = null
      },
    )
  }
}

@Composable
private fun AddCustomerDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
  var name by remember { mutableStateOf("") }
  var phone by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New khata") },
    text = {
      Column {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
        OutlinedTextField(
          value = phone,
          onValueChange = { text -> phone = text.filter { it.isDigit() }.take(10) },
          label = { Text("Phone") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )
      }
    },
    confirmButton = { TextButton(onClick = { onConfirm(name, phone) }) { Text("Add") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun EntryDialog(
  row: KhataRow,
  onDismiss: () -> Unit,
  onConfirm: (KhataEntryType, Long, String) -> Unit,
) {
  var type by remember { mutableStateOf(KhataEntryType.CREDIT) }
  var rupees by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(row.name) },
    text = {
      Column {
        Text(
          "Balance: Rs ${Money.format(row.balancePaise)}",
          style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          KhataEntryType.entries.forEach { option ->
            FilterChip(
              selected = type == option,
              onClick = { type = option },
              label = { Text(option.label) },
            )
          }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
          value = rupees,
          onValueChange = { text -> rupees = text.filter { it.isDigit() || it == '.' } },
          label = { Text("Amount (Rs)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") })
      }
    },
    confirmButton = {
      TextButton(onClick = {
        val paise = runCatching { Money.rupeesToPaise(rupees) }.getOrDefault(0L)
        onConfirm(type, paise, note)
      }) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
