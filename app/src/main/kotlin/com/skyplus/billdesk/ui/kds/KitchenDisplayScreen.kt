package com.skyplus.billdesk.ui.kds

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skyplus.billdesk.domain.kds.KdsItemStatus
import com.skyplus.billdesk.domain.kds.KdsTicket

@Composable
fun KitchenDisplayScreen(viewModel: KitchenDisplayViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Kitchen Display System", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::refresh, enabled = !state.busy) { Text("Refresh") }
            if (state.busy) Text("Updating…")
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.alert?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Text("Station load & ETA", style = MaterialTheme.typography.titleLarge)
        state.loads.forEach { load ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(load.stationName, style = MaterialTheme.typography.titleMedium)
                    Text("Pending items: ${load.pendingItemCount} · Pending KOTs: ${load.pendingKotCount}")
                    Text("Staff: ${load.staffCount} · Estimated prep: ${load.etaMinutes} min")
                }
            }
        }

        Text("Station KOT tickets", style = MaterialTheme.typography.titleLarge)
        state.tickets.forEach { ticket -> TicketCard(ticket, onStatus = viewModel::setStatus) }
    }
}

@Composable
private fun TicketCard(ticket: KdsTicket, onStatus: (String, KdsItemStatus) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${ticket.stationName} · ${ticket.tableOrToken}", style = MaterialTheme.typography.titleMedium)
            Text("Order ${ticket.orderId.take(8)}")
            ticket.lines.forEach { row ->
                Column(Modifier.fillMaxWidth()) {
                    Text("${row.line.quantity} × ${row.line.itemNameSnapshot} · ${row.status}")
                    row.line.note.takeIf(String::isNotBlank)?.let { Text("Note: $it") }
                    if (row.status == KdsItemStatus.PENDING) {
                        TextButton(onClick = { onStatus(row.line.id, KdsItemStatus.PREPARING) }) { Text("Start preparing") }
                    } else if (row.status == KdsItemStatus.PREPARING) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onStatus(row.line.id, KdsItemStatus.READY) }) { Text("Mark ready") }
                            TextButton(onClick = { onStatus(row.line.id, KdsItemStatus.CANCELLED) }) { Text("Cancel (priority)") }
                        }
                    }
                    if (row.status == KdsItemStatus.PENDING) {
                        TextButton(onClick = { onStatus(row.line.id, KdsItemStatus.CANCELLED) }) { Text("Cancel (priority)") }
                    }
                }
            }
        }
    }
}
