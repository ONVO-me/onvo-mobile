package me.onvo.feature.extras.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import me.onvo.design.theme.OnvoTheme

/** The test bench has no web view. */
@Composable
internal actual fun WebPage(
    state: WebPageState,
    onOutside: (String) -> Unit,
    onRefused: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier, Alignment.Center) { Text(state.url, color = OnvoTheme.colors.textTertiary) }
}

@Composable
internal actual fun BackInPage(
    isEnabled: Boolean,
    onBack: () -> Unit,
) = Unit
