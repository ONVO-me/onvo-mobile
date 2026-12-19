package me.onvo.ui.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.UserRepository
import me.onvo.presentation.feature.social.SuggestedUsersContract
import me.onvo.presentation.feature.social.SuggestedUsersViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.FollowButton
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun FollowableUserRow(
    user: User,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val userRepository = koinInject<UserRepository>()
    val currentUser by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val isSelf = user.id == currentUser?.user?.id

    UserRow(
        avatarUrl = user.avatarUrl,
        displayName = user.fullName.ifBlank { user.username },
        username = user.username,
        verified = user.isVerified,
        plusActive = user.hasPlus,
        bio = user.bio.takeIf { it.isNotBlank() },
        onClick = { onOpenProfile(user.username.ifBlank { user.id }) },
        modifier = modifier,
        trailing =
            if (!isSelf) {
                { InlineFollow(user = user) }
            } else {
                null
            },
    )
}

@Composable
fun ControlledFollowableUserRow(
    user: User,
    isCurrentUser: Boolean,
    isWorking: Boolean,
    onOpenProfile: () -> Unit,
    onToggleFollow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cancelHint = tr("privacy.cancel")
    UserRow(
        avatarUrl = user.avatarUrl,
        displayName = user.fullName.ifBlank { user.username },
        username = user.username,
        verified = user.isVerified,
        plusActive = user.hasPlus,
        bio = user.bio.takeIf { it.isNotBlank() },
        onClick = onOpenProfile,
        modifier = modifier,
        trailing =
            if (!isCurrentUser) {
                {
                    FollowButton(
                        isFollowing = user.isFollowing,
                        requested = user.followRequested,
                        enabled = !isWorking,
                        modifier =
                            if (user.followRequested) {
                                Modifier.semantics { contentDescription = cancelHint }
                            } else {
                                Modifier
                            },
                        onClick = onToggleFollow,
                    )
                }
            } else {
                null
            },
    )
}

@Composable
fun SuggestedCarousel(
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SuggestedUsersViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val interactions = koinInject<PostInteractionStore>()

    LaunchedEffect(Unit) {
        viewModel.onIntent(SuggestedUsersContract.Intent.Load)
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            SuggestedUsersContract.Effect.FollowUpdated -> interactions.relationshipsChanged()
            SuggestedUsersContract.Effect.FollowFailed -> ToastCenter.error(trNow("toast.networkError"))
        }
    }

    if (state.users.isEmpty()) return

    val containerShape = RoundedCornerShape(OnvoRadius.xl)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(containerShape)
                .background(OnvoColor.secondarySystemGroupedBackground, containerShape)
                .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Text(
            text = tr("search.suggested"),
            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoColor.label,
            modifier = Modifier.padding(horizontal = OnvoSpacing.xs),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            items(state.users, key = { it.id }) { user ->
                SuggestedUserCard(
                    user = user,
                    isWorking = user.id in state.pendingFollowIds,
                    onOpenProfile = { onOpenProfile(user.username.ifBlank { user.id }) },
                    onToggleFollow = { viewModel.onIntent(SuggestedUsersContract.Intent.FollowToggled(user.id)) },
                )
            }
        }
    }
}

@Composable
private fun SuggestedUserCard(
    user: User,
    isWorking: Boolean,
    onOpenProfile: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val displayName = user.fullName.ifBlank { user.username }
    val cancelHint = tr("privacy.cancel")
    val cardShape = RoundedCornerShape(OnvoRadius.lg)

    Column(
        modifier =
            Modifier
                .width(120.dp)
                .clip(cardShape)
                .background(OnvoColor.tertiarySystemFill, cardShape)
                .padding(OnvoSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpenProfile),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Avatar(
                url = user.avatarUrl,
                name = displayName,
                size = 56.dp,
            )
            Text(
                text = displayName,
                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${user.username}",
                style = OnvoFont.caption2,
                color = OnvoColor.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FollowButton(
            isFollowing = user.isFollowing,
            requested = user.followRequested,
            enabled = !isWorking,
            modifier =
                if (user.followRequested) {
                    Modifier.semantics { contentDescription = cancelHint }
                } else {
                    Modifier
                },
            onClick = onToggleFollow,
        )
    }
}

@Composable
private fun InlineFollow(user: User) {
    val userRepository = koinInject<UserRepository>()
    val interactions = koinInject<PostInteractionStore>()
    val dispatchers = koinInject<DispatcherProvider>()
    val scope = rememberCoroutineScope()

    var following by remember(user.id) { mutableStateOf(user.isFollowing) }
    var requested by remember(user.id) { mutableStateOf(user.followRequested) }
    var working by remember(user.id) { mutableStateOf(false) }

    LaunchedEffect(user.id, user.isFollowing, user.followRequested) {
        if (!working) {
            following = user.isFollowing
            requested = user.followRequested
        }
    }

    val cancelHint = tr("privacy.cancel")

    FollowButton(
        isFollowing = following,
        requested = requested,
        enabled = !working,
        modifier =
            if (requested) {
                Modifier.semantics { contentDescription = cancelHint }
            } else {
                Modifier
            },
        onClick = {
            if (working) return@FollowButton
            working = true
            val wantFollow = !following && !requested
            scope.launch {
                try {
                    val result =
                        withContext(dispatchers.io) {
                            if (wantFollow) {
                                userRepository.follow(user.id)
                            } else {
                                userRepository.unfollow(user.id)
                            }
                        }
                    when (result) {
                        is AppResult.Success -> {
                            following = result.value.following
                            requested = result.value.requested
                            interactions.relationshipsChanged()
                        }
                        is AppResult.Failure -> {
                            val serverMessage =
                                (result.error as? AppError.Network.ClientError)
                                    ?.body
                                    ?.takeIf { it.isNotBlank() }
                            ToastCenter.error(serverMessage ?: trNow("toast.networkError"))
                        }
                    }
                } finally {
                    working = false
                }
            }
        },
    )
}
