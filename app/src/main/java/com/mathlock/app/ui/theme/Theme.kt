package com.mathlock.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = Sky400,
    onPrimary = Slate950,
    primaryContainer = Sky900,
    onPrimaryContainer = Slate100,
    secondary = Slate400,
    onSecondary = Slate950,
    background = Slate950,
    onBackground = Slate100,
    surface = Slate900,
    onSurface = Slate100,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate400,
    surfaceContainerLow = Slate900,
    surfaceContainer = Slate800,
    outline = Slate700,
    tertiary = Amber500,
    tertiaryContainer = Amber950,
    onTertiaryContainer = Amber100
)

private val LightColorScheme = lightColorScheme(
    primary = Sky600,
    onPrimary = White,
    primaryContainer = Slate100,
    onPrimaryContainer = Sky900,
    secondary = Slate700,
    onSecondary = White,
    background = Slate50,
    onBackground = Slate900,
    surface = White,
    onSurface = Slate900,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate700,
    surfaceContainerLow = White,
    surfaceContainer = Slate100,
    outline = Slate200,
    tertiary = Amber900,
    tertiaryContainer = Amber100,
    onTertiaryContainer = Amber900
)

@Composable
fun MathLockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MathLockTypography,
        content = content
    )
}
