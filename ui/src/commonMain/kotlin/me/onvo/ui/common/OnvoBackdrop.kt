package me.onvo.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import me.onvo.ui.theme.LocalOnvoIsDark

/**
 * Shared ambient background for launch and auth surfaces (mirroring iOS `OnvoBackdrop.swift`).
 * Approximates iOS 18's 3x3 neutral-violet-warm `MeshGradient` with layered radial washes
 * so Liquid Glass controls have soft depth to sit over on every platform.
 */
@Composable
fun OnvoBackdrop(modifier: Modifier = Modifier) {
    val isDark = LocalOnvoIsDark.current

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val radius = maxOf(w, h) * 0.78f

        // Base vertical wash
        val baseTop = if (isDark) Color(0xFF0A0D14) else Color(0xFFF7F7FC)
        val baseMid = if (isDark) Color(0xFF05050A) else Color(0xFFFFFFFF)
        val baseBot = if (isDark) Color(0xFF0A0A0F) else Color(0xFFFCF9F7)
        drawRect(
            brush =
                Brush.verticalGradient(
                    colors = listOf(baseTop, baseMid, baseBot),
                ),
        )

        // Top-leading cool blue-violet wash (point [0, 0])
        val tlColor = if (isDark) Color(0xFF0F121C) else Color(0xFFEDF2FF)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(tlColor, Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = radius,
                ),
        )

        // Top-trailing soft violet wash (point [1, 0])
        val trColor = if (isDark) Color(0xFF17121F) else Color(0xFFE8F0FF)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(trColor, Color.Transparent),
                    center = Offset(w, 0f),
                    radius = radius,
                ),
        )

        // Mid-trailing warm peach wash (point [1, 0.5])
        val mrColor = if (isDark) Color(0xFF1A1412) else Color(0xFFFFF7F2)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(mrColor, Color.Transparent),
                    center = Offset(w, h * 0.5f),
                    radius = radius * 0.85f,
                ),
        )

        // Bottom-leading cool violet wash (point [0, 1])
        val blColor = if (isDark) Color(0xFF120F1C) else Color(0xFFF2F5FF)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(blColor, Color.Transparent),
                    center = Offset(0f, h),
                    radius = radius,
                ),
        )

        // Bottom-trailing warm amber wash (point [1, 1])
        val brColor = if (isDark) Color(0xFF1C140F) else Color(0xFFFFF5ED)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(brColor, Color.Transparent),
                    center = Offset(w, h),
                    radius = radius,
                ),
        )
    }
}
