package me.onvo.ui.feature.home

import androidx.compose.runtime.Composable
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.presentation.feature.generic.StoriesViewModel
import me.onvo.presentation.feature.home.HomeViewModel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Compatibility shim preserving the legacy `HomeRoot` signature for `OnvoNavHost` and
 * `ScreenScreenshotHarnessTest` until shell swaps to [TimelineRoot].
 */
@Deprecated(
    message = "Use TimelineRoot directly once the iOS 5-tab shell is wired.",
    replaceWith = ReplaceWith("TimelineRoot(onOpenThread, onOpenProfile, onOpenBookmarks, onOpenAppearance)"),
)
@Composable
fun HomeRoot(
    onPostClicked: (String) -> Unit,
    onAuthorClicked: (String) -> Unit,
    onComposeClicked: () -> Unit,
    onAddStoryClicked: () -> Unit,
    onStoryClicked: (String) -> Unit,
    onReportClicked: (String) -> Unit = {},
    onQuotePost: (String) -> Unit = {},
    onPhotoClicked: () -> Unit = onComposeClicked,
    onDrawingClicked: () -> Unit = onComposeClicked,
    onOpenDrawer: () -> Unit,
    onOpenPremium: () -> Unit,
    avatarUrl: String?,
    onOpenBookmarks: () -> Unit = {},
    onOpenAppearance: () -> Unit = onOpenDrawer,
    viewModel: HomeViewModel = koinViewModel(),
    @Suppress("UNUSED_PARAMETER") storiesViewModel: StoriesViewModel = koinViewModel(),
    @Suppress("UNUSED_PARAMETER") shareSheet: ShareSheet = koinInject(),
    @Suppress("UNUSED_PARAMETER") clipboard: Clipboard = koinInject(),
    @Suppress("UNUSED_PARAMETER") userRepository: UserRepository = koinInject(),
) {
    TimelineRoot(
        onOpenThread = { postId, _ -> onPostClicked(postId) },
        onOpenProfile = onAuthorClicked,
        onOpenBookmarks = onOpenBookmarks,
        onOpenAppearance = onOpenAppearance,
        onOpenPremium = onOpenPremium,
        onOpenCompose = onComposeClicked,
        viewModel = viewModel,
    )
}
