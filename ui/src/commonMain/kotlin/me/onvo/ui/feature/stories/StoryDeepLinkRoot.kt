package me.onvo.ui.feature.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.feature.stories.Story
import me.onvo.presentation.feature.stories.StoryDeepLinkState
import me.onvo.presentation.feature.stories.StoryDeepLinkViewModel
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.tr
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.PlatformThemeAppearance
import me.onvo.ui.theme.onvoGlass
import org.koin.compose.viewmodel.koinViewModel

/**
 * Full-screen deep-linked story screen (opened from push notifications or `onvo.me/story/{id}`).
 *
 * Fixes iOS bug #18: when the story is 404 / expired / deleted, shows a clear localized error
 * screen with a close button instead of dismissing silently.
 */
@Composable
fun StoryDeepLinkRoot(
    storyId: String,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onReport: (storyId: String) -> Unit = {},
    onShareStory: ((Story) -> Unit)? = null,
    viewModel: StoryDeepLinkViewModel = koinViewModel(),
) {
    PlatformThemeAppearance(dark = true)
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(storyId) {
        viewModel.load(storyId)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (val current = state) {
            StoryDeepLinkState.Loading -> {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                )
                DeepLinkCloseButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(OnvoSpacing.md),
                )
            }

            is StoryDeepLinkState.Ready -> {
                StoryViewerScreen(
                    seed = persistentListOf(current.story),
                    startGroupIndex = 0,
                    onDismiss = onDismiss,
                    onOpenProfile = onOpenProfile,
                    onReport = onReport,
                    onShareStory = onShareStory,
                )
            }

            StoryDeepLinkState.NotFound -> {
                DeepLinkCloseButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(OnvoSpacing.md),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.exclamationmarkCircle,
                        size = 44.dp,
                        tint = Color.White.copy(alpha = 0.72f),
                        contentDescription = null,
                    )
                    Spacer(Modifier.height(OnvoSpacing.md))
                    Text(
                        text = tr("stories.notFound.title"),
                        style = OnvoFont.headline,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(OnvoSpacing.xs))
                    Text(
                        text = tr("stories.notFound.message"),
                        style = OnvoFont.subheadline,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(OnvoSpacing.lg))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.sm),
                    ) {
                        Text(
                            text = tr("common.done"),
                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                    }
                }
            }

            is StoryDeepLinkState.Failed -> {
                DeepLinkCloseButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(OnvoSpacing.md),
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    ErrorStateView(
                        retry = { viewModel.load(storyId) },
                        message = tr("error.hint"),
                    )
                }
            }
        }
    }
}

@Composable
private fun DeepLinkCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CupertinoIcon(
            iconCode = CupertinoIcons.xmark,
            size = 16.dp,
            tint = Color.White,
            contentDescription = tr("stories.close"),
        )
    }
}
