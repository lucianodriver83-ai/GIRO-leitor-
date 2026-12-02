package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkCockpitColorScheme = darkColorScheme(
    primary = EmeraldSignal,
    onPrimary = Color(0xFF00210E),
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldSignal,
    secondary = CyanTelemetry,
    onSecondary = Color(0xFF001E2E),
    secondaryContainer = CyanContainer,
    onSecondaryContainer = CyanTelemetry,
    tertiary = AmberWarn,
    onTertiary = Color(0xFF2B1C00),
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarn,
    error = CoralReject,
    onError = Color(0xFF2D0003),
    errorContainer = CoralContainer,
    onErrorContainer = CoralReject,
    background = AsphaltNight,
    onBackground = OffWhiteText,
    surface = CarbonSurface,
    onSurface = OffWhiteText,
    surfaceVariant = ElevatedCarbon,
    onSurfaceVariant = MutedSlateText,
    outline = BorderSlate,
    outlineVariant = Color(0xFF1F2A37)
)

private val LightCockpitColorScheme = lightColorScheme(
    primary = DaylightEmerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2F8E3),
    onPrimaryContainer = Color(0xFF00210E),
    secondary = DaylightCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EEFC),
    onSecondaryContainer = Color(0xFF001E2E),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFECB3),
    onTertiaryContainer = Color(0xFF2E1A00),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = DaylightBg,
    onBackground = DaylightText,
    surface = DaylightSurface,
    onSurface = DaylightText,
    surfaceVariant = DaylightElevated,
    onSurfaceVariant = DaylightMuted,
    outline = DaylightBorder,
    outlineVariant = Color(0xFFE2E8F0)
)

val RotaLucroShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RotaLucroTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkCockpitColorScheme else LightCockpitColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RotaLucroTypography,
        shapes = RotaLucroShapes,
        content = content
    )
}
