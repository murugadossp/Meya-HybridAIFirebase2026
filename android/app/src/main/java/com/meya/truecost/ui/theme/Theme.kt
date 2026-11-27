package com.meya.truecost.ui.theme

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
import com.meya.truecost.R

object MeyaColors {
    val Bg = Color(0xFF080C09)
    val Black = Color(0xFF101112)
    val Panel = Color(0xFF161D18)
    val Panel2 = Color(0xFF202922)
    val Char = Color(0xFF202122)
    val Char2 = Color(0xFF2A2B2C)
    val Line = Color(0xFF344238)
    val Lime = Color(0xFF6BE65B)
    val Glow = Color(0xFF43B768)
    val White = Color(0xFFF7F8F7)
    val Ink = Color(0xFFF5FBF4)
    val Grey = Color(0xFF999D9A)
    val Muted = Color(0xFFA7B6AA)
    val Amber = Color(0xFFF2B84B)
    val AmberBright = Color(0xFFFFBD67)
    val Paper = Color(0xFFF4F1EA)
    val PaperInk = Color(0xFF1A1A1A)
    val Inactive = Color(0xFF5C5F5D)
    val QuoteText = Color(0xFFD9DCDA)
    val StatBorder = Color(0xFF395C3D)

    val HeroGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF2A2B2C), Color(0xFF1C1D1E), Color(0xFF161718))
    )

    val StatCardGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF243C27), Color(0xFF18241B))
    )

    val TrendCardGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF1A2C1E), Color(0xFF121B15))
    )
}

val InterFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val SpaceGroteskFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

private val MeyaDarkScheme = darkColorScheme(
    primary = MeyaColors.Lime,
    onPrimary = MeyaColors.Black,
    secondary = MeyaColors.Amber,
    onSecondary = MeyaColors.Black,
    background = MeyaColors.Black,
    onBackground = MeyaColors.White,
    surface = MeyaColors.Char,
    onSurface = MeyaColors.White,
    surfaceVariant = MeyaColors.Char2,
    onSurfaceVariant = MeyaColors.Grey,
    outline = MeyaColors.Line
)

private val MeyaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (-1.2).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp
    )
)

@Composable
fun MeyaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MeyaDarkScheme,
        typography = MeyaTypography,
        content = content
    )
}
