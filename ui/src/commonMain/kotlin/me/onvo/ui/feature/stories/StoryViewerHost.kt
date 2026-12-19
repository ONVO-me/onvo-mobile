package me.onvo.ui.feature.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import kotlinx.collections.immutable.toPersistentList
import me.onvo.presentation.feature.generic.StoriesContract
import me.onvo.presentation.feature.generic.StoriesViewModel as LegacyStoriesViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * Compatibility wrapper for legacy `OnvoNavHost` callers. Delegates directly to [StoryViewerScreen].
 */
@Deprecated(
    message = "Use StoriesRow / StoryViewerScreen with me.onvo.presentation.feature.stories.StoriesViewModel",
    replaceWith = ReplaceWith("StoryViewerScreen(seed = stories, startGroupIndex = 0, onDismiss = onClose)"),
)
@Composable
fun StoryViewerHost(
    authorId: String,
    startIndex: Int,
    onClose: () -> Unit,
    onReport: (String) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    viewModel: LegacyStoriesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (state.feed.followedStories.isEmpty() && state.feed.ownStories.isEmpty()) {
            viewModel.onIntent(StoriesContract.Intent.Refresh)
        }
    }

    val allStories = remember(state.feed.ownStories, state.feed.followedStories) {
        (state.feed.ownStories + state.feed.followedStories.flatMap { it.stories }).toPersistentList()
    }
    val groups = remember(allStories) {
        me.onvo.presentation.feature.stories.groupStoriesByAuthor(allStories)
    }
    val startGroup = remember(authorId, groups) {
        groups.indexOfFirst { it.authorId == authorId }.coerceAtLeast(0)
    }

    when {
        state.isLoading && allStories.isEmpty() -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                AdaptiveCircularProgressIndicator(color = Color.White)
            }
        }

        allStories.isEmpty() -> {
            LaunchedEffect(Unit) { onClose() }
        }

        else -> {
            StoryViewerScreen(
                seed = allStories,
                startGroupIndex = startGroup,
                onDismiss = onClose,
                onOpenProfile = onOpenProfile,
                onReport = onReport,
            )
        }
    }
}
