package me.onvo.ui.feature.stories

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.domain.feature.stories.Story

/**
 * Compatibility wrapper for legacy `OnvoNavHost` and screenshot harness callers.
 * Renders [AddStoryContent] directly (non-popup) so route transitions and root screenshot
 * captures render the full story composer surface.
 */
@Deprecated(
    message = "Use AddStorySheet",
    replaceWith = ReplaceWith("AddStorySheet(onDismiss = onClose, onCreated = onStoryCreated)"),
)
@Composable
fun AddStoryRoot(
    onClose: () -> Unit,
    onStoryCreated: (Story) -> Unit = {},
) {
    AddStoryContent(
        onDismiss = onClose,
        onCreated = { created ->
            onStoryCreated(created)
            onClose()
        },
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    )
}
