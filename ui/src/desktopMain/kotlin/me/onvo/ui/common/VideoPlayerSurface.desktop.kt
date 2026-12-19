package me.onvo.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

@Composable
actual fun VideoPlayerSurface(
    url: String,
    modifier: Modifier,
) {
    Box(
        modifier = modifier.background(OnvoColor.secondarySystemFill),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayCircleOutline,
                contentDescription = null,
                tint = OnvoColor.secondaryLabel,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = url.substringAfterLast('/').ifBlank { url },
                style = OnvoFont.caption1,
                color = OnvoColor.secondaryLabel,
                maxLines = 1,
            )
        }
    }
}
