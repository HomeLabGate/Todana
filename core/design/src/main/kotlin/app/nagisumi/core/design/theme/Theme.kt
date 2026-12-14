// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val Sans = FontFamily.SansSerif

private val NgTypography = Typography(
    displayLarge = NgType.clockLarge,
    displaySmall = NgType.largeTitle,
    headlineMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.015).em,
    ),
    headlineSmall = NgType.title,
    titleLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = NgType.body,
    bodyMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = NgType.caption,
    labelLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = NgType.label,
    labelSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.02.em,
    ),
)

private val NgScheme = darkColorScheme(
    primary = NgColors.Accent,
    onPrimary = NgColors.OnAccent,
    primaryContainer = NgColors.SurfaceHigh,
    onPrimaryContainer = NgColors.TextPrimary,
    secondary = NgColors.TextSecondary,
    onSecondary = NgColors.Background,
    secondaryContainer = NgColors.SurfaceHigh,
    onSecondaryContainer = NgColors.TextPrimary,
    tertiary = NgColors.TextSecondary,
    background = NgColors.Background,
    onBackground = NgColors.TextPrimary,
    surface = NgColors.Background,
    onSurface = NgColors.TextPrimary,
    surfaceVariant = NgColors.SurfaceHigh,
    onSurfaceVariant = NgColors.TextSecondary,
    surfaceContainerLowest = NgColors.Background,
    surfaceContainerLow = NgColors.Surface,
    surfaceContainer = NgColors.Surface,
    surfaceContainerHigh = NgColors.SurfaceHigh,
    surfaceContainerHighest = NgColors.SurfaceHigh,
    outline = NgColors.TextTertiary,
    outlineVariant = NgColors.Divider,
    error = NgColors.Danger,
)

/** Dark-only theme. There is intentionally no light variant. */
@Composable
fun NagisumiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NgScheme,
        typography = NgTypography,
        content = content,
    )
}
