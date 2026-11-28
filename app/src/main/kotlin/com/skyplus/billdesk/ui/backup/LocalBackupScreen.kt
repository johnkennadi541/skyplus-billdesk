package com.skyplus.billdesk.ui.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import java.text.DateFormat
import java.util.Date

@Composable
fun LocalBackupScreen(viewModel: BackupViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var pendingRestore by remember { mutableStateOf<java.io.File?>(null) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Local backup & restore", style = MaterialTheme.typography.headlineSmall)
        Text("Backups are AES-GCM encrypted in this app's private storage. Restore replaces the current local database.")
        Text("Last backup: ${state.lastBackupAtMillis?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "never"}")
        Text(state.status)
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::createBackup, enabled = !state.busy) { Text("Back up now") }
            TextButton(onClick = viewModel::refresh, enabled = !state.busy) { Text("Refresh list") }
        }
        Text("Available backups", style = MaterialTheme.typography.titleLarge)
        state.backups.forEach { backup ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(backup.file.name)
                        Text(DateFormat.getDateTimeInstance().format(Date(backup.createdAtMillis)))
                        Text("${backup.sizeBytes / 1024} KB")
                    }
                    TextButton(onClick = { pendingRestore = backup.file }, enabled = !state.busy) { Text("Restore") }
                }
            }
        }
    }
    pendingRestore?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup?") },
            text = { Text("This replaces all current local orders, bills, event history, leases and KDS data with ${file.name}. This action cannot be undone.") },
            confirmButton = { TextButton(onClick = { pendingRestore = null; viewModel.restore(file) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }
}
