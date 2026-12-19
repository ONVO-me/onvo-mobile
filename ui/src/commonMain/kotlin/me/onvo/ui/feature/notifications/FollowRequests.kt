package me.onvo.ui.feature.notifications

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.UserRepository
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject

/**
 * Grouped Follow Requests section mirroring iOS `NotificationsView.requestsSection`.
 * Shown above notification rows when the active filter is All or Follows.
 */
@Composable
internal fun FollowRequestsSection(
    requests: ImmutableList<User>,
    hasMore: Boolean,
    failed: Boolean,
    updating: Boolean,
    onOpenProfile: (User) -> Unit,
    onApprove: (userId: String) -> Unit,
    onDecline: (userId: String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = tr("privacy.requests"),
            style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoColor.secondaryLabel,
            modifier = Modifier.padding(horizontal = OnvoSpacing.xs),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.lg))
                .background(OnvoColor.cardFill),
        ) {
            requests.forEachIndexed { index, user ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    UserRow(
                        user = user,
                        onClick = { onOpenProfile(user) },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        Button(
                            onClick = { onApprove(user.id) },
                            enabled = !updating,
                            shape = RoundedCornerShape(OnvoRadius.md),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OnvoColor.brand,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = tr("privacy.approve"),
                                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                        OutlinedButton(
                            onClick = { onDecline(user.id) },
                            enabled = !updating,
                            shape = RoundedCornerShape(OnvoRadius.md),
                            border = BorderStroke(1.dp, OnvoColor.separator),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = tr("privacy.decline"),
                                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoColor.label,
                            )
                        }
                    }
                }
                if (index < requests.lastIndex || failed || hasMore) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = OnvoSpacing.lg),
                        thickness = 0.5.dp,
                        color = OnvoColor.separator,
                    )
                }
            }

            if (failed) {
                TextButton(
                    onClick = onRetry,
                    enabled = !updating,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = tr("privacy.retry"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                    )
                }
            } else if (hasMore) {
                TextButton(
                    onClick = onLoadMore,
                    enabled = !updating,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = tr("privacy.more"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                    )
                }
            }
        }
    }
}

/**
 * Retained for legacy `ui/feature/misc/MiscRoots.kt` until foundation removes `misc`.
 */
@Deprecated("Moved to feature-profile-stories FollowList; kept temporarily for legacy MiscRoots.")
@Composable
internal fun RemoveFollower(
    user: User,
    users: UserRepository,
    onRemoved: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val interactions = koinInject<PostInteractionStore>()
    val removeLabel = tr("privacy.remove")
    TextButton(onClick = { confirm = true }) {
        Text(text = removeLabel, color = OnvoColor.destructive)
    }
    if (confirm) {
        AdaptiveAlertDialog(
            onConfirm = {
                if (busy) return@AdaptiveAlertDialog
                scope.launch {
                    busy = true
                    when (users.manageFollower(user.id, FollowerAction.Remove)) {
                        is AppResult.Success -> {
                            interactions.relationshipsChanged()
                            users.fetchCurrentUser()
                            confirm = false
                            onRemoved()
                        }
                        is AppResult.Failure -> {
                            confirm = false
                            ToastCenter.error(trNow("toast.networkError"))
                        }
                    }
                    busy = false
                }
            },
            onDismiss = { if (!busy) confirm = false },
            confirmText = removeLabel,
            dismissText = tr("common.cancel"),
            title = tr("privacy.removeTitle", "username" to user.username),
            text = "@${user.username}",
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}
