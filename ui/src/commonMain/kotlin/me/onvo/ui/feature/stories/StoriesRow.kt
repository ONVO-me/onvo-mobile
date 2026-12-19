package me.onvo.ui.feature.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.stories.StoriesViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.StoriesSkeleton
import me.onvo.ui.common.tr
import me.onvo.ui.feature.media.imageViewerDialogProperties
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.pressScale
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Horizontal stories rail shown atop the Timeline (`StoriesRow.swift` parity).
 *
 * Fixes iOS bug #17: keeps the `+` add-story button visible and tappable even when the user
 * already has an active story ring.
 *
 * Ring states match iOS exactly:
 * - Unseen (`group.hasUnviewed`): [OnvoColor.brandGradient], 2.5dp stroke.
 * - All seen (`!group.hasUnviewed`): [OnvoColor.tertiaryLabel], 2.5dp stroke.
 */
@Composable
fun StoriesRow(
    modifier: Modifier = Modifier,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onReportStory: (storyId: String) -> Unit = {},
    onShareStory: ((Story) -> Unit)? = null,
    refreshTrigger: Int = 0,
    viewModel: StoriesViewModel = koinViewModel(),
    statusRepository: StatusRepository = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val appStatus by statusRepository.status.collectAsStateWithLifecycle()
    var viewerGroupIndex by remember { mutableStateOf<Int?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    LaunchedEffect(appStatus?.user?.id, appStatus?.user?.displayName, appStatus?.user?.username, appStatus?.user?.avatarUrl) {
        val statusUser = appStatus?.user
        if (statusUser != null) {
            viewModel.bindCurrentUser(
                userId = statusUser.id,
                displayName = statusUser.displayName?.takeIf(String::isNotBlank) ?: statusUser.username,
                avatarUrl = statusUser.avatarUrl,
            )
        }
    }
    LaunchedEffect(Unit) {
        viewModel.loadIfNeeded()
    }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) viewModel.refresh()
    }

    if (!state.loaded) {
        StoriesSkeleton()
    } else {
        val ownIndex = state.ownGroupIndex
        val otherEntries = remember(state.groups, state.currentUserId) {
            state.groups.mapIndexedNotNull { index, group ->
                if (state.currentUserId != null && group.authorId == state.currentUserId) {
                    null
                } else {
                    index to group
                }
            }
        }
        val lastOtherId = otherEntries.lastOrNull()?.second?.authorId

        LazyRow(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            item(key = "your-story") {
                val ownGroup = ownIndex?.let { state.groups.getOrNull(it) }
                if (ownGroup != null) {
                    YourStoryRingCell(
                        avatarUrl = state.currentUserAvatarUrl ?: ownGroup.authorAvatarUrl,
                        displayName = state.currentUserName.ifBlank { ownGroup.authorFullname.ifBlank { ownGroup.authorUsername } },
                        hasUnviewed = ownGroup.hasUnviewed,
                        onOpenOwnStory = { viewerGroupIndex = ownIndex },
                        onAddStory = { showAdd = true },
                    )
                } else {
                    AddStoryCell(
                        avatarUrl = state.currentUserAvatarUrl,
                        displayName = state.currentUserName.ifBlank { tr("stories.your") },
                        onClick = { showAdd = true },
                    )
                }
            }

            itemsIndexed(
                items = otherEntries,
                key = { _, (_, group) -> group.authorId.ifBlank { group.authorUsername } },
            ) { _, (groupIndex, group) ->
                StoryRingCell(
                    group = group,
                    onClick = { viewerGroupIndex = groupIndex },
                )
                if (group.authorId == lastOtherId && state.hasMore && !state.isLoadingMore) {
                    LaunchedEffect(group.authorId, state.groups.size) {
                        viewModel.loadMore()
                    }
                }
            }

            if (state.isLoadingMore) {
                item(key = "stories-loading-more") {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .padding(top = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AdaptiveCircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = OnvoColor.brand,
                        )
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddStorySheet(
            onDismiss = { showAdd = false },
            onCreated = { created ->
                viewModel.onStoryCreated(created)
                viewModel.refresh()
                showAdd = false
            },
        )
    }

    val activeStart = viewerGroupIndex
    if (activeStart != null && state.groups.isNotEmpty()) {
        Dialog(
            onDismissRequest = { viewerGroupIndex = null },
            properties = imageViewerDialogProperties(),
        ) {
            StoryViewerScreen(
                viewModel = viewModel,
                startGroupIndex = activeStart.coerceIn(0, state.groups.lastIndex),
                onDismiss = { viewerGroupIndex = null },
                onOpenProfile = { target ->
                    viewerGroupIndex = null
                    onOpenProfile(target)
                },
                onReport = onReportStory,
                onShareStory = onShareStory,
            )
        }
    }
}

/**
 * Leading "Your story" ring when the signed-in user already has an active story.
 *
 * Keeps the `+` add badge visible and independently tappable at bottom-end (fixes iOS bug #17)
 * while tapping the ring itself opens the user's active story.
 */
@Composable
private fun YourStoryRingCell(
    avatarUrl: String?,
    displayName: String,
    hasUnviewed: Boolean,
    onOpenOwnStory: () -> Unit,
    onAddStory: () -> Unit,
) {
    val ringInteraction = remember { MutableInteractionSource() }
    val addInteraction = remember { MutableInteractionSource() }
    val addLabel = tr("stories.add")
    val ringModifier = if (hasUnviewed) {
        Modifier.border(width = 2.5.dp, brush = OnvoColor.brandGradient, shape = CircleShape)
    } else {
        Modifier.border(width = 2.5.dp, color = OnvoColor.tertiaryLabel, shape = CircleShape)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(modifier = Modifier.size(68.dp)) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .pressScale(ringInteraction)
                    .clip(CircleShape)
                    .then(ringModifier)
                    .clickable(
                        interactionSource = ringInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenOwnStory,
                    )
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Avatar(
                    url = avatarUrl,
                    name = displayName,
                    size = 62.dp,
                )
            }

            // Always-visible "+" add-story button (fixes iOS bug #17).
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .pressScale(addInteraction)
                    .semantics { contentDescription = addLabel }
                    .clickable(
                        interactionSource = addInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onAddStory,
                    ),
                contentAlignment = Alignment.BottomEnd,
            ) {
                AddStoryPlusBadge()
            }
        }
        Text(
            text = tr("stories.your"),
            style = OnvoFont.caption2,
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
    }
}

