package com.destinationalert.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

// Brand palette
val Navy900 = Color(0xFF0B2545)
val Navy700 = Color(0xFF13315C)
val Navy100 = Color(0xFFD6E2F3)
val Teal600 = Color(0xFF13807A)
val Teal300 = Color(0xFF5CC8BF)
val Teal100 = Color(0xFFCDEFEC)
val Amber500 = Color(0xFFF2A541)
val Amber200 = Color(0xFFFFD9A3)
val Neutral50 = Color(0xFFF6F7F9)
val Neutral900 = Color(0xFF0E1520)
val Danger = Color(0xFFC62828)

private val LightColors = lightColorScheme(
    primary = Navy900,
    onPrimary = Color.White,
    primaryContainer = Navy100,
    onPrimaryContainer = Navy900,
    secondary = Teal600,
    onSecondary = Color.White,
    secondaryContainer = Teal100,
    onSecondaryContainer = Color(0xFF003733),
    tertiary = Amber500,
    onTertiary = Color(0xFF2B1700),
    tertiaryContainer = Amber200,
    onTertiaryContainer = Color(0xFF2B1700),
    background = Neutral50,
    onBackground = Color(0xFF151A21),
    surface = Color.White,
    onSurface = Color(0xFF151A21),
    surfaceVariant = Color(0xFFE6E9EF),
    onSurfaceVariant = Color(0xFF444B57),
    outline = Color(0xFF8A93A3),
    error = Danger,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C4EC),
    onPrimary = Color(0xFF0A1F3B),
    primaryContainer = Navy700,
    onPrimaryContainer = Navy100,
    secondary = Teal300,
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF00504A),
    onSecondaryContainer = Teal100,
    tertiary = Amber500,
    onTertiary = Color(0xFF2B1700),
    tertiaryContainer = Color(0xFF5E3B00),
    onTertiaryContainer = Amber200,
    background = Neutral900,
    onBackground = Color(0xFFE3E7EE),
    surface = Color(0xFF151D2A),
    onSurface = Color(0xFFE3E7EE),
    surfaceVariant = Color(0xFF2A3342),
    onSurfaceVariant = Color(0xFFC1C8D4),
    outline = Color(0xFF8A93A3),
    error = Color(0xFFFFB4AB),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

/** Semantic colours not covered by Material roles. */
@Immutable
data class StatusColors(val ok: Color, val warning: Color, val danger: Color)

val LocalStatusColors = staticCompositionLocalOf { StatusColors(Teal600, Amber500, Danger) }

/** Minimum touch target used for primary journey controls (larger than the 48dp guideline). */
val LargeTouchTarget = 64.dp

@Composable
fun DestinationAlertTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    androidx.compose.runtime.CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) StatusColors(Teal300, Amber500, Color(0xFFFF8A80)) else StatusColors(Teal600, Color(0xFFB86E00), Danger),
    ) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
