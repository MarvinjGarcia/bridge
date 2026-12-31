package com.marvinjgarcia.bridge.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The six colors of the brand. Everything else on the screen comes from them. */
object Brand {
    val Graphite = Color(0xFF1B1E1C)
    val Carbon = Color(0xFF303631)
    val Forest = Color(0xFF24543D)
    val Sage = Color(0xFF91A995)
    val Silver = Color(0xFFC9CFCD)
    val Mist = Color(0xFFF5F6F3)
}

private val Light = lightColorScheme(
    primary = Brand.Forest,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDAE7DC),
    onPrimaryContainer = Color(0xFF0F3523),
    inversePrimary = Brand.Sage,
    secondary = Color(0xFF4D6453),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5EBE5),
    onSecondaryContainer = Brand.Graphite,
    tertiary = Color(0xFF6B5B2E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF4EBD3),
    onTertiaryContainer = Color(0xFF3F3311),
    error = Color(0xFFA63A2B),
    onError = Color.White,
    errorContainer = Color(0xFFF8E0DA),
    onErrorContainer = Color(0xFF5A1B12),
    background = Brand.Mist,
    onBackground = Brand.Graphite,
    surface = Brand.Mist,
    onSurface = Brand.Graphite,
    surfaceVariant = Color(0xFFE4E8E3),
    onSurfaceVariant = Color(0xFF565E58),
    surfaceTint = Brand.Forest,
    inverseSurface = Brand.Graphite,
    inverseOnSurface = Brand.Mist,
    outline = Color(0xFF7C857E),
    outlineVariant = Color(0xFFDDE1DB),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDCE0DA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBF9),
    surfaceContainer = Color(0xFFEFF1EC),
    surfaceContainerHigh = Color(0xFFE9ECE6),
    surfaceContainerHighest = Color(0xFFE2E6E0),
)

private val Dark = darkColorScheme(
    primary = Brand.Sage,
    onPrimary = Color(0xFF12261A),
    // In the dark the green is only an accent: what holds an icon is gray.
    primaryContainer = Color(0xFF272B28),
    onPrimaryContainer = Color(0xFFE6EBE6),
    inversePrimary = Brand.Forest,
    secondary = Color(0xFFB4C2B6),
    onSecondary = Color(0xFF202A23),
    secondaryContainer = Color(0xFF222624),
    onSecondaryContainer = Color(0xFFE1E7E2),
    tertiary = Color(0xFFD9C58F),
    onTertiary = Color(0xFF3A2F0E),
    tertiaryContainer = Color(0xFF453B1D),
    onTertiaryContainer = Color(0xFFF3E6C0),
    error = Color(0xFFF2B0A3),
    onError = Color(0xFF5A1B12),
    errorContainer = Color(0xFF5E271E),
    onErrorContainer = Color(0xFFFBDDD6),
    // The background is black. What stands on it goes up in short steps of gray.
    background = Color.Black,
    onBackground = Brand.Mist,
    surface = Color.Black,
    onSurface = Brand.Mist,
    surfaceVariant = Color(0xFF272B28),
    onSurfaceVariant = Color(0xFFADB5AF),
    surfaceTint = Brand.Sage,
    inverseSurface = Brand.Mist,
    inverseOnSurface = Brand.Graphite,
    outline = Color(0xFF858D87),
    outlineVariant = Color(0xFF2C312E),
    scrim = Color.Black,
    surfaceBright = Color(0xFF2C312E),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0C0D0C),
    surfaceContainer = Color(0xFF111312),
    surfaceContainerHigh = Brand.Graphite,
    surfaceContainerHighest = Color(0xFF272B28),
)

