@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)

package me.onvo.ui.feature.social

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import me.onvo.presentation.feature.social.PeopleListContract
import me.onvo.presentation.feature.social.PeopleListViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.asString
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

typealias PeopleListTab = me.onvo.presentation.feature.social.PeopleListTab

@Composable
fun PeopleListSheet(
    messageId: String,
    initialTab: PeopleListTab = PeopleListTab.Likes,
    onDismiss: () -> Unit,
    onOpenProfile: (String) -> Unit,
    likeCount: Int? = null,
    repostCount: Int? = null,
    viewModel: PeopleListViewModel = koinViewModel(key = "people:$messageId"),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = false)

    LaunchedEffect(messageId, initialTab) {
        viewModel.onIntent(PeopleListContract.Intent.Bind(messageId, initialTab))
    }

    val showsTabs =
        if (likeCount != null && repostCount != null) {
            likeCount > 0 && repostCount > 0
        } else {
            true
        }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
        contentColor = OnvoColor.label,
    ) {
        PeopleListSheetContent(
            state = state,
            showsTabs = showsTabs,
            onDismiss = onDismiss,
            onSelectTab = { viewModel.onIntent(PeopleListContract.Intent.TabSelected(it)) },
            onLoadMore = { viewModel.onIntent(PeopleListContract.Intent.LoadMore) },
            onRetry = { viewModel.onIntent(PeopleListContract.Intent.Retry) },
            onRetryLoadMore = { viewModel.onIntent(PeopleListContract.Intent.RetryLoadMore) },
            onOpenProfile = { usernameOrId ->
                onDismiss()
                onOpenProfile(usernameOrId)
            },
        )
    }
}

@Composable
private fun PeopleListSheetContent(
    state: PeopleListContract.State,
    showsTabs: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (PeopleListTab) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val activePage = state.activePage
    val likesLabel = tr("post.likes")
    val repostsLabel = tr("post.reposts")
    val activeTitle = if (state.selectedTab == PeopleListTab.Likes) likesLabel else repostsLabel
    val listState = rememberLazyListState()

    val nearTail by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && last >= total - 3
        }
    }

    LaunchedEffect(nearTail, state.selectedTab, activePage.hasMore, activePage.isLoading, activePage.isLoadingMore) {
        if (nearTail && activePage.hasMore && !activePage.isLoading && !activePage.isLoadingMore) {
            onLoadMore()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f))
            Text(
                text = if (showsTabs) "" else activeTitle,
                style = OnvoFont.headline,
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(2f),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = tr("common.done"),
                        style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                    )
                }
            }
        }

        if (showsTabs) {
            AdaptiveTabRow(
                selectedTabIndex = if (state.selectedTab == PeopleListTab.Likes) 0 else 1,
                tabs =
                    listOf(
                        AdaptiveTabItem(label = likesLabel),
                        AdaptiveTabItem(label = repostsLabel),
                    ),
                onTabSelected = { index ->
                    onSelectTab(if (index == 0) PeopleListTab.Likes else PeopleListTab.Reposts)
                },
                equalWidth = true,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
            )
        }

        when {
            activePage.isLoading && activePage.users.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AdaptiveCircularProgressIndicator()
                }
            }
            activePage.error != null && activePage.users.isEmpty() -> {
                ErrorStateView(
                    retry = onRetry,
                    message = activePage.error?.asString(),
                )
            }
            activePage.hasLoaded && activePage.users.isEmpty() -> {
                EmptyStateView(
                    art = EmptyArt.People,
                    title = activeTitle,
                )
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
                ) {
                    itemsIndexed(activePage.users, key = { _, user -> user.id }) { index, user ->
                        val isFirst = index == 0
                        val isLast = index == activePage.users.lastIndex
                        val shape =
                            RoundedCornerShape(
                                topStart = if (isFirst) OnvoRadius.lg else 0.dp,
                                topEnd = if (isFirst) OnvoRadius.lg else 0.dp,
                                bottomStart = if (isLast) OnvoRadius.lg else 0.dp,
                                bottomEnd = if (isLast) OnvoRadius.lg else 0.dp,
                            )
                        Surface(
                            shape = shape,
                            color = OnvoColor.secondarySystemGroupedBackground,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                UserRow(
                                    avatarUrl = user.avatarUrl,
                                    displayName = user.fullName.ifBlank { user.username },
                                    username = user.username,
                                    verified = user.isVerified,
                                    plusActive = user.hasPlus,
                                    bio = user.bio.takeIf { it.isNotBlank() },
                                    onClick = { onOpenProfile(user.username.ifBlank { user.id }) },
                                )
                                if (!isLast) {
                                    HorizontalDivider(
                                        color = OnvoColor.separator,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 72.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (activePage.isLoadingMore) {
                        item(key = "loading_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                AdaptiveCircularProgressIndicator()
                            }
                        }
                    } else if (activePage.loadMoreError != null) {
                        item(key = "retry_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = onRetryLoadMore) {
                                    Text(
                                        text = tr("common.retry"),
                                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = OnvoColor.brand,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
