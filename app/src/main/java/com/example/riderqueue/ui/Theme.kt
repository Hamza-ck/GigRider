package com.example.riderqueue.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object RiderColors {
    val Background = Color(0xFFF4F6F8)
    val Surface = Color(0xFFFFFFFF)
    val Charcoal = Color(0xFF111827)
    val Slate = Color(0xFF475569)
    val Muted = Color(0xFF64748B)
    val Border = Color(0xFFE2E8F0)

    val BlinkitYellow = Color(0xFFFACC15)
    val BlinkitYellowSoft = Color(0xFFFEF9C3)

    val WaitingGreen = Color(0xFF15803D)
    val WaitingGreenBg = Color(0xFFDCFCE7)

    val ReturningAmber = Color(0xFFD97706)
    val ReturningAmberBg = Color(0xFFFEF3C7)

    val DeliveryBlue = Color(0xFF1D4ED8)
    val DeliveryBlueBg = Color(0xFFDBEAFE)

    val SelfHighlightBorder = Color(0xFF0F172A)
    val SelfHighlightBg = Color(0xFFF8FAFC)
    val DangerRed = Color(0xFFDC2626)
}

private val RiderLightScheme = lightColorScheme(
    primary = RiderColors.Charcoal,
    onPrimary = Color.White,
    primaryContainer = RiderColors.BlinkitYellowSoft,
    onPrimaryContainer = RiderColors.Charcoal,
    secondary = RiderColors.WaitingGreen,
    onSecondary = Color.White,
    background = RiderColors.Background,
    onBackground = RiderColors.Charcoal,
    surface = RiderColors.Surface,
    onSurface = RiderColors.Charcoal,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = RiderColors.Slate,
    outline = RiderColors.Border
)

@Composable
fun RiderQueueTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RiderLightScheme,
        content = content
    )
}
