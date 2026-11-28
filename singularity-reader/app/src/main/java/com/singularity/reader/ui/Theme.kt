package com.singularity.reader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Violet = Color(0xFF7C6CFF)
val Mint = Color(0xFF3DD9B4)
val Coral = Color(0xFFFF6B8B)

private val Dark = darkColorScheme(
    primary = Violet, onPrimary = Color.White,
    secondary = Mint, onSecondary = Color(0xFF00201A),
    tertiary = Coral,
    background = Color(0xFF0E0F1A), onBackground = Color(0xFFE8E8F2),
    surface = Color(0xFF171829), onSurface = Color(0xFFE8E8F2),
    surfaceVariant = Color(0xFF22243A), onSurfaceVariant = Color(0xFF9EA0B8),
    outline = Color(0xFF34364F),
)

private val Light = lightColorScheme(
    primary = Color(0xFF5B4BE0), onPrimary = Color.White,
    secondary = Color(0xFF0E9E80), onSecondary = Color.White,
    tertiary = Color(0xFFE0446A),
    background = Color(0xFFF4F4FA), onBackground = Color(0xFF16172A),
    surface = Color.White, onSurface = Color(0xFF16172A),
    surfaceVariant = Color(0xFFEAEAF4), onSurfaceVariant = Color(0xFF5E6078),
    outline = Color(0xFFD6D6E4),
)

@Composable
fun ReaderTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = base.copy(
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
            titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 26.sp),
        ),
        content = content,
    )
}
