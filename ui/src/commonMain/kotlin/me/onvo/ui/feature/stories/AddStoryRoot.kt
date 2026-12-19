package me.onvo.ui.feature.stories

import androidx.compose.runtime.Composable
import me.onvo.domain.feature.stories.Story

/**
 * Compatibility wrapper for legacy `OnvoNavHost` and screenshot harness callers.
 * Delegates directly to [AddStorySheet].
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
    AddStorySheet(
        onDismiss = onClose,
        onCreated = { created ->
            onStoryCreated(created)
            onClose()
        },
    )
}
