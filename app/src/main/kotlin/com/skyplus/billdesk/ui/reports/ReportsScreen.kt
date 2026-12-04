package com.skyplus.billdesk.ui.reports

import android.content.Intent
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skyplus.billdesk.model.Money

/**
 * Sales analysis over a period.
 *
 * The share button is deliberate: an accountant asks for a file, not a screenshot.
 * The CSV carries a hash line (see CsvWriter), so a statement that was edited after
 * the fact can be spotted.
 */
@Composable
fun ReportsScreen(viewModel: ReportsViewModel, modifier: Modifier = Modifier) {
  val state by viewModel.state.collectAsState()
  val context = LocalContext.current

  Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
    Text("Reports", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      ReportPeriod.entries.forEach { period ->
        FilterChip(
          selected = state.period == period,
          onClick = { viewModel.selectPeriod(period) },
          label = { Text(period.label) },
        )
      }
    }

    Spacer(Modifier.height(8.dp))
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
      Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
        Line("Takings", "Rs ${Money.format(state.summary.grossPaise)}", bold = true)
        Line("Bills", state.summary.billCount.toString())
        Line("Average bill", "Rs ${Money.format(state.summary.averageBillPaise)}")
        Line("Tax collected", "Rs ${Money.format(state.summary.taxPaise)}")
        Line("Discounts given", "Rs ${Money.format(state.summary.discountPaise)}")
        Line("Cash", "Rs ${Money.format(state.summary.cashPaise)}")
        Line("Card / UPI", "Rs ${Money.format(state.summary.digitalPaise)}")
        if (state.summary.voidedCount > 0) Line("Voided bills", state.summary.voidedCount.toString())
      }
    }

    Spacer(Modifier.height(10.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Best sellers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      Button(onClick = {
        val send =
          Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "SkyPlus Billdesk report — ${state.period.label}")
            putExtra(Intent.EXTRA_TEXT, viewModel.csvForCurrentPeriod())
          }
        context.startActivity(Intent.createChooser(send, "Share the report"))
      }) { Text("Share CSV") }
    }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      if (state.topItems.isEmpty()) {
        item { Text("Nothing sold in this period.", style = MaterialTheme.typography.bodyMedium) }
      }
      items(state.topItems, key = { it.name }) { row ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(row.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
          Text("${row.quantity} ×", style = MaterialTheme.typography.bodyMedium)
          Spacer(Modifier.width(8.dp))
          Text("Rs ${Money.format(row.revenuePaise)}", style = MaterialTheme.typography.bodyLarge)
        }
      }
      if (state.hours.isNotEmpty()) {
        item {
          Spacer(Modifier.height(10.dp))
          Text("Busiest hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(4.dp))
        }
        items(state.hours, key = { "h${it.hour}" }) { row ->
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("${row.hour.toString().padStart(2, '0')}:00", style = MaterialTheme.typography.bodyMedium)
            Text("${row.billCount} bills", style = MaterialTheme.typography.bodyMedium)
            Text("Rs ${Money.format(row.revenuePaise)}", style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    }
  }
}

@Composable
private fun Line(label: String, value: String, bold: Boolean = false) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
  }
}
