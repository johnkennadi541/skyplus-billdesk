package com.skyplus.billdesk.ui.billing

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skyplus.billdesk.data.CartLine
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.model.Money

/**
 * The cashier's till: pick a category, tap items, take the money.
 *
 * Every amount on this screen comes from the same [com.skyplus.billdesk.billing.BillingEngine]
 * call that the repository uses when it saves, so the number the cashier reads out
 * is the number that gets stored. The screen formats; it never calculates.
 */
@Composable
fun BillingScreen(
  viewModel: BillingViewModel,
  onSignOut: () -> Unit,
  onOpenMenu: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val state by viewModel.state.collectAsState()
  var codeText by remember { mutableStateOf("") }
  var showNewItem by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("New bill", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      OutlinedButton(onClick = onSignOut) { Text("Lock") }
    }

    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      com.skyplus.billdesk.model.OrderType.entries.forEach { type ->
        FilterChip(
          selected = state.orderType == type,
          onClick = { viewModel.setOrderType(type) },
          label = { Text(type.label()) },
        )
      }
    }
    if (state.orderType == com.skyplus.billdesk.model.OrderType.DINE_IN) {
      OutlinedTextField(
        value = state.tableNumber,
        onValueChange = viewModel::setTableNumber,
        label = { Text("Table") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    Spacer(Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = codeText,
        onValueChange = { text -> codeText = text.filter { it.isDigit() }.take(3) },
        label = { Text("Item code") },
        singleLine = true,
        modifier = Modifier.weight(1f),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      )
      Button(onClick = {
        viewModel.addByCode(codeText)
        codeText = ""
      }, enabled = codeText.isNotBlank()) { Text("Add") }
      OutlinedButton(onClick = { showNewItem = true }) { Text("New") }
      OutlinedButton(onClick = onOpenMenu) { Text("Menu") }
    }

    Spacer(Modifier.height(8.dp))

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          state.categories.forEach { category ->
            FilterChip(
              selected = state.selectedCategoryId == category.id,
              onClick = { viewModel.selectCategory(category.id) },
              label = { Text(category.name) },
            )
          }
        }
      }
      items(state.visibleItems, key = { it.id }) { item ->
        MenuRow(item = item, onAdd = { viewModel.addItem(item) })
      }
    }

    Spacer(Modifier.height(8.dp))
    CartPanel(
      cart = state.cart,
      state = state,
      onDecrement = viewModel::decrement,
      onSave = { viewModel.saveBill { } },
      onClear = viewModel::clearCart,
      onPaymentChoice = viewModel::setPaymentChoice,
      onCashPart = viewModel::setCashPart,
      onToggleSplit = viewModel::toggleSplit,
      onCyclePayer = viewModel::cyclePayer,
    )
    state.message?.let { message ->
      Spacer(Modifier.height(6.dp))
      Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
    }
  }

  if (showNewItem) {
    NewItemDialog(
      categories = state.categories,
      defaultCategoryId = state.selectedCategoryId,
      defaultTax = state.defaultTaxPercent,
      onDismiss = { showNewItem = false },
      onConfirm = { name, price, tax, categoryId ->
        viewModel.addMenuItem(name, price, tax, categoryId)
        showNewItem = false
      },
    )
  }
}

