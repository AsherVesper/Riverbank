package com.riverbank.money.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Semantic slots are mapped onto Material roles so screens never hardcode a colour:
 *   primary  = the only accent (actionable)
 *   error    = overspend, a signal rather than an alarm
 *   tertiary = settled / paid off
 *   surfaceVariant + outline = ink tiers and hairlines
 */
private val LightScheme = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = Teal,
    secondary = InkSecondary,
    onSecondary = Canvas,
    tertiary = Sage,
    onTertiary = Color.White,
    error = Amber,
    onError = Color.White,
    background = Canvas,
    onBackground = InkPrimary,
    surface = Surface,
    onSurface = InkPrimary,
    surfaceVariant = Surface,
    onSurfaceVariant = InkSecondary,
    outline = InkTertiary,
    outlineVariant = Hairline,
)

private val DarkScheme = darkColorScheme(
    primary = TealDark,
    onPrimary = Color(0xFF0E2120),
    primaryContainer = Color(0xFF1E3634),
    onPrimaryContainer = TealDark,
    secondary = InkSecondaryDark,
    onSecondary = CanvasDark,
    tertiary = SageDark,
    onTertiary = Color(0xFF14201A),
    error = AmberDark,
    onError = Color(0xFF2A1F0C),
    background = CanvasDark,
    onBackground = InkPrimaryDark,
    surface = SurfaceDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceDark,
    onSurfaceVariant = InkSecondaryDark,
    outline = InkTertiaryDark,
    outlineVariant = HairlineDark,
)

private val RiverbankShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RiverbankTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // No platform stretch/glow at the edges: it deforms the whole content plane, which reads as soft
    // plastic. The page skeleton carries the edge signal instead (fixed header + lift hairline).
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.LocalOverscrollConfiguration provides null,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = RiverbankTypography,
            shapes = RiverbankShapes,
            content = content,
        )
    }
}
