package com.sanjeevmaharjan.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Custom design tokens. This app deliberately does NOT use Material UI:
 * no material3 dependency, no Material components, no dynamic color.
 * Everything is built from Compose foundation primitives (Box, Row, Column,
 * Lazy grids, Image, BasicText) with these colors and type styles.
 */
object GalleryColors {
    val Background = Color(0xFF101014)      // near-black, photos pop against it
    val Surface = Color(0xFF1B1B21)         // cards / bars
    val SurfacePressed = Color(0xFF26262F)
    val TextPrimary = Color(0xFFF2F2F5)
    val TextSecondary = Color(0xFF9A9AA5)
    val Accent = Color(0xFFFFB340)          // warm amber, used sparingly
    val Danger = Color(0xFFFF5A5A)
    val Divider = Color(0xFF2C2C35)
}

object GalleryType {
    val Title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        color = GalleryColors.TextPrimary
    )
    val Body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        color = GalleryColors.TextPrimary
    )
    val Caption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        color = GalleryColors.TextSecondary
    )
    val Button = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        color = GalleryColors.TextPrimary
    )
}

/** Root container: paints the background. No MaterialTheme involved. */
@Composable
fun GalleryTheme(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryColors.Background)
    ) {
        content()
    }
}
