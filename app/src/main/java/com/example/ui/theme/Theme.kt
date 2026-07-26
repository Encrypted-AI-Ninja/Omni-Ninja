package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CyberColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = CarbonBlack,
    secondary = CyberCrimson,
    onSecondary = OffWhite,
    background = CarbonBlack,
    onBackground = OffWhite,
    surface = SlateGrey,
    onSurface = OffWhite,
    tertiary = SuccessGreen,
    onTertiary = CarbonBlack,
    surfaceVariant = MutedSlate,
    onSurfaceVariant = OffWhite
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CyberColorScheme,
        typography = Typography,
        content = content
    )
}
