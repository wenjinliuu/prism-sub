package com.prismsub.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.prismsub.app.model.ThemeMode

@Immutable
data class PrismExtendedColors(
    val canvas: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val hairline: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val teal: Color,
    val tealSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val crimson: Color,
    val crimsonSoft: Color,
)

private val LightExtended = PrismExtendedColors(
    canvas = Color(0xFFF4F6FA),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFEEF2F7),
    hairline = Color(0xFFE1E6EF),
    inkPrimary = Color(0xFF0F172A),
    inkSecondary = Color(0xFF475569),
    inkTertiary = Color(0xFF8391A5),
    accent = Color(0xFF0A66D6),
    accentSoft = Color(0xFFE8F1FD),
    teal = Color(0xFF0D9488),
    tealSoft = Color(0xFFE6F7F5),
    amber = Color(0xFFC26A0A),
    amberSoft = Color(0xFFFEF3E2),
    crimson = Color(0xFFDC2626),
    crimsonSoft = Color(0xFFFEECEC),
)

private val DarkExtended = PrismExtendedColors(
    canvas = Color(0xFF090C12),
    surfaceElevated = Color(0xFF121722),
    surfaceSubtle = Color(0xFF1A2130),
    hairline = Color(0xFF232C3D),
    inkPrimary = Color(0xFFF1F5F9),
    inkSecondary = Color(0xFF94A3B8),
    inkTertiary = Color(0xFF64748B),
    accent = Color(0xFF3898FF),
    accentSoft = Color(0xFF13263E),
    teal = Color(0xFF2DD4BF),
    tealSoft = Color(0xFF112C2B),
    amber = Color(0xFFF59E0B),
    amberSoft = Color(0xFF2E2210),
    crimson = Color(0xFFF87171),
    crimsonSoft = Color(0xFF32161A),
)

private val LightMaterial = lightColorScheme(
    primary = Color(0xFF0A66D6),
    onPrimary = Color.White,
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F7),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFE1E6EF),
    error = Color(0xFFDC2626),
)

private val DarkMaterial = darkColorScheme(
    primary = Color(0xFF3898FF),
    onPrimary = Color(0xFF061529),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF05201E),
    background = Color(0xFF090C12),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF121722),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1A2130),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF232C3D),
    error = Color(0xFFF87171),
)

private val PrismTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

val LocalPrismColors = staticCompositionLocalOf { LightExtended }

@Composable
fun PrismSubTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val extended = if (dark) DarkExtended else LightExtended
    val scheme = if (dark) DarkMaterial else LightMaterial

    CompositionLocalProvider(LocalPrismColors provides extended) {
        MaterialTheme(
            colorScheme = scheme,
            typography = PrismTypography,
            content = content,
        )
    }
}
