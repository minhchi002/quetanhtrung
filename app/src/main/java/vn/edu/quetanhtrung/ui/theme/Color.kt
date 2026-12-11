package vn.edu.quetanhtrung.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

val Emerald = Color(0xFF10B981)
val EmeraldDark = Color(0xFF059669)
val EmeraldDeep = Color(0xFF047857)
val EmeraldLight = Color(0xFF34D399)
val Crimson = Color(0xFFE11D48)
val CrimsonDark = Color(0xFFBE123C)

// White text on these gradients stays above a 3.7:1 contrast ratio.
val PrimaryGradient = Brush.horizontalGradient(listOf(EmeraldDark, EmeraldDeep))
val DestructiveGradient = Brush.horizontalGradient(listOf(Crimson, CrimsonDark))

/** Colors for the app's own components. Read them with `AppTheme.colors`. */
@Immutable
class AppColors(
    val isDark: Boolean,
    val canvasTop: Color,
    val canvasMiddle: Color,
    val canvasBottom: Color,
    val card: Brush,
    val cardBorder: Brush,
    val dialog: Color,
    /** Opaque strip behind the sticky header on the result screen. */
    val header: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    /** Emerald for text and icons. */
    val accent: Color,
    /** Emerald for progress bars, switches and dots. */
    val accentStrong: Color,
    val accentContainer: Color,
    val warning: Color,
    /** Red for text and icons. */
    val destructive: Color,
    val outline: Color,
    val subtleFill: Color
)

val DarkAppColors = AppColors(
    isDark = true,
    canvasTop = Color.Black,
    canvasMiddle = Color(0xFF090D14),
    canvasBottom = Color.Black,
    card = Brush.linearGradient(
        colors = listOf(Color(0xFF28313D).copy(alpha = 0.62f), Color(0xFF111820).copy(alpha = 0.74f)),
        start = Offset.Zero,
        end = Offset.Infinite
    ),
    cardBorder = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.035f))
    ),
    dialog = Color(0xFF1B1D26),
    header = Color.Black,
    textPrimary = Color.White,
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF94A3B8),
    accent = EmeraldLight,
    accentStrong = Emerald,
    accentContainer = Emerald.copy(alpha = 0.15f),
    warning = Color(0xFFF59E0B),
    destructive = Color(0xFFFB7185),
    outline = Color.White.copy(alpha = 0.12f),
    subtleFill = Color.White.copy(alpha = 0.06f)
)

val LightAppColors = AppColors(
    isDark = false,
    canvasTop = Color(0xFFF0F2F5),
    canvasMiddle = Color(0xFFF4F6F8),
    canvasBottom = Color(0xFFEFF1F4),
    card = SolidColor(Color.White),
    cardBorder = SolidColor(Color(0xFFE2E8F0)),
    dialog = Color.White,
    header = Color(0xFFF4F6F8),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    accent = EmeraldDeep,
    accentStrong = EmeraldDark,
    accentContainer = Emerald.copy(alpha = 0.12f),
    warning = Color(0xFFB45309),
    destructive = Crimson,
    outline = Color(0xFFE2E8F0),
    subtleFill = Color.Black.copy(alpha = 0.04f)
)

val LocalAppColors = staticCompositionLocalOf { DarkAppColors }
