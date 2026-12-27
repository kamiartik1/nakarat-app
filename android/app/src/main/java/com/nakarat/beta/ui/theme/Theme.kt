package com.nakarat.beta.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val NakaratColors = darkColorScheme(
    primary = NakaratCrimson,
    onPrimary = PrimaryText,
    secondary = WarmAmber,
    onSecondary = Canvas,
    tertiary = BosphorusTeal,
    background = Canvas,
    onBackground = PrimaryText,
    surface = CardSurface,
    onSurface = PrimaryText,
    surfaceVariant = SecondarySurface,
    onSurfaceVariant = SecondaryText,
    outline = BorderSubtle,
)

@Composable
fun NakaratTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NakaratColors,
        typography = NakaratTypography,
        content = content,
    )
}
