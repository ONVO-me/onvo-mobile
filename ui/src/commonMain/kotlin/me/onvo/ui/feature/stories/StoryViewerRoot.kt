package me.onvo.ui.feature.stories

import androidx.compose.runtime.Composable
import me.onvo.domain.feature.stories.StoryGroup

/**
 * Compatibility wrapper for legacy callers (`NotificationTargetRoots`). Delegates directly to
 * [StoryViewerScreen] with the group's stories as seed.
 */
@Deprecated(
    message = "Use StoryViewerScreen or StoryDeepLinkRoot",
    replaceWith = ReplaceWith("StoryViewerScreen(seed = group.stories, startGroupIndex = 0, onDismiss = onClose)"),
)
@Composable
fun StoryViewerRoot(
    group: StoryGroup,
    startIndex: Int = 0,
    isSelf: Boolean,
    onClose: () -> Unit,
    onFinished: () -> Unit = onClose,
    isActive: Boolean = true,
    onLikeToggle: (String, Boolean) -> Unit,
    onViewed: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReport: (String) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
) {
    if (group.stories.isEmpty()) return
    StoryViewerScreen(
        seed = group.stories,
        startGroupIndex = 0,
        onDismiss = onClose,
        onOpenProfile = onOpenProfile,
        onReport = onReport,
    )
}
