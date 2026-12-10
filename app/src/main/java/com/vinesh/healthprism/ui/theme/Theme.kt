package com.vinesh.healthprism.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PrismColors {
    val SamsungSapphire = Color(0xFF38BDF8)
    val SamsungSapphireDark = Color(0xFF0284C7)
    val GoogleEmerald = Color(0xFF34D399)
    val GoogleEmeraldDark = Color(0xFF059669)
    val WarningAmber = Color(0xFFF59E0B)
    val CriticalRose = Color(0xFFF43F5E)

    val DarkBg = Color(0xFF080D1A)
    val DarkSurface = Color(0xFF11182B)
    val DarkSurfaceElevated = Color(0xFF19233D)
    val DarkBorder = Color(0xFF233252)

    val LightBg = Color(0xFFF4F7FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceElevated = Color(0xFFEDF2FA)
    val LightBorder = Color(0xFFD9E2F0)
}

private val DarkScheme = darkColorScheme(
    primary = PrismColors.SamsungSapphire,
    onPrimary = Color(0xFF051324),
    secondary = PrismColors.GoogleEmerald,
    onSecondary = Color(0xFF042217),
    tertiary = PrismColors.WarningAmber,
    background = PrismColors.DarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = PrismColors.DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = PrismColors.DarkSurfaceElevated,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = PrismColors.DarkBorder,
    error = PrismColors.CriticalRose,
    onError = Color.White
)

private val LightScheme = lightColorScheme(
    primary = PrismColors.SamsungSapphireDark,
    onPrimary = Color.White,
    secondary = PrismColors.GoogleEmeraldDark,
    onSecondary = Color.White,
    tertiary = Color(0xFFD97706),
    background = PrismColors.LightBg,
    onBackground = Color(0xFF0F172A),
    surface = PrismColors.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = PrismColors.LightSurfaceElevated,
    onSurfaceVariant = Color(0xFF475569),
    outline = PrismColors.LightBorder,
    error = Color(0xFFE11D48),
    onError = Color.White
)

private val PrismTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun HealthPrismTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = PrismTypography,
        content = content
    )
}