@Composable
private fun NewItemDialog(
  categories: List<com.skyplus.billdesk.data.db.entity.CategoryEntity>,
  defaultCategoryId: Long?,
  defaultTax: String,
  onDismiss: () -> Unit,
  onConfirm: (String, String, String, Long) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var price by remember { mutableStateOf("") }
  var tax by remember { mutableStateOf(defaultTax) }
  var categoryId by remember { mutableStateOf(defaultCategoryId ?: categories.firstOrNull()?.id ?: 0L) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New menu item") },
    text = {
      Column {
        Text(
          "The code is given automatically — 101, 102, 103…",
          style = MaterialTheme.typography.bodySmall,
        )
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
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          categories.take(3).forEach { category ->
            FilterChip(
              selected = categoryId == category.id,
              onClick = { categoryId = category.id },
              label = { Text(category.name) },
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onConfirm(name, price, tax, categoryId) }) { Text("Add") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

private fun com.skyplus.billdesk.model.OrderType.label(): String =
  when (this) {
    com.skyplus.billdesk.model.OrderType.DINE_IN -> "Dine in"
    com.skyplus.billdesk.model.OrderType.TAKEAWAY -> "Takeaway"
    com.skyplus.billdesk.model.OrderType.DELIVERY -> "Delivery"
  }

@Composable
private fun MenuRow(item: MenuItemEntity, onAdd: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth().clickable { onAdd() },
    shape = RoundedCornerShape(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text(item.name, style = MaterialTheme.typography.bodyLarge)
        Text(
          "Tax ${item.taxPercentHundredths / 100.0}%",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text("Rs ${Money.format(item.pricePaise)}", style = MaterialTheme.typography.bodyLarge)
    }
  }
}

@Composable
private fun CartPanel(
  cart: List<CartLine>,
  state: BillingUiState,
  onDecrement: (Long) -> Unit,
  onSave: () -> Unit,
  onClear: () -> Unit,
  onPaymentChoice: (PaymentChoice) -> Unit,
  onCashPart: (String) -> Unit,
  onToggleSplit: () -> Unit,
  onCyclePayer: (Long) -> Unit,
) {
  Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
      if (cart.isEmpty()) {
        Text("No items yet", style = MaterialTheme.typography.bodyMedium)
      } else {
        cart.forEach { line ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("${line.quantity} x ${line.name}", modifier = Modifier.weight(1f))
            if (state.splitEnabled) {
              OutlinedButton(onClick = { onCyclePayer(line.menuItemId) }) {
                Text("P${line.payerIndex + 1}")
              }
              Spacer(Modifier.width(6.dp))
            }
            Text("Rs ${Money.format(line.lineTotalPaise)}")
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { onDecrement(line.menuItemId) }) { Text("-") }
          }
        }
        Spacer(Modifier.height(8.dp))
        val totals = state.totals
        if (totals != null) {
          TotalRow("Subtotal", totals.subtotalPaise)
          if (totals.discountPaise > 0) TotalRow("Discount", -totals.discountPaise)
          if (totals.serviceChargePaise > 0) TotalRow("Service charge", totals.serviceChargePaise)
          TotalRow("Tax", totals.taxPaise)
          TotalRow("Total", totals.grandTotalPaise, bold = true)
        }
        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Split between people", style = MaterialTheme.typography.bodyMedium)
          OutlinedButton(onClick = onToggleSplit) {
            Text(if (state.splitEnabled) "Split on" else "Split")
          }
        }
        if (state.splitEnabled && state.perPayerShares.isNotEmpty()) {
          state.perPayerShares.entries.sortedBy { it.key }.forEach { (payer, share) ->
            TotalRow("Person ${payer + 1}", share)
          }
          Text(
            "Tap P1 / P2 on a line to move it to another person.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PaymentChoice.entries.forEach { choice ->
            FilterChip(
              selected = state.paymentChoice == choice,
              onClick = { onPaymentChoice(choice) },
              label = { Text(choice.label) },
            )
          }
        }
        if (state.paymentChoice == PaymentChoice.MIXED) {
          Spacer(Modifier.height(6.dp))
          OutlinedTextField(
            value = state.cashPartRupees,
            onValueChange = onCashPart,
            label = { Text("Cash part (Rs) — the rest goes to UPI") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(onClick = onSave, enabled = cart.isNotEmpty()) { Text("Save bill") }
          OutlinedButton(onClick = onClear) { Text("Clear") }
        }
      }
    }
  }
}

@Composable
private fun TotalRow(label: String, paise: Long, bold: Boolean = false) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    Text(
      "Rs ${Money.format(paise)}",
      fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    )
  }
}
