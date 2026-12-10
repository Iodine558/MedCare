package com.example.medcare.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// MedCare Brand Palette
val MedCarePrimaryLight = Color(0xFF006194)
val MedCareOnPrimaryLight = Color(0xFFFFFFFF)
val MedCarePrimaryContainerLight = Color(0xFFD3E4FF)
val MedCareOnPrimaryContainerLight = Color(0xFF001D32)

val MedCareSecondaryLight = Color(0xFF006A61)
val MedCareOnSecondaryLight = Color(0xFFFFFFFF)
val MedCareSecondaryContainerLight = Color(0xFFA4F2E6)
val MedCareOnSecondaryContainerLight = Color(0xFF00201D)

val MedCareTertiaryLight = Color(0xFF825100)
val MedCareOnTertiaryLight = Color(0xFFFFFFFF)
val MedCareTertiaryContainerLight = Color(0xFFFFDEAD)
val MedCareOnTertiaryContainerLight = Color(0xFF2A1700)

val MedCareErrorLight = Color(0xFFBA1A1A)
val MedCareOnErrorLight = Color(0xFFFFFFFF)
val MedCareErrorContainerLight = Color(0xFFFFDAD6)
val MedCareOnErrorContainerLight = Color(0xFF410002)

val MedCareBackgroundLight = Color(0xFFFAF8FF)
val MedCareOnBackgroundLight = Color(0xFF131B2E)
val MedCareSurfaceLight = Color(0xFFFFFFFF)
val MedCareOnSurfaceLight = Color(0xFF131B2E)
val MedCareSurfaceVariantLight = Color(0xFFEAEBF7)
val MedCareOnSurfaceVariantLight = Color(0xFF3F4850)
val MedCareOutlineLight = Color(0xFF5A636C)
val MedCareOutlineVariantLight = Color(0xFFD5DAE5)

// Dark Palette (WCAG AA compliant contrast)
val MedCarePrimaryDark = Color(0xFF8ACEFF)
val MedCareOnPrimaryDark = Color(0xFF003452)
val MedCarePrimaryContainerDark = Color(0xFF004972)
val MedCareOnPrimaryContainerDark = Color(0xFFD3E4FF)

val MedCareSecondaryDark = Color(0xFF6AD8C9)
val MedCareOnSecondaryDark = Color(0xFF003732)
val MedCareSecondaryContainerDark = Color(0xFF005049)
val MedCareOnSecondaryContainerDark = Color(0xFFA4F2E6)

val MedCareTertiaryDark = Color(0xFFFFB95C)
val MedCareOnTertiaryDark = Color(0xFF452B00)
val MedCareTertiaryContainerDark = Color(0xFF623E00)
val MedCareOnTertiaryContainerDark = Color(0xFFFFDEAD)

val MedCareErrorDark = Color(0xFFFFB4AB)
val MedCareOnErrorDark = Color(0xFF690005)
val MedCareErrorContainerDark = Color(0xFF93000A)
val MedCareOnErrorContainerDark = Color(0xFFFFDAD6)

val MedCareBackgroundDark = Color(0xFF0F1420)
val MedCareOnBackgroundDark = Color(0xFFE6E8F2)
val MedCareSurfaceDark = Color(0xFF171D2B)
val MedCareOnSurfaceDark = Color(0xFFE6E8F2)
val MedCareSurfaceVariantDark = Color(0xFF252C3D)
val MedCareOnSurfaceVariantDark = Color(0xFFC1C7D2)
val MedCareOutlineDark = Color(0xFF8C94A0)
val MedCareOutlineVariantDark = Color(0xFF343D52)