/**
 * Leading "Your story" cell when the user has no active story — 62dp avatar + 21dp brand `+` badge.
 */
@Composable
private fun AddStoryCell(
    avatarUrl: String?,
    displayName: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val addLabel = tr("stories.add")

    Column(
        modifier = Modifier
            .pressScale(interaction)
            .semantics { contentDescription = addLabel }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(68.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.size(62.dp)) {
                Avatar(
                    url = avatarUrl,
                    name = displayName,
                    size = 62.dp,
                )
                Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                    AddStoryPlusBadge()
                }
            }
        }
        Text(
            text = tr("stories.your"),
            style = OnvoFont.caption2,
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
    }
}

@Composable
private fun AddStoryPlusBadge() {
    Box(
        modifier = Modifier
            .size(21.dp)
            .clip(CircleShape)
            .background(OnvoColor.brand, CircleShape)
            .border(width = 2.dp, color = OnvoColor.systemBackground, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        CupertinoIcon(
            iconCode = CupertinoIcons.plus,
            size = 11.dp,
            tint = Color.White,
            contentDescription = null,
        )
    }
}

@Composable
private fun StoryRingCell(
    group: StoryGroup,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val displayName = group.authorFullname.ifBlank { group.authorUsername }
    val ringModifier = if (group.hasUnviewed) {
        Modifier.border(width = 2.5.dp, brush = OnvoColor.brandGradient, shape = CircleShape)
    } else {
        Modifier.border(width = 2.5.dp, color = OnvoColor.tertiaryLabel, shape = CircleShape)
    }

    Column(
        modifier = Modifier
            .pressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .then(ringModifier)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(
                url = group.authorAvatarUrl,
                name = displayName,
                size = 62.dp,
            )
        }
        Text(
            text = group.authorUsername.ifBlank { displayName },
            style = OnvoFont.caption2,
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
    }
}
