@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    io.github.nativra.ui.ExperimentalNativraUiApi::class,
)

package me.onvo.ui.feature.dms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.time.Clock
import me.onvo.core.time.RelativeTime
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.repository.DirectConversation
import me.onvo.presentation.feature.dms.DirectMessagesViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.VerifiedBadge
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Private 1:1 conversations list, mirroring iOS `DMConversationsView.swift`.
 * Plain list ordered by recency with unread capsules, pull-to-refresh, cursor pagination,
 * and distinct empty vs. retryable error states.
 */
@Composable
fun DirectMessagesRoot(
    onBack: () -> Unit,
    onOpenThread: (userId: String, username: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DirectMessagesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val title = tr("dm.title")
    val backLabel = tr("common.back")

    LaunchedEffect(viewModel) {
        viewModel.loadInitial()
    }

    val nearTail by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(nearTail, state.hasMore, state.isLoading, state.isRefreshing, state.isLoadingMore, state.failed) {
        if (nearTail && state.hasMore && !state.isLoading && !state.isRefreshing && !state.isLoadingMore && !state.failed) {
            viewModel.loadMore()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemBackground)
            .navigationBarsPadding(),
    ) {
        AdaptiveTopBar(
            title = {
                Text(
                    text = title,
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = backLabel,
                        tint = OnvoColor.label,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = OnvoColor.systemBackground,
                titleContentColor = OnvoColor.label,
            ),
            iosTitle = title,
            iosLeadingItems = listOf(
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName("chevron.backward"),
                    onClick = onBack,
                    accessibilityLabel = backLabel,
                ),
            ),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Refreshable(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                state = pullState,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = OnvoSpacing.lg),
                ) {
                    items(state.conversations, key = { it.userId }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            onClick = { onOpenThread(conversation.userId, conversation.username) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 76.dp),
                            thickness = 0.5.dp,
                            color = OnvoColor.separator,
                        )
                    }

                    if (state.isLoadingMore) {
                        item(key = "__dm_loading_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                AdaptiveCircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = OnvoColor.brand,
                                )
                            }
                        }
                    } else if (state.failed && state.conversations.isNotEmpty()) {
                        item(key = "__dm_retry") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = viewModel::retry) {
                                    Text(
                                        text = tr("timeline.retry"),
                                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = OnvoColor.brand,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when {
                state.isLoading && state.conversations.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AdaptiveCircularProgressIndicator(color = OnvoColor.brand)
                    }
                }
                state.conversations.isEmpty() && state.loadedOnce && !state.isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (state.failed) {
                            ErrorStateView(retry = viewModel::retry)
                        } else {
                            EmptyStateView(
                                art = EmptyArt.People,
                                title = tr("dm.empty"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: DirectConversation,
    onClick: () -> Unit,
) {
    val locale = LocalAppLocale.current
    val relative = remember(conversation.lastMessage.createdAt, locale) {
        RelativeTime.short(
            instant = conversation.lastMessage.createdAt,
            now = Clock.System.now(),
            locale = locale.code,
        )
    }
    val previewText = conversation.lastMessage.content.previewSnippet() ?: tr("dm.attachment")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            url = conversation.avatarUrl,
            name = conversation.displayName.ifBlank { conversation.username },
            size = 48.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = conversation.displayName.ifBlank { conversation.username },
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold).autoDirection(),
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (conversation.peerIsVerified) {
                        VerifiedBadge(size = 14.dp, decorative = true)
                    }
                }
                Spacer(Modifier.width(OnvoSpacing.sm))
                Text(
                    text = relative,
                    style = OnvoFont.caption2,
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = previewText,
                    style = OnvoFont.subheadline.autoDirection(),
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (conversation.unreadCount > 0) {
                    Spacer(Modifier.width(OnvoSpacing.sm))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(OnvoColor.brand)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = conversation.unreadCount.toString(),
                            style = OnvoFont.caption2.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun PostContent.previewSnippet(): String? = when (this) {
    is PostContent.Text -> text.takeIf { it.isNotBlank() }
    is PostContent.Media -> text?.takeIf { it.isNotBlank() }
    is PostContent.Music -> text?.takeIf { it.isNotBlank() } ?: track.title.takeIf { it.isNotBlank() }
    is PostContent.Movie -> text?.takeIf { it.isNotBlank() } ?: movie.title.takeIf { it.isNotBlank() }
    is PostContent.Drawing -> text?.takeIf { it.isNotBlank() }
    is PostContent.Code -> text?.takeIf { it.isNotBlank() }
    is PostContent.Repost -> text?.takeIf { it.isNotBlank() } ?: originalPost.excerpt.takeIf { it.isNotBlank() }
}
