package me.onvo.feature.settings.blocked

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.BlockedAccount
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.Words
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun BlockedAccountsRoot(model: BlockedAccountsViewModel = koinViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    SettingsEffects(model.effects)
    BlockedAccountsScreen(state, model::onIntent, { navigator.open(Route.Profile(it)) }, navigator::back)
}

@Composable
fun BlockedAccountsScreen(
    state: BlockedAccountsState,
    onIntent: (BlockedAccountsIntent) -> Unit,
    onOpenProfile: (username: String) -> Unit,
    onBack: () -> Unit,
) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPage(
        title = tr("settings.safety.blocked"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(BlockedAccountsIntent.Refresh) },
    ) {
        val rows = state.rows
        when {
            rows != null && rows.isEmpty() ->
                EmptyState(
                    tr("settings.safety.noBlocked"),
                    Modifier.fillMaxWidth(),
                    EmptyArt.People,
                    message = tr("settings.blocked.emptyText"),
                )
            rows != null ->
                Column {
                    for (row in rows) key(row.id) { BlockedRow(row, onOpenProfile) { asked = row.id } }
                }
            state.error != null ->
                ErrorState(
                    error = state.error,
                    onRetry = { onIntent(BlockedAccountsIntent.Refresh) },
                    message = tr("settings.blocked.error"),
                    isRetrying = state.isRefreshing,
                )
            else -> SkeletonList(5) { SkeletonRow(avatar = 44.dp, margin = 0.dp) }
        }
    }
    state.rows?.firstOrNull { it.id == asked }?.let { row ->
        ConfirmDialog(
            title = tr("settings.blocked.unblockTitle", "name" to row.name()),
            message = tr(if (row.isGuest) "settings.blocked.unblockGuestText" else "settings.blocked.unblockText"),
            confirmTitle = tr("profile.unblock"),
            onConfirm = { onIntent(BlockedAccountsIntent.Unblock(row)) },
            onDismiss = { asked = null },
        )
    }
}

/** The button goes below the name once both do not fit beside each other. */
@Composable
private fun BlockedRow(
    row: BlockedAccount,
    onOpenProfile: (String) -> Unit,
    onUnblock: () -> Unit,
) {
    val label = tr("profile.unblock") + ", " + row.name()
    val button = @Composable {
        OnvoButton(
            title = tr("profile.unblock"),
            onClick = onUnblock,
            modifier = Modifier.semantics { contentDescription = label },
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
    }
    if (isLargeText()) {
        Column(Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.sm)) {
            Identity(row, onOpenProfile, Modifier.fillMaxWidth())
            button()
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Identity(row, onOpenProfile, Modifier.weight(1f))
            button()
        }
    }
}

@Composable
private fun Identity(
    row: BlockedAccount,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier,
) {
    val username = row.handle?.takeIf { !row.isGuest && !row.isDeleted && it.startsWith("@") }?.drop(1)
    Row(
        modifier.then(
            if (username !=
                null
            ) {
                Modifier.pressable({ onOpenProfile(username) })
            } else {
                Modifier.semantics(mergeDescendants = true) {}
            },
        ),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Avatar(if (row.isGuest || row.isDeleted) null else row.avatarUrl, row.name(), size = 44.dp, isGuest = row.isGuest)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(row.name(), style = OnvoTheme.type.callout, color = OnvoTheme.colors.text, fontWeight = FontWeight.SemiBold)
            val handle = row.handle
            if (handle != null && !row.isDeleted) {
                Text(OnvoFormat.leftToRight(handle), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun BlockedAccount.name(): String = when (val words = words()) {
    is Words -> words.text(LocalLanguage.current)
    else -> words.toString()
}
