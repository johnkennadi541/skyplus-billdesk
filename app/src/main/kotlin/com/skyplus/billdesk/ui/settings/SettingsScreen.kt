package com.skyplus.billdesk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * The shop's details. Everything here ends up on a printed bill, so the wording is
 * the owner's, not the app's.
 */
@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.state.collectAsState()
  val form = state.form

  Column(
    modifier = modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Shop settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      OutlinedButton(onClick = onClose) { Text("Close") }
    }

    Spacer(Modifier.height(8.dp))
    Text(
      "These lines print at the top and bottom of every bill.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
      value = form.name,
      onValueChange = { value -> viewModel.edit { it.copy(name = value) } },
      label = { Text("Shop name") },
      singleLine = true,
    )
    OutlinedTextField(
      value = form.address,
      onValueChange = { value -> viewModel.edit { it.copy(address = value) } },
      label = { Text("Address (one line)") },
      singleLine = true,
    )
    OutlinedTextField(
      value = form.gstin,
      onValueChange = { value -> viewModel.edit { it.copy(gstin = value.uppercase()) } },
      label = { Text("GSTIN (optional)") },
      singleLine = true,
    )
    OutlinedTextField(
      value = form.footer,
      onValueChange = { value -> viewModel.edit { it.copy(footer = value) } },
      label = { Text("Bill footer") },
      singleLine = true,
    )

    Spacer(Modifier.height(12.dp))
    Text("Defaults for new bills", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(
        value = form.serviceChargePercent,
        onValueChange = { value -> viewModel.edit { it.copy(serviceChargePercent = value) } },
        label = { Text("Service charge %") },
        singleLine = true,
        modifier = Modifier.weight(1f),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      )
      OutlinedTextField(
        value = form.defaultTaxPercent,
        onValueChange = { value -> viewModel.edit { it.copy(defaultTaxPercent = value) } },
        label = { Text("Default tax %") },
        singleLine = true,
        modifier = Modifier.weight(1f),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      )
    }

    Spacer(Modifier.height(14.dp))
    Button(onClick = { viewModel.save() }) { Text("Save settings") }

    state.message?.let { message ->
      Spacer(Modifier.height(8.dp))
      Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
    }
  }
}
