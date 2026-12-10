package com.example.medcare.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Screen size categories based on Material 3 Window Size Classes.
 */
enum class MedCareWindowSizeClass {
    COMPACT_SMALL,  // < 360dp (Small phones)
    COMPACT_NORMAL, // 360dp .. 599dp (Standard phones)
    MEDIUM,         // 600dp .. 839dp (Tablets portrait / Foldables)
    EXPANDED        // >= 840dp (Tablets landscape / Desktop)
}

/**
 * CompositionLocal to access the current screen's responsive text scale factor.
 */
val LocalResponsiveTextScale = staticCompositionLocalOf { 1.0f }

/**
 * CompositionLocal to access the current window size class.
 */
val LocalMedCareWindowSizeClass = staticCompositionLocalOf { MedCareWindowSizeClass.COMPACT_NORMAL }

/**
 * Convenience accessor for semantic extended MedCare colors.
 */
val MaterialTheme.medCareColors: MedCareExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMedCareColors.current

/**
 * Calculates a gentle width-based scale factor without interfering with system fontScale.
 * Baseline screen width is 360dp (scale 1.0f).
 */
fun calculateResponsiveTextScale(screenWidthDp: Int): Float {
    return when {
        screenWidthDp < 360 -> (screenWidthDp / 360f).coerceIn(0.90f, 0.98f)
        screenWidthDp in 360..599 -> 1.0f
        screenWidthDp in 600..839 -> 1.08f
        else -> 1.15f
    }
}

/**
 * Determines the WindowSizeClass from screen width.
 */
fun getMedCareWindowSizeClass(screenWidthDp: Int): MedCareWindowSizeClass {
    return when {
        screenWidthDp < 360 -> MedCareWindowSizeClass.COMPACT_SMALL
        screenWidthDp < 600 -> MedCareWindowSizeClass.COMPACT_NORMAL
        screenWidthDp < 840 -> MedCareWindowSizeClass.MEDIUM
        else -> MedCareWindowSizeClass.EXPANDED
    }
}

@Composable
fun MedCareTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp

    val textScaleFactor = remember(screenWidthDp) {
        calculateResponsiveTextScale(screenWidthDp)
    }

    val windowSizeClass = remember(screenWidthDp) {
        getMedCareWindowSizeClass(screenWidthDp)
    }

    val colorScheme = if (darkTheme) MedCareDarkColorScheme else MedCareLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val responsiveTypography = remember(textScaleFactor) {
        createResponsiveTypography(textScaleFactor)
    }

    CompositionLocalProvider(
        LocalMedCareColors provides extendedColors,
        LocalResponsiveTextScale provides textScaleFactor,
        LocalMedCareWindowSizeClass provides windowSizeClass
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = responsiveTypography,
            shapes = MedCareShapes,
            content = content
        )
    }
}
