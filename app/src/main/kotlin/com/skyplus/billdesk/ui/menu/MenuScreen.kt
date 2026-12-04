package com.skyplus.billdesk.ui.menu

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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.model.Money
import com.skyplus.billdesk.ui.theme.SkyPlusTheme

/**
 * The menu. Every item carries its code, because the code is how a cashier adds it,
 * and a price that is wrong is worse than an item that is missing.
 */
@Composable
fun MenuScreen(viewModel: MenuViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
  val state by viewModel.state.collectAsState()
  var editing by remember { mutableStateOf<MenuItemEntity?>(null) }

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Menu", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      OutlinedButton(onClick = onClose) { Text("Close") }
    }
    Text(
      "Switching an item off hides it from the till. It is never deleted, because past bills still name it.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(8.dp))
    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(state.items, key = { it.id }) { item ->
        Card(
          modifier = Modifier.fillMaxWidth().clickable { editing = item },
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "${item.code}  ${item.name}",
                style = MaterialTheme.typography.bodyLarge,
                color =
                  if (item.isActive) MaterialTheme.colorScheme.onSurface
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "Rs ${Money.format(item.pricePaise)} · tax ${item.taxPercentHundredths / 100.0}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = item.isActive,
              onCheckedChange = { on -> viewModel.setOnSale(item, on) },
            )
          }
        }
      }
    }

    state.message?.let { message ->
      Spacer(Modifier.height(6.dp))
      Text(message, style = MaterialTheme.typography.bodyMedium, color = SkyPlusTheme.colors.accent)
    }
  }

  editing?.let { item ->
    EditItemDialog(
      item = item,
      onDismiss = { editing = null },
      onConfirm = { name, price, tax, onSale ->
        viewModel.save(item, name, price, tax, onSale)
        editing = null
      },
    )
  }
}

@Composable
private fun EditItemDialog(
  item: MenuItemEntity,
  onDismiss: () -> Unit,
  onConfirm: (String, String, String, Boolean) -> Unit,
) {
  var name by remember { mutableStateOf(item.name) }
  var price by remember { mutableStateOf(Money.format(item.pricePaise).replace(",", "")) }
  var tax by remember { mutableStateOf((item.taxPercentHundredths / 100.0).toString()) }
  var onSale by remember { mutableStateOf(item.isActive) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${item.code} · edit") },
    text = {
      Column {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
        OutlinedTextField(
          value = price,
          onValueChange = { text -> price = text.filter { it.isDigit() || it == '.' } },
          label = { Text("Price (Rs)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
          value = tax,
          onValueChange = { text -> tax = text.filter { it.isDigit() || it == '.' } },
          label = { Text("Tax %") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("On sale")
          Switch(checked = onSale, onCheckedChange = { onSale = it })
        }
      }
    },
    confirmButton = { TextButton(onClick = { onConfirm(name, price, tax, onSale) }) { Text("Save") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