/** What the palette of Material does not have a name for. */
@Immutable
class BridgeColors(
    val dark: Boolean,
    /** Cards and rows, one step above the background. */
    val card: Color,
    val cardLine: Color,
    /** What is behind the drawing of a card. */
    val picture: Color,
    /** The symbol outside the big card: the Mac side and the phone side. */
    val markInk: Color,
    val markAccent: Color,
    /** The big card with the bridge, which looks like the icon of the app. */
    val hero: Color,
    val heroInk: Color,
    val heroAccent: Color,
    val heroText: Color,
    /** The word that says that all is well. */
    val heroGood: Color,
    val heroMuted: Color,
    val heroLine: Color,
    /** The edge of the big card, where its color is too close to the background to tell it apart. */
    val heroEdge: Color?,
    /** The big buttons: the one thing on each screen that is filled with color. */
    val solid: Color,
    val onSolid: Color,
    /** The whole screen while the Mac makes the phone ring. */
    val alarm: Color,
)

private val LightExtras = BridgeColors(
    dark = false,
    card = Color.White,
    cardLine = Color(0xFFE3E7E1),
    picture = Color(0xFFEEF1EC),
    markInk = Brand.Graphite,
    markAccent = Brand.Forest,
    hero = Brand.Graphite,
    heroInk = Brand.Silver,
    heroAccent = Brand.Sage,
    heroText = Brand.Mist,
    heroGood = Brand.Sage,
    heroMuted = Color(0xFFAEB6B0),
    heroLine = Color(0xFF2E3330),
    heroEdge = null,
    solid = Brand.Forest,
    onSolid = Color.White,
    alarm = Brand.Forest,
)

private val DarkExtras = BridgeColors(
    dark = true,
    card = Color(0xFF111312),
    cardLine = Color(0xFF242826),
    picture = Brand.Graphite,
    markInk = Brand.Silver,
    markAccent = Brand.Sage,
    // Black, gray and white, with the green of the phone as the only color. The big card is the
    // graphite of the brand, as by day.
    hero = Brand.Graphite,
    heroInk = Brand.Silver,
    heroAccent = Brand.Sage,
    heroText = Brand.Mist,
    heroGood = Brand.Sage,
    heroMuted = Color(0xFFAEB6B0),
    heroLine = Color(0xFF2B302D),
    heroEdge = null,
    solid = Brand.Mist,
    onSolid = Brand.Graphite,
    alarm = Color.Black,
)

private val LocalBridgeColors = staticCompositionLocalOf { LightExtras }

val bridgeColors: BridgeColors
    @Composable @ReadOnlyComposable get() = LocalBridgeColors.current

/**
 * The fonts of the system, as the brand asks. A Pixel has Google Sans and shows the titles with it;
 * any other phone uses its own.
 */
private val Display = FontFamily(
    Font(DeviceFontFamilyName("google-sans"), FontWeight.Normal),
    Font(DeviceFontFamilyName("google-sans"), FontWeight.Medium),
    Font(DeviceFontFamilyName("google-sans"), FontWeight.Bold),
)
private val Text = FontFamily(
    Font(DeviceFontFamilyName("google-sans-text"), FontWeight.Normal),
    Font(DeviceFontFamilyName("google-sans-text"), FontWeight.Medium),
    Font(DeviceFontFamilyName("google-sans-text"), FontWeight.Bold),
)

private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = Display, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = Text, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private val Type = Typography(
    displayLarge = display(48, 52, tracking = -0.02),
    displayMedium = display(40, 44, tracking = -0.02),
    displaySmall = display(34, 40, tracking = -0.015),
    headlineLarge = display(30, 36, tracking = -0.01),
    headlineMedium = display(26, 32, tracking = -0.01),
    headlineSmall = display(22, 28),
    titleLarge = display(20, 26, FontWeight.Medium),
    titleMedium = display(16, 22, FontWeight.Medium),
    titleSmall = text(14, 20, FontWeight.Medium, 0.005),
    bodyLarge = text(16, 24),
    bodyMedium = text(14, 20, tracking = 0.005),
    bodySmall = text(12, 16, tracking = 0.01),
    labelLarge = text(14, 20, FontWeight.Medium, 0.005),
    labelMedium = text(12, 16, FontWeight.Medium, 0.02),
    labelSmall = text(11, 16, FontWeight.Medium, 0.03),
)

private val Forms = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun BridgeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBridgeColors provides if (dark) DarkExtras else LightExtras) {
        val scheme = if (dark) Dark else Light
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = Forms) {
            // What is written straight on the background takes its ink from the theme, not black.
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}
