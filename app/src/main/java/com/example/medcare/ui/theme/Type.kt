package com.example.medcare.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Creates Material 3 Typography for MedCare with gentle screen-width scaling.
 * System accessibility fontScale is automatically applied by Compose via sp units.
 */
fun createResponsiveTypography(scaleFactor: Float): Typography {
    return Typography(
        displayLarge = TextStyle(
            fontSize = (40 * scaleFactor).sp,
            lineHeight = (48 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        ),
        displayMedium = TextStyle(
            fontSize = (34 * scaleFactor).sp,
            lineHeight = (42 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        ),
        displaySmall = TextStyle(
            fontSize = (28 * scaleFactor).sp,
            lineHeight = (36 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineLarge = TextStyle(
            fontSize = (26 * scaleFactor).sp,
            lineHeight = (34 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineMedium = TextStyle(
            fontSize = (22 * scaleFactor).sp,
            lineHeight = (28 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineSmall = TextStyle(
            fontSize = (20 * scaleFactor).sp,
            lineHeight = (26 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleLarge = TextStyle(
            fontSize = (18 * scaleFactor).sp,
            lineHeight = (24 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleMedium = TextStyle(
            fontSize = (16 * scaleFactor).sp,
            lineHeight = (22 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleSmall = TextStyle(
            fontSize = (14 * scaleFactor).sp,
            lineHeight = (20 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        bodyLarge = TextStyle(
            fontSize = (16 * scaleFactor).sp,
            lineHeight = (24 * scaleFactor).sp,
            fontWeight = FontWeight.Normal
        ),
        bodyMedium = TextStyle(
            fontSize = (14 * scaleFactor).sp,
            lineHeight = (20 * scaleFactor).sp,
            fontWeight = FontWeight.Normal
        ),
        bodySmall = TextStyle(
            fontSize = (12 * scaleFactor).sp,
            lineHeight = (16 * scaleFactor).sp,
            fontWeight = FontWeight.Normal
        ),
        labelLarge = TextStyle(
            fontSize = (14 * scaleFactor).sp,
            lineHeight = (20 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        labelMedium = TextStyle(
            fontSize = (12 * scaleFactor).sp,
            lineHeight = (16 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold
        ),
        labelSmall = TextStyle(
            fontSize = (11 * scaleFactor).sp,
            lineHeight = (14 * scaleFactor).sp,
            fontWeight = FontWeight.Bold
        )
    )
}
