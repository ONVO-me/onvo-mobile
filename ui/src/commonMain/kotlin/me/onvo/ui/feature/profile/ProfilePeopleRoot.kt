package me.onvo.ui.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.dialog.uikit.AlertDialogIosStyle
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import me.onvo.domain.feature.profile.User
import me.onvo.presentation.feature.profile.ProfilePeopleEffect
import me.onvo.presentation.feature.profile.ProfilePeopleViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.social.FollowableUserRow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Followers / following list (iOS `FollowList.swift` parity).
 *
 * - Segmented followers/following switcher with independent cursors and retryable errors.
 * - Own followers show a borderless "Remove" action with a destructive confirmation dialog
 *   (`UserRepository.manageFollower(id, FollowerAction.Remove)`).
 * - Other rows reuse `FollowableUserRow` (inline non-optimistic follow).
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun FollowList(
    userId: String,
    username: String = "",
    initialFollowing: Boolean = false,
    onOpenProfile: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfilePeopleViewModel = koinViewModel(),
) {
    LaunchedEffect(userId, initialFollowing) {
        viewModel.open(userId, initialFollowing)
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val page = state.page
    val listState = rememberLazyListState()
    var confirmRemoval by remember { mutableStateOf<User?>(null) }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is ProfilePeopleEffect.ShowError -> {
                ToastCenter.error(effect.message ?: trNow("toast.networkError"))
            }
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(nearEnd, page.cursor, state.following) {
        if (nearEnd && page.hasMore && !page.error) {
            viewModel.more()
        }
    }

    val followersLabel = tr("profile.followersLabel")
    val followingLabel = tr("profile.followingLabel")

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(OnvoColor.systemGroupedBackground)
                .navigationBarsPadding(),
    ) {
        // Header bar: centered segmented switcher (220dp) + trailing Done button (matches FollowList.swift).
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
        ) {
            AdaptiveTabRow(
                selectedTabIndex = if (state.following) 1 else 0,
                tabs =
                    listOf(
                        AdaptiveTabItem(label = followersLabel),
                        AdaptiveTabItem(label = followingLabel),
                    ),
                onTabSelected = { index -> viewModel.select(following = index == 1) },
                equalWidth = true,
                modifier =
                    Modifier
                        .width(220.dp)
                        .align(Alignment.Center),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Text(
                    text = tr("common.done"),
                    style = OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.brand,
                )
            }
        }

        HorizontalDivider(color = OnvoColor.separator, thickness = 0.5.dp)

        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        ) {
            when {
                page.rows.isEmpty() && (page.loading || (!page.loaded && !page.error)) -> {
                    AdaptiveCircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = OnvoColor.brand,
                    )
                }
                page.rows.isEmpty() && page.error -> {
                    ErrorStateView(retry = viewModel::retry)
                }
                page.rows.isEmpty() -> {
                    EmptyStateView(
                        art = EmptyArt.People,
                        title = if (state.following) followingLabel else followersLabel,
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = OnvoSpacing.sm),
                    ) {
                        items(page.rows, key = { it.id }) { user ->
                            if (!state.following && state.isOwnProfile) {
                                UserRow(
                                    avatarUrl = user.avatarUrl,
                                    displayName = user.fullName.ifBlank { user.username },
                                    username = user.username,
                                    verified = user.isVerified,
                                    plusActive = user.hasPlus,
                                    onClick = { onOpenProfile(user.username.ifBlank { user.id }) },
                                    trailing = {
                                        TextButton(
                                            onClick = { confirmRemoval = user },
                                            enabled = !state.isRemoving,
                                        ) {
                                            Text(
                                                text = tr("privacy.remove"),
                                                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                                                color = OnvoColor.destructive,
                                            )
                                        }
                                    },
                                )
                            } else {
                                FollowableUserRow(
                                    user = user,
                                    onOpenProfile = onOpenProfile,
                                )
                            }
                        }

                        if (page.error) {
                            item(key = "people_retry") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    TextButton(onClick = viewModel::retry) {
                                        Text(
                                            text = tr("timeline.retry"),
                                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                                            color = OnvoColor.brand,
                                        )
                                    }
                                }
                            }
                        } else if (page.loading) {
                            item(key = "people_loading") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AdaptiveCircularProgressIndicator(color = OnvoColor.brand)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmRemoval?.let { person ->
        AdaptiveAlertDialog(
            onConfirm = {
                confirmRemoval = null
                viewModel.removeFollower(person.id)
            },
            onDismiss = { confirmRemoval = null },
            confirmText = tr("privacy.remove"),
            dismissText = tr("common.cancel"),
            title = tr("privacy.removeTitle", "username" to person.username),
            text = "",
            iosDialogStyle = AlertDialogIosStyle.ActionSheet,
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}

/**
 * Compatibility entry point for `OnvoNavHost` (`Followers` route).
 * Delegates directly to [FollowList].
 */
@Composable
fun ProfilePeopleRoot(
    userId: String,
    showFollowing: Boolean,
    onProfileClicked: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ProfilePeopleViewModel = koinViewModel(),
) {
    FollowList(
        userId = userId,
        initialFollowing = showFollowing,
        onOpenProfile = onProfileClicked,
        onDismiss = onBack,
        viewModel = viewModel,
    )
}
