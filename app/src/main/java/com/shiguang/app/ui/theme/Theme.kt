package com.shiguang.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SG {
    val Primary = Color(0xFF1467FF)
    val PrimaryDark = Color(0xFF0A4ACB)
    val TextPrimary = Color(0xFF10213E)
    val TextSecondary = Color(0xFF4F6687)
    val TextTertiary = Color(0xFF7185A2)
    val Red = Color(0xFFE5484D)
    val Work = Color(0xFF3478FF)
    val Study = Color(0xFF1AA875)
    val Life = Color(0xFFF08B32)
    val Meeting = Color(0xFF805AD5)
    val Inbox = Color(0xFF7184A2)
    val Sheet = Color(0xFFF0F7FF)
    val GlassTop = Color.White.copy(alpha = 0.56f)
    val GlassBottom = Color.White.copy(alpha = 0.36f)
    val GlassStrong = Color.White.copy(alpha = 0.72f)
    val GlassBorder = Color.White.copy(alpha = 0.72f)
    val DangerBg = Color(0xFFFFE9EA)
    val SuccessBg = Color(0xFFE3F7EE)
}

private val ShiGuangColors = lightColorScheme(
    primary = SG.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FF),
    onPrimaryContainer = SG.TextPrimary,
    secondary = SG.Meeting,
    onSecondary = Color.White,
    background = Color(0xFFB9D9FC),
    onBackground = SG.TextPrimary,
    surface = Color(0xFFF3F9FF),
    onSurface = SG.TextPrimary,
    surfaceVariant = Color(0xFFE6F0FF),
    onSurfaceVariant = SG.TextSecondary,
    outline = Color(0xFF9AB2D4),
    error = SG.Red,
    onError = Color.White
)

private val ShiGuangTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 42.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp)
)

@Composable
fun ShiGuangTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ShiGuangColors,
        typography = ShiGuangTypography,
        content = content
    )
}
