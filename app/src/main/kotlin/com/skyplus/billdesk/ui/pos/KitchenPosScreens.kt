package com.skyplus.billdesk.ui.pos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.MenuCategoryEntity
import com.skyplus.billdesk.data.local.entity.MenuItemEntity
import com.skyplus.billdesk.domain.kot.KotSlip

private val languageOptions = listOf("ta" to "தமிழ்", "hi" to "हिन्दी", "en" to "English", "ne" to "नेपाली")

@Composable
fun KitchenPosApp(viewModel: KitchenPosViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var selectedScreen by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("SkyPlus Kitchen POS", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { selectedScreen = 0 }) { Text("Menu & Stations") }
            Button(onClick = { selectedScreen = 1 }) { Text("Order & KOT") }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (state.busy) Text("Saving…")
        if (selectedScreen == 0) MenuStationSetupScreen(state, viewModel)
        else OrderKotScreen(state, viewModel)
    }
}

@Composable
fun MenuStationSetupScreen(state: PosUiState, viewModel: KitchenPosViewModel) {
    var stationName by remember { mutableStateOf("") }
    var stationCode by remember { mutableStateOf("") }
    var stationLanguageIndex by remember { mutableIntStateOf(2) }
    var staffCount by remember { mutableStateOf("1") }
    var prepSeconds by remember { mutableStateOf("600") }
    var categoryName by remember { mutableStateOf("") }
    var itemName by remember { mutableStateOf("") }
    var itemCode by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var gstPercent by remember { mutableStateOf("5") }
    var selectedCategory by remember { mutableIntStateOf(0) }
    var selectedStation by remember { mutableIntStateOf(0) }
    var ta by remember { mutableStateOf("") }
    var hi by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    var ne by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Kitchen station", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(stationName, { stationName = it }, label = { Text("Station name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(stationCode, { stationCode = it }, label = { Text("Station code") }, modifier = Modifier.fillMaxWidth())
        Selector("KOT language: ${languageOptions[stationLanguageIndex].second}", { stationLanguageIndex = (stationLanguageIndex + 1) % languageOptions.size })
        OutlinedTextField(staffCount, { staffCount = it }, label = { Text("Active staff count") })
        OutlinedTextField(prepSeconds, { prepSeconds = it }, label = { Text("Station average prep seconds") })
        Button(onClick = {
            viewModel.saveStation(stationName, stationCode, languageOptions[stationLanguageIndex].first,
                staffCount.toIntOrNull() ?: 1, prepSeconds.toIntOrNull() ?: 600)
            stationName = ""; stationCode = ""
        }, enabled = stationName.isNotBlank() && stationCode.isNotBlank()) { Text("Save station") }
        state.stations.forEach { Text("• ${it.displayName} — ${it.languageTag}, staff ${it.activeStaffCount}, avg ${it.averagePrepSeconds}s") }

        Divider()
        Text("Category", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(categoryName, { categoryName = it }, label = { Text("Category name") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { viewModel.saveCategory(categoryName); categoryName = "" }, enabled = categoryName.isNotBlank()) { Text("Save category") }
        state.categories.forEach { Text("• ${it.name}") }

        Divider()
        Text("Menu item", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(itemName, { itemName = it }, label = { Text("Original item name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(itemCode, { itemCode = it }, label = { Text("Item code") }, modifier = Modifier.fillMaxWidth())
        Selector("Category: ${state.categories.getOrNull(selectedCategory)?.name ?: "Add a category first"}", {
            if (state.categories.isNotEmpty()) selectedCategory = (selectedCategory + 1) % state.categories.size
        })
        Selector("Station: ${state.stations.getOrNull(selectedStation)?.displayName ?: "Add a station first"}", {
            if (state.stations.isNotEmpty()) selectedStation = (selectedStation + 1) % state.stations.size
        })
        OutlinedTextField(price, { price = it }, label = { Text("Price (rupees)") })
        OutlinedTextField(gstPercent, { gstPercent = it }, label = { Text("GST % (saved as basis points; no billing calculation)") })
        Text("Names printed on KOT — required for all four languages")
        OutlinedTextField(ta, { ta = it }, label = { Text("தமிழ் (ta)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(hi, { hi = it }, label = { Text("हिन्दी (hi)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(en, { en = it }, label = { Text("English (en)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(ne, { ne = it }, label = { Text("नेपाली (ne)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            val paise = ((price.toDoubleOrNull() ?: 0.0) * 100).toLong()
            val basisPoints = ((gstPercent.toDoubleOrNull() ?: 0.0) * 100).toInt()
            viewModel.saveMenuItem(itemName, itemCode,
                state.categories[selectedCategory].id, state.stations[selectedStation].id,
                paise, basisPoints, mapOf("ta" to ta, "hi" to hi, "en" to en, "ne" to ne))
            itemName = ""; itemCode = ""; ta = ""; hi = ""; en = ""; ne = ""
        }, enabled = itemName.isNotBlank() && itemCode.isNotBlank() && state.categories.isNotEmpty() && state.stations.isNotEmpty() &&
            price.toDoubleOrNull() != null && gstPercent.toDoubleOrNull() != null && ta.isNotBlank() && hi.isNotBlank() && en.isNotBlank() && ne.isNotBlank()) {
            Text("Save menu item")
        }
        state.menuItems.forEach { Text("• ${it.name} — ${formatRupees(it.pricePaise)}, ${it.taxBasisPoints / 100.0}% GST") }
    }
}

@Composable
fun OrderKotScreen(state: PosUiState, viewModel: KitchenPosViewModel) {
    var tableNumber by remember { mutableStateOf("1") }
    var menuIndex by remember { mutableIntStateOf(0) }
    var quantity by remember { mutableStateOf("1") }
    var note by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Order & KOT preview", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(tableNumber, { tableNumber = it }, label = { Text("Table number (dine-in)") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.openOrder("DINE_IN", tableNumber) }, enabled = tableNumber.isNotBlank() && !state.busy) { Text("Open table") }
            Button(onClick = { viewModel.openOrder("TAKEAWAY", null) }, enabled = !state.busy) { Text("Open parcel") }
        }
        state.order?.let { order ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Order ${order.id.take(8)} — ${order.orderType} ${order.tableNumber.orEmpty()} — ${order.status}")
                    if (order.tableNumber != null && order.status == "OPEN") {
                        Text(state.lease?.let { "Lease owner ${it.ownerDeviceId.take(8)} · expires ${it.expiresAtEpochMillis}" } ?: "Lease not active")
                        Button(onClick = viewModel::renewLease) { Text("Renew table lease (10 sec)") }
                    }
                }
            }
        }
        if (state.order?.status == "OPEN") {
            Selector("Item: ${state.menuItems.getOrNull(menuIndex)?.name ?: "Add menu items first"}", {
                if (state.menuItems.isNotEmpty()) menuIndex = (menuIndex + 1) % state.menuItems.size
            })
            OutlinedTextField(quantity, { quantity = it }, label = { Text("Quantity (1–3 plates)") })
            OutlinedTextField(note, { note = it }, label = { Text("Special note") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                state.menuItems.getOrNull(menuIndex)?.let { viewModel.addItem(it.id, quantity.toIntOrNull() ?: 1, note) }
                note = ""
            }, enabled = state.menuItems.isNotEmpty() && (quantity.toIntOrNull() ?: 0) in 1..3) { Text("Add item (max 3 plates)") }
            state.orderLines.forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${line.itemNameSnapshot} × ${line.quantity}${if (line.note.isBlank()) "" else " · ${line.note}"}")
                    Row {
                        TextButton(onClick = { viewModel.changeQuantity(line.id, (line.quantity - 1).coerceAtLeast(1)) }) { Text("−") }
                        TextButton(onClick = { viewModel.changeQuantity(line.id, line.quantity + 1) }) { Text("+") }
                        TextButton(onClick = { viewModel.cancelItem(line.id) }) { Text("Cancel") }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::sendKot, enabled = state.orderLines.any { it.status == "ACTIVE" }) { Text("Send KOT (preview)") }
                Button(onClick = viewModel::cancelOrder) { Text("Cancel order") }
            }
        }
        state.kotSlips.forEach { KotSlipCard(it) }
    }
}

@Composable
private fun KotSlipCard(slip: KotSlip) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("KOT · ${slip.stationName} · ${slip.languageCode}", style = MaterialTheme.typography.titleMedium)
            Text("Table/token: ${slip.tableOrToken}")
            slip.lines.forEach { line ->
                Text("${line.quantity} × ${line.displayItemName}")
                if (line.displayItemName != line.fallbackOriginalName) Text("Original: ${line.fallbackOriginalName}", style = MaterialTheme.typography.bodySmall)
                line.specialNote?.let { Text("Note: $it") }
            }
        }
    }
}

@Composable
private fun Selector(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text("$label  ↻") }
}

private fun formatRupees(paise: Long): String = "₹${paise / 100}.${(paise % 100).toString().padStart(2, '0')}"
