package com.skyplus.billdesk.ui.inventory

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.ui.theme.SkyPlusPill
import com.skyplus.billdesk.ui.theme.SkyPlusTheme

/**
 * Stock on hand, and what left the kitchen.
 *
 * The list leads with what is low: an owner opening this screen is asking "what do
 * I need to buy", not "show me everything". Waste is recorded from the same screen
 * because that is where the person already is when they find the spoilage.
 */
@Composable
fun InventoryScreen(viewModel: InventoryViewModel, modifier: Modifier = Modifier) {
  val state by viewModel.state.collectAsState()
  var showAddItem by remember { mutableStateOf(false) }
  var movingItem by remember { mutableStateOf<InventoryItemEntity?>(null) }

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text("Stock", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
          if (state.lowStockCount == 0) "Everything above the reorder level"
          else "${state.lowStockCount} item(s) need buying",
          style = MaterialTheme.typography.bodySmall,
          color = if (state.lowStockCount == 0) MaterialTheme.colorScheme.onSurfaceVariant else SkyPlusTheme.colors.danger,
        )
      }
      Button(onClick = { showAddItem = true }) { Text("Add item") }
    }

    Spacer(Modifier.height(8.dp))

    if (state.lines.isEmpty()) {
      Text("No stock items yet. Add one to start tracking.", style = MaterialTheme.typography.bodyMedium)
    }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(state.lines, key = { it.item.id }) { line ->
        StockRow(line = line, onClick = { movingItem = line.item })
      }
    }

    state.message?.let { message ->
      Spacer(Modifier.height(6.dp))
      Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
    }
  }

  if (showAddItem) {
    AddItemDialog(
      onDismiss = { showAddItem = false },
      onConfirm = { name, unit, reorder, cost, opening ->
        viewModel.addItem(name, unit, reorder, cost, opening)
        showAddItem = false
      },
    )
  }

  movingItem?.let { item ->
    MovementDialog(
      item = item,
      onDismiss = { movingItem = null },
      onConfirm = { kind, quantity, reason, note ->
        viewModel.record(item.id, kind, quantity, reason, note)
        movingItem = null
      },
    )
  }
}

@Composable
private fun StockRow(line: StockLine, onClick: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth().clickable { onClick() },
    shape = RoundedCornerShape(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(line.item.name, style = MaterialTheme.typography.bodyLarge)
        Text(
          "Reorder at ${line.item.reorderLevelBase} ${line.item.unit}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Column(horizontalAlignment = Alignment.End) {
        Text(
          "${line.item.quantityBase} ${line.item.unit}",
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = if (line.isLow) FontWeight.Bold else FontWeight.Normal,
          color = if (line.isLow) SkyPlusTheme.colors.danger else MaterialTheme.colorScheme.onSurface,
        )
        if (line.isLow) {
          SkyPlusPill(
            text = "LOW",
            background = SkyPlusTheme.colors.dangerContainer,
            foreground = SkyPlusTheme.colors.danger,
          )
        }
      }
    }
  }
}

@Composable
private fun AddItemDialog(
  onDismiss: () -> Unit,
  onConfirm: (String, String, Long, Long, Long) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var unit by remember { mutableStateOf("g") }
  var reorder by remember { mutableStateOf("") }
  var cost by remember { mutableStateOf("") }
  var opening by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New stock item") },
    text = {
      Column {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit (g / ml / pc)") })
        NumberField(value = reorder, onValueChange = { reorder = it }, label = "Reorder level")
        NumberField(value = cost, onValueChange = { cost = it }, label = "Cost per unit (paise)")
        NumberField(value = opening, onValueChange = { opening = it }, label = "Opening quantity")
      }
    },
    confirmButton = {
      TextButton(onClick = {
        onConfirm(
          name,
          unit,
          reorder.toLongOrNull() ?: 0L,
          cost.toLongOrNull() ?: 0L,
          opening.toLongOrNull() ?: 0L,
        )
      }) { Text("Add") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun MovementDialog(
  item: InventoryItemEntity,
  onDismiss: () -> Unit,
  onConfirm: (MovementKind, Long, WasteReason?, String) -> Unit,
) {
  var kind by remember { mutableStateOf(MovementKind.PURCHASE) }
  var quantity by remember { mutableStateOf("") }
  var reason by remember { mutableStateOf<WasteReason?>(null) }
  var note by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(item.name) },
    text = {
      Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          MovementKind.entries.forEach { option ->
            FilterChip(
              selected = kind == option,
              onClick = { kind = option },
              label = { Text(option.label) },
            )
          }
        }
        Spacer(Modifier.height(6.dp))
        NumberField(
          value = quantity,
          onValueChange = { quantity = it },
          label = "Quantity (${item.unit})",
        )
        if (kind == MovementKind.WASTAGE) {
          Spacer(Modifier.height(6.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WasteReason.entries.forEach { option ->
              FilterChip(
                selected = reason == option,
                onClick = { reason = option },
                label = { Text(option.label) },
              )
            }
          }
        }
        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") })
      }
    },
    confirmButton = {
      TextButton(onClick = {
        val parsed = quantity.toLongOrNull() ?: 0L
        onConfirm(kind, parsed, reason, note)
      }) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun NumberField(value: String, onValueChange: (String) -> Unit, label: String) {
  OutlinedTextField(
    value = value,
    onValueChange = { text -> onValueChange(text.filter { it.isDigit() }) },
    label = { Text(label) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
  )
}
