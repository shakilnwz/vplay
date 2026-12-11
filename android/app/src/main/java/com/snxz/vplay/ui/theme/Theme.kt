package com.snxz.vplay.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val FallbackDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFC2C9BD),
    onSecondary = Color(0xFF2B3229),
    secondaryContainer = Color(0xFF41493F),
    onSecondaryContainer = Color(0xFFDEE5D8),
    tertiary = Color(0xFF7FCFFF),
    onTertiary = Color(0xFF00344C),
    tertiaryContainer = Color(0xFF004C6D),
    onTertiaryContainer = Color(0xFFC5E7FF),
    background = Color(0xFF0F1117),
    onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF11131A),
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF242834),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF0B0D12),
    surfaceContainerLow = Color(0xFF171A23),
    surfaceContainer = Color(0xFF1C202B),
    surfaceContainerHigh = Color(0xFF262B38),
    surfaceContainerHighest = Color(0xFF313746),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474F)
)

private val FallbackLightColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF535F70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E3F7),
    onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF006493),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCAE6FF),
    onTertiaryContainer = Color(0xFF001E30),
    background = Color(0xFFF8F9FD),
    onBackground = Color(0xFF1A1C20),
    surface = Color(0xFFF8F9FD),
    onSurface = Color(0xFF1A1C20),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44474F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F4FA),
    surfaceContainer = Color(0xFFECEEF6),
    surfaceContainerHigh = Color(0xFFE6E8F0),
    surfaceContainerHighest = Color(0xFFE0E2EC),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0)
)

@Composable
fun VPlayTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    forceDark: Boolean = false,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val useDark = forceDark || darkTheme
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> FallbackDarkColorScheme
        else -> FallbackLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VPlayTypography,
        content = content
    )
}
