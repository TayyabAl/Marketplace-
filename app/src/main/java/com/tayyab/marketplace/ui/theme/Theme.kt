package com.tayyab.marketplace.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tayyab.marketplace.R

val Navy = Color(0xFF070B1A)
val Navy2 = Color(0xFF0E1430)
val Card = Color(0xFF131A3A)
val Card2 = Color(0xFF1A2350)
val Line = Color(0xFF27306A)
val Gold = Color(0xFFE9B949)
val Gold2 = Color(0xFFFFD983)
val Ink = Color(0xFFF4F6FF)
val Muted = Color(0xFF98A2CC)
val Green = Color(0xFF22C55E)
val Red = Color(0xFFF43F5E)
val Amber = Color(0xFFF59E0B)
val Blue = Color(0xFF60A5FA)
val Violet = Color(0xFFA78BFA)

val GoldBrush = Brush.linearGradient(listOf(Gold2, Gold, Color(0xFFC98E1F)))
val HeroBrush = Brush.linearGradient(listOf(Color(0xFF1B2660), Color(0xFF0E1430), Color(0xFF241A4A)))

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_bold, FontWeight.SemiBold)
)

private fun t(size: Int, w: FontWeight, lh: Int = (size * 1.35).toInt()) = TextStyle(fontFamily = Poppins, fontWeight = w, fontSize = size.sp, lineHeight = lh.sp)

private val Type = Typography(
    displaySmall = t(32, FontWeight.Bold), headlineMedium = t(26, FontWeight.Bold), headlineSmall = t(22, FontWeight.Bold),
    titleLarge = t(19, FontWeight.Bold), titleMedium = t(16, FontWeight.SemiBold), titleSmall = t(14, FontWeight.SemiBold),
    bodyLarge = t(15, FontWeight.Normal), bodyMedium = t(14, FontWeight.Normal), bodySmall = t(12, FontWeight.Normal),
    labelLarge = t(14, FontWeight.Medium), labelMedium = t(12, FontWeight.Medium), labelSmall = t(11, FontWeight.Medium)
)

@Composable
fun CeoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold, onPrimary = Color(0xFF1A1200), primaryContainer = Card2, onPrimaryContainer = Gold2,
            secondary = Blue, onSecondary = Navy, tertiary = Violet,
            background = Navy, onBackground = Ink, surface = Navy2, onSurface = Ink, surfaceVariant = Card, onSurfaceVariant = Muted,
            surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2, surfaceContainerLow = Navy2, surfaceContainerLowest = Navy,
            outline = Line, outlineVariant = Line, error = Red
        ),
        typography = Type,
        content = content
    )
}
