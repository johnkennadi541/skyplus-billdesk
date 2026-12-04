package com.skyplus.billdesk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * SKYPLUS branding, in one place.
 *
 * Three colours carry the brand — indigo, teal, yellow — and every screen must take
 * its colours from here rather than writing a hex value of its own. The reason is
 * not tidiness: a till is read in a dim kitchen at 11 p.m. and in sunlight at
 * noon, and a screen that hard-codes "red" for low stock ends up unreadable in one
 * of the two. Semantic colours (danger, warning, success) are exposed separately
 * and carry a light and dark value each.
 */

// ---- brand palette -------------------------------------------------------

internal val SkyIndigo = Color(0xFF1A237E)
internal val SkyIndigoBright = Color(0xFF303F9F)
internal val SkyIndigoSoft = Color(0xFFE8EAF6)

internal val SkyTeal = Color(0xFF00695C)
internal val SkyTealBright = Color(0xFF00796B)
internal val SkyTealSoft = Color(0xFFE0F2F1)

internal val SkyYellow = Color(0xFFFFC107)
internal val SkyYellowDeep = Color(0xFFFF8F00)
internal val SkyYellowSoft = Color(0xFFFFF8E1)

internal val SkyInk = Color(0xFF12151C)
internal val SkyInkSoft = Color(0xFF4A5160)
internal val SkySurface = Color(0xFFFFFFFF)
internal val SkySurfaceDim = Color(0xFFF6F7FB)
internal val SkyOutline = Color(0xFFD6DAE4)

/** Colours a screen needs that Material does not name. Read with [SkyPlusTheme.colors]. */
data class SkyPlusSemanticColors(
  /** Stock below the reorder level, a bill that failed to save, a locked till. */
  val danger: Color,
  val dangerContainer: Color,
  /** Something worth looking at but not wrong: low-ish stock, a voided bill. */
  val warning: Color,
  val warningContainer: Color,
  /** Saved, paid, in stock. */
  val success: Color,
  val successContainer: Color,
  /** The accent used for totals and the active tab. */
  val accent: Color,
)

private val LightSemantic =
  SkyPlusSemanticColors(
    danger = Color(0xFFB3261E),
    dangerContainer = Color(0xFFFCE8E6),
    warning = SkyYellowDeep,
    warningContainer = SkyYellowSoft,
    success = Color(0xFF1B7F4B),
    successContainer = Color(0xFFE3F4EA),
    accent = SkyIndigoBright,
  )

private val DarkSemantic =
  SkyPlusSemanticColors(
    danger = Color(0xFFFFB4AB),
    dangerContainer = Color(0xFF5C1A16),
    warning = SkyYellow,
    warningContainer = Color(0xFF4A3A00),
    success = Color(0xFF7FD8A6),
    successContainer = Color(0xFF10351F),
    accent = Color(0xFF9FA8DA),
  )

// ---- schemes -------------------------------------------------------------

private val LightScheme =
  lightColorScheme(
    primary = SkyIndigo,
    onPrimary = Color.White,
    primaryContainer = SkyIndigoSoft,
    onPrimaryContainer = SkyIndigo,
    secondary = SkyTeal,
    onSecondary = Color.White,
    secondaryContainer = SkyTealSoft,
    onSecondaryContainer = SkyTeal,
    tertiary = SkyYellow,
    onTertiary = SkyInk,
    tertiaryContainer = SkyYellowSoft,
    onTertiaryContainer = Color(0xFF5A4300),
    background = SkySurfaceDim,
    onBackground = SkyInk,
    surface = SkySurface,
    onSurface = SkyInk,
    surfaceVariant = SkySurfaceDim,
    onSurfaceVariant = SkyInkSoft,
    outline = SkyOutline,
    error = Color(0xFFB3261E),
    onError = Color.White,
  )

private val DarkScheme =
  darkColorScheme(
    primary = Color(0xFF9FA8DA),
    onPrimary = Color(0xFF11162B),
    primaryContainer = Color(0xFF283593),
    onPrimaryContainer = Color(0xFFE8EAF6),
    secondary = Color(0xFF4DB6AC),
    onSecondary = Color(0xFF00201C),
    secondaryContainer = Color(0xFF004D40),
    onSecondaryContainer = Color(0xFFE0F2F1),
    tertiary = SkyYellow,
    onTertiary = SkyInk,
    tertiaryContainer = Color(0xFF4A3A00),
    onTertiaryContainer = SkyYellowSoft,
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF161A22),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1F2430),
    onSurfaceVariant = Color(0xFFB6BCC9),
    outline = Color(0xFF3A4152),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF5C1A16),
  )

// ---- typography and shape ------------------------------------------------

/**
 * A till is read at arm's length and with one eye on the customer, so body text
 * starts a step larger than Material's default and amounts are heavier than
 * labels. Nothing here is decorative.
 */
private val SkyTypography =
  Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
  )

private val SkyShapes =
  Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

// ---- entry point ---------------------------------------------------------

private val LocalSkyPlusColors = staticCompositionLocalOf { LightSemantic }

/** `SkyPlusTheme.colors.danger` — the semantic palette, following the dark setting. */
object SkyPlusTheme {
  val colors: SkyPlusSemanticColors
    @Composable get() = LocalSkyPlusColors.current
}

@Composable
fun SkyPlusBillDeskTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalSkyPlusColors provides if (darkTheme) DarkSemantic else LightSemantic) {
    MaterialTheme(
      colorScheme = if (darkTheme) DarkScheme else LightScheme,
      typography = SkyTypography,
      shapes = SkyShapes,
      content = content,
    )
  }
}
