package com.tayyab.marketplace.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tayyab.marketplace.R

// ---- "Royal White" palette: white surfaces, royal blue actions, thin gold lines ----
val Navy = Color(0xFFF5F7FC)      // page background
val Navy2 = Color(0xFFFFFFFF)     // bars
val Card = Color(0xFFFFFFFF)      // cards
val Card2 = Color(0xFFEEF3FF)     // soft blue fill
val Line = Color(0xFFE3E8F2)      // hairlines
val Ink = Color(0xFF0B1A3A)       // main text
val Muted = Color(0xFF64748B)     // secondary text
val Gold = Color(0xFF1D4ED8)      // primary accent (royal blue)
val Gold2 = Color(0xFF1E3A8A)     // strong accent text (deep blue)
val Brass = Color(0xFFC9A227)     // gold lines & premium highlights
val BrassSoft = Color(0xFFF3E3A6)
val Green = Color(0xFF16A34A)
val Red = Color(0xFFDC2626)
val Amber = Color(0xFFD97706)
val Blue = Color(0xFF2563EB)
val Violet = Color(0xFF7C3AED)
val OnPrimary = Color.White

val GoldBrush = Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF1D4ED8), Color(0xFF1E3A8A)))
val BrassBrush = Brush.linearGradient(listOf(Color(0xFFE8C96A), Color(0xFFC9A227), Color(0xFFA8841A)))
val HeroBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFEFF4FF), Color(0xFFE4ECFF)))
val DeepBrush = Brush.linearGradient(listOf(Color(0xFF0B2A6F), Color(0xFF1D4ED8)))

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_bold, FontWeight.SemiBold)
)

private fun t(size: Int, w: FontWeight, lh: Int = (size * 1.35).toInt()) = TextStyle(fontFamily = Poppins, fontWeight = w, fontSize = size.sp, lineHeight = lh.sp)

private val Type = Typography(
    displaySmall = t(30, FontWeight.Bold), headlineMedium = t(25, FontWeight.Bold), headlineSmall = t(21, FontWeight.Bold),
    titleLarge = t(18, FontWeight.Bold), titleMedium = t(16, FontWeight.SemiBold), titleSmall = t(14, FontWeight.SemiBold),
    bodyLarge = t(15, FontWeight.Normal), bodyMedium = t(14, FontWeight.Normal), bodySmall = t(12, FontWeight.Normal),
    labelLarge = t(14, FontWeight.Medium), labelMedium = t(12, FontWeight.Medium), labelSmall = t(11, FontWeight.Medium)
)

@Composable
fun CeoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Gold, onPrimary = OnPrimary, primaryContainer = Card2, onPrimaryContainer = Gold2,
            secondary = Brass, onSecondary = Color.White, tertiary = Violet,
            background = Navy, onBackground = Ink, surface = Card, onSurface = Ink, surfaceVariant = Card2, onSurfaceVariant = Muted,
            surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2, surfaceContainerLow = Navy, surfaceContainerLowest = Card,
            outline = Line, outlineVariant = Line, error = Red
        ),
        typography = Type,
        content = content
    )
}
