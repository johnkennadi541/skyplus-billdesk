package com.skyplus.billdesk.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The SkyPlus mark, drawn from the theme rather than an image.
 *
 * Two lines of text and a teal rule: no bitmap to keep in sync, no asset that goes
 * blurry on a tablet, and the colours follow the light/dark setting like everything
 * else.
 */
@Composable
fun SkyPlusWordmark(modifier: Modifier = Modifier, compact: Boolean = false) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .height(if (compact) 20.dp else 28.dp)
          .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(4.dp))
          .padding(horizontal = 2.dp),
    ) {}
    Column {
      Text(
        text = "SkyPlus",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp,
        color = MaterialTheme.colorScheme.primary,
      )
      if (!compact) {
        Text(
          text = "Billdesk",
          style = MaterialTheme.typography.labelSmall,
          letterSpacing = 1.2.sp,
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

/** One tab in the till's bottom bar. */
data class TillTab(val label: String)

/**
 * The bottom bar. A cashier taps this hundreds of times a shift, so the selected
 * tab is filled rather than merely tinted, and every tab is a full-height target.
 */
@Composable
fun SkyPlusTabBar(
  tabs: List<TillTab>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    tabs.forEachIndexed { index, tab ->
      val selected = index == selectedIndex
      Box(
        modifier =
          Modifier
            .weight(1f)
            .height(46.dp)
            .background(
              color =
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(12.dp),
            )
            .clickable { onSelect(index) },
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = tab.label,
          style = MaterialTheme.typography.labelLarge,
          textAlign = TextAlign.Center,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
          color =
            if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/** A small coloured pill, used for LOW, MIXED, VOID and similar states. */
@Composable
fun SkyPlusPill(text: String, background: Color, foreground: Color, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier.background(background, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
      color = foreground,
    )
  }
}
