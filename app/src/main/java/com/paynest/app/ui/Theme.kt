package com.paynest.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.util.Locale

val Green = Color(0xFF0FB57C)
val DeepGreen = Color(0xFF064E3B)
val Bg = Color(0xFFF2F7F5)
val Ink = Color(0xFF0B1F1A)
val Muted = Color(0xFF6B7F78)
val Red = Color(0xFFD64545)
val HeaderBrush = Brush.verticalGradient(listOf(DeepGreen, Color(0xFF0B8F63)))

@Composable
fun PayNestTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Green,
            onPrimary = Color.White,
            background = Bg,
            surface = Color.White,
            onSurface = Ink
        ),
        content = content
    )
}

fun rs(v: Double): String = "₹" + String.format(Locale("en", "IN"), "%,.2f", v)
