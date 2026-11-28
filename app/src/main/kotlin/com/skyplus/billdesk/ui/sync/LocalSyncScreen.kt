package com.skyplus.billdesk.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.DateFormat
import java.util.Date

@Composable
fun LocalSyncScreen(viewModel: LocalSyncViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var peer by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Local Wi-Fi event sync · 2 devices", style = MaterialTheme.typography.headlineSmall)
        Text("Use the same phone hotspot or Wi-Fi Direct group. No Internet/router is required. Enter the peer's local IP.")
        OutlinedTextField(peer, { peer = it }, label = { Text("Peer IP (example: 192.168.43.2)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(secret, { secret = it }, label = { Text("Shared pairing secret (16+ characters)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { viewModel.configure(peer, secret) }) { Text("Start listener / save peer") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = state.automaticSync, onCheckedChange = viewModel::setAutomaticSync)
            Text("Auto-sync every 30 seconds")
        }
        Button(onClick = viewModel::manualSync) { Text("Sync now") }
        Text("Status: ${state.status}")
        Text("Connected peer: ${state.peerHost.ifBlank { "not set" }}")
        Text("Last sync: ${state.lastSyncMillis?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "never"}")
        state.lastSequenceByDevice.forEach { (id, seq) -> Text("${id.take(12)}… last seq $seq") }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.alerts.isNotEmpty()) {
            Text("Sync alerts", style = MaterialTheme.typography.titleMedium)
            state.alerts.forEach { Text("• $it", color = MaterialTheme.colorScheme.tertiary) }
        }
    }
}
