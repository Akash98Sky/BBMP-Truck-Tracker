package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val BbmpLightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = MarigoldSecondary,
    onSecondary = MarigoldOnSecondary,
    secondaryContainer = MarigoldContainer,
    onSecondaryContainer = MarigoldOnContainer,
    tertiary = DryWasteBlue,
    onTertiary = EmeraldOnPrimary,
    tertiaryContainer = DryWasteContainer,
    onTertiaryContainer = DryWasteOnContainer,
    error = AlertCrimson,
    onError = EmeraldOnPrimary,
    errorContainer = AlertContainer,
    onErrorContainer = AlertOnContainer,
    background = WarmPaperBg,
    onBackground = ForestInk,
    surface = WarmSurface,
    onSurface = ForestInk,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = ForestInkMuted,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant
)

private val BbmpDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = RadarCrimsonGlow,
    onError = AlertOnContainer,
    errorContainer = AlertCrimson,
    onErrorContainer = AlertContainer,
    background = RadarSlateBg,
    onBackground = RadarTextPrimary,
    surface = RadarSlateSurface,
    onSurface = RadarTextPrimary,
    surfaceVariant = RadarSlateElevated,
    onSurfaceVariant = RadarTextMuted,
    outline = ColorTokens.DarkOutline,
    outlineVariant = ColorTokens.DarkOutlineVariant
)

private object ColorTokens {
    val DarkOutline = androidx.compose.ui.graphics.Color(0xFF42594E)
    val DarkOutlineVariant = androidx.compose.ui.graphics.Color(0xFF283B32)
}

val BbmpShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun NammaBbmpTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BbmpDarkColorScheme
        else -> BbmpLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = BbmpTypography,
        shapes = BbmpShapes,
        content = content
    )
}
