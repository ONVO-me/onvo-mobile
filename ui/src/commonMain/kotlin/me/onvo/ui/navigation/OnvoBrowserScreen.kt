package me.onvo.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.web.WebView
import io.github.nativra.ui.web.rememberWebViewState
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

/**
 * In-app web browser screen built on Nativra `nativra-webview`, replacing the legacy
 * `compose-webview-multiplatform` `BrowserRoot`.
 */
@Composable
fun OnvoBrowserScreen(
    url: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberWebViewState(url = url)
    LaunchedEffect(state) {
        state.settings.javaScriptEnabled = true
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(OnvoColor.systemBackground)
                .statusBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = OnvoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("stories.close"),
                    tint = OnvoColor.label,
                )
            }
            Text(
                text = state.pageTitle?.takeIf { it.isNotBlank() } ?: url,
                style = OnvoFont.subheadline,
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = OnvoSpacing.md),
            )
        }
        HorizontalDivider(color = OnvoColor.separator)
        WebView(
            state = state,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
