package me.onvo.feature.player.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Games run in the web view of a phone. Here a calm evening sky stands for them. */
@Composable
actual fun GameHostView(
    host: GameHost,
    modifier: Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF10131F), Color(0xFF27304A), Color(0xFF4A4660)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(96.dp).background(Color(0xFFE9D8C3).copy(alpha = 0.85f), CircleShape))
    }
}