val MedCareLightColorScheme = lightColorScheme(
    primary = MedCarePrimaryLight,
    onPrimary = MedCareOnPrimaryLight,
    primaryContainer = MedCarePrimaryContainerLight,
    onPrimaryContainer = MedCareOnPrimaryContainerLight,
    secondary = MedCareSecondaryLight,
    onSecondary = MedCareOnSecondaryLight,
    secondaryContainer = MedCareSecondaryContainerLight,
    onSecondaryContainer = MedCareOnSecondaryContainerLight,
    tertiary = MedCareTertiaryLight,
    onTertiary = MedCareOnTertiaryLight,
    tertiaryContainer = MedCareTertiaryContainerLight,
    onTertiaryContainer = MedCareOnTertiaryContainerLight,
    error = MedCareErrorLight,
    onError = MedCareOnErrorLight,
    errorContainer = MedCareErrorContainerLight,
    onErrorContainer = MedCareOnErrorContainerLight,
    background = MedCareBackgroundLight,
    onBackground = MedCareOnBackgroundLight,
    surface = MedCareSurfaceLight,
    onSurface = MedCareOnSurfaceLight,
    surfaceVariant = MedCareSurfaceVariantLight,
    onSurfaceVariant = MedCareOnSurfaceVariantLight,
    outline = MedCareOutlineLight,
    outlineVariant = MedCareOutlineVariantLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F6FF),
    surfaceContainer = Color(0xFFEDF0FF),
    surfaceContainerHigh = Color(0xFFE4E8FA),
    surfaceContainerHighest = Color(0xFFDAE0F5)
)

val MedCareDarkColorScheme = darkColorScheme(
    primary = MedCarePrimaryDark,
    onPrimary = MedCareOnPrimaryDark,
    primaryContainer = MedCarePrimaryContainerDark,
    onPrimaryContainer = MedCareOnPrimaryContainerDark,
    secondary = MedCareSecondaryDark,
    onSecondary = MedCareOnSecondaryDark,
    secondaryContainer = MedCareSecondaryContainerDark,
    onSecondaryContainer = MedCareOnSecondaryContainerDark,
    tertiary = MedCareTertiaryDark,
    onTertiary = MedCareOnTertiaryDark,
    tertiaryContainer = MedCareTertiaryContainerDark,
    onTertiaryContainer = MedCareOnTertiaryContainerDark,
    error = MedCareErrorDark,
    onError = MedCareOnErrorDark,
    errorContainer = MedCareErrorContainerDark,
    onErrorContainer = MedCareOnErrorContainerDark,
    background = MedCareBackgroundDark,
    onBackground = MedCareOnBackgroundDark,
    surface = MedCareSurfaceDark,
    onSurface = MedCareOnSurfaceDark,
    surfaceVariant = MedCareSurfaceVariantDark,
    onSurfaceVariant = MedCareOnSurfaceVariantDark,
    outline = MedCareOutlineDark,
    outlineVariant = MedCareOutlineVariantDark,
    surfaceContainerLowest = Color(0xFF0B0F19),
    surfaceContainerLow = Color(0xFF151B28),
    surfaceContainer = Color(0xFF1B2232),
    surfaceContainerHigh = Color(0xFF232B3E),
    surfaceContainerHighest = Color(0xFF2C354C)
)

@Immutable
data class MedCareExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val surfaceSubtle: Color,
    val bannerDark: Color,
    val onBannerDark: Color,
    val bannerDarkAccent: Color
)

val LightExtendedColors = MedCareExtendedColors(
    success = Color(0xFF006A61),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFD2F7F0),
    onSuccessContainer = Color(0xFF00201D),
    warning = Color(0xFF825100),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFE5B8),
    onWarningContainer = Color(0xFF2A1700),
    info = Color(0xFF006194),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFEAEDFF),
    onInfoContainer = Color(0xFF001D32),
    surfaceSubtle = Color(0xFFF2F3FF),
    bannerDark = Color(0xFF131B2E),
    onBannerDark = Color(0xFFFFFFFF),
    bannerDarkAccent = Color(0xFF89F5E7)
)

val DarkExtendedColors = MedCareExtendedColors(
    success = Color(0xFF6AD8C9),
    onSuccess = Color(0xFF003732),
    successContainer = Color(0xFF005049),
    onSuccessContainer = Color(0xFFA4F2E6),
    warning = Color(0xFFFFB95C),
    onWarning = Color(0xFF452B00),
    warningContainer = Color(0xFF623E00),
    onWarningContainer = Color(0xFFFFDEAD),
    info = Color(0xFF8ACEFF),
    onInfo = Color(0xFF003452),
    infoContainer = Color(0xFF004972),
    onInfoContainer = Color(0xFFD3E4FF),
    surfaceSubtle = Color(0xFF1F2637),
    bannerDark = Color(0xFF1E2942),
    onBannerDark = Color(0xFFE6E8F2),
    bannerDarkAccent = Color(0xFF6AD8C9)
)

val LocalMedCareColors = staticCompositionLocalOf { LightExtendedColors }
