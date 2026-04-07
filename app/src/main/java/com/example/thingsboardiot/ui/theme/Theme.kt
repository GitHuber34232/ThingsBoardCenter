package com.example.thingsboardiot.ui.theme

import android.app.Activity
import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = SkyBlueDark,
    secondary = SignalGreenDark,
    tertiary = AlertRedDark,
    background = NightBackground,
    surface = InkSurface,
    surfaceVariant = Slate,
    onPrimary = Slate,
    onSecondary = Slate,
    onBackground = Mist,
    onSurface = Mist,
    onSurfaceVariant = Mist.copy(alpha = 0.74f)
)

private val LightColorScheme = lightColorScheme(
    primary = SkyBlue,
    secondary = SignalGreen,
    tertiary = AlertRed,
    background = Sand,
    surface = DawnSurface,
    surfaceVariant = Mist,
    onPrimary = DawnSurface,
    onSecondary = DawnSurface,
    onBackground = Slate,
    onSurface = Slate,
    onSurfaceVariant = Slate.copy(alpha = 0.68f)
)

@Composable
fun ThingsBoardIoTTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val context = LocalContext.current
    if (context is Activity) {
        val window: Window = context.window
        SideEffect {
            updateSystemBars(window = window, darkTheme = darkTheme, backgroundColor = colorScheme.background.toArgb(), navigationColor = colorScheme.surface.toArgb())
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Suppress("DEPRECATION")
private fun updateSystemBars(window: Window, darkTheme: Boolean, backgroundColor: Int, navigationColor: Int) {
    window.statusBarColor = backgroundColor
    window.navigationBarColor = navigationColor
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !darkTheme
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !darkTheme
}