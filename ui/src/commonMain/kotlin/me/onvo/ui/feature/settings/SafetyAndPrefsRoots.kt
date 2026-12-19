package me.onvo.ui.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.domain.repository.SafetySettings
import me.onvo.presentation.feature.settings.BlockedAccountsEffect
import me.onvo.presentation.feature.settings.BlockedAccountsViewModel
import me.onvo.presentation.feature.settings.BlockedWordsEffect
import me.onvo.presentation.feature.settings.BlockedWordsViewModel
import me.onvo.presentation.feature.settings.SettingsPrefsEffect
import me.onvo.presentation.feature.settings.SettingsPrefsUiState
import me.onvo.presentation.feature.settings.SettingsPrefsViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Safety & privacy screen (ports iOS `SafetyView` in `SettingsView.swift`).
 *
 * Uses per-key saving locks (no single-lock freeze) and never fires a POST on initial hydration.
 */
@Composable
fun SafetyRoot(
    onBack: () -> Unit,
    onNavigateBlockedWords: (() -> Unit)? = null,
    onNavigateBlockedAccounts: (() -> Unit)? = null,
    viewModel: SettingsPrefsViewModel? = koinOrNull(),
) {
    var inlineSubScreen by remember { mutableStateOf<SafetyInlineSub?>(null) }

    when (inlineSubScreen) {
        SafetyInlineSub.BlockedWords -> {
            BlockedWordsRoot(onBack = { inlineSubScreen = null })
            return
        }
        SafetyInlineSub.BlockedAccounts -> {
            BlockedAccountsRoot(onBack = { inlineSubScreen = null })
            return
        }
        null -> Unit
    }

    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value ?: SettingsPrefsUiState()

    LaunchedEffect(viewModel) {
        viewModel?.load()
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            if (effect is SettingsPrefsEffect.Error) {
                ToastCenter.error(effect.error.toSettingsToastMessage())
            }
        }
    }

    val safetyRows =
        listOf(
            Triple(
                SettingsPrefsViewModel.KEY_ALLOW_ONLY_REGISTERED,
                state.safety.allowOnlyRegistered,
            ) { s: SafetySettings, v: Boolean -> s.copy(allowOnlyRegistered = v) },
            Triple(
                SettingsPrefsViewModel.KEY_PROFANITY_FILTER,
                state.safety.profanityFilter,
            ) { s, v -> s.copy(profanityFilter = v) },
            Triple(
                SettingsPrefsViewModel.KEY_ALLOW_ONLY_VERIFIED,
                state.safety.allowOnlyVerified,
            ) { s, v -> s.copy(allowOnlyVerified = v) },
            Triple(
                SettingsPrefsViewModel.KEY_ALLOW_ONLY_FROM_COUNTRY,
                state.safety.allowOnlyFromCountry,
            ) { s, v -> s.copy(allowOnlyFromCountry = v) },
            Triple(
                SettingsPrefsViewModel.KEY_HIDE_STORIES_VIEW,
                state.safety.hideStoriesView,
            ) { s, v -> s.copy(hideStoriesView = v) },
            Triple(
                SettingsPrefsViewModel.KEY_HIDE_LIKES,
                state.safety.hideLikes,
            ) { s, v -> s.copy(hideLikes = v) },
            Triple(
                SettingsPrefsViewModel.KEY_ALLOW_ANON_STORIES,
                state.safety.allowAnonStories,
            ) { s, v -> s.copy(allowAnonStories = v) },
        )

    SettingsScaffold(
        title = tr("settings.safety.title"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard(footer = tr("privacy.hint")) {
                SettingsToggleRow(
                    title = tr("privacy.account"),
                    checked = state.privateAccount,
                    enabled = state.loaded && !state.savingPrivacy,
                    onCheckedChange = { viewModel?.setPrivate(it) },
                )
                if (!state.loaded && !state.loading) {
                    SettingsRowDivider()
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { viewModel?.load(force = true) }
                                .padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
                    ) {
                        Text(
                            text = tr("timeline.retry"),
                            style = OnvoFont.body,
                            color = OnvoColor.brand,
                        )
                    }
                }
            }

            SettingsGroupCard {
                safetyRows.forEachIndexed { index, (key, checked, updater) ->
                    SettingsToggleRow(
                        title = tr("settings.safety.$key"),
                        checked = checked,
                        enabled = state.loaded && key !in state.savingSafetyKeys,
                        onCheckedChange = { enabled -> viewModel?.toggleSafety(key, enabled, updater) },
                    )
                    if (index < safetyRows.lastIndex) {
                        SettingsRowDivider()
                    }
                }
            }

            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("settings.safety.blockedWords"),
                    onClick = {
                        if (onNavigateBlockedWords != null) {
                            onNavigateBlockedWords()
                        } else {
                            inlineSubScreen = SafetyInlineSub.BlockedWords
                        }
                    },
                )
                SettingsRowDivider()
                SettingsNavRow(
                    title = tr("settings.safety.blocked"),
                    onClick = {
                        if (onNavigateBlockedAccounts != null) {
                            onNavigateBlockedAccounts()
                        } else {
                            inlineSubScreen = SafetyInlineSub.BlockedAccounts
                        }
                    },
                )
            }

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}

private enum class SafetyInlineSub { BlockedWords, BlockedAccounts }

/**
 * Blocked words manager (ports iOS `BlockedWordsView` in `SafetyDetailViews.swift`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockedWordsRoot(
    onBack: () -> Unit,
    viewModel: BlockedWordsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        if (effect is BlockedWordsEffect.Error) {
            ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    SettingsScaffold(
        title = tr("settings.safety.blockedWords"),
        onBack = onBack,
    ) { modifier ->
        Box(modifier) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            ) {
                SettingsGroupCard(footer = tr("settings.safety.blockedWordsDesc")) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = OnvoSpacing.lg, end = OnvoSpacing.sm, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (state.draft.isEmpty()) {
                                Text(
                                    text = tr("settings.safety.blockedWordsPlaceholder"),
                                    style = OnvoFont.body,
                                    color = OnvoColor.placeholderText,
                                )
                            }
                            BasicTextField(
                                value = state.draft,
                                onValueChange = viewModel::onDraftChanged,
                                singleLine = true,
                                keyboardOptions =
                                    KeyboardOptions(
                                        autoCorrectEnabled = false,
                                        imeAction = ImeAction.Done,
                                    ),
                                keyboardActions = KeyboardActions(onDone = { viewModel.add() }),
                                textStyle = OnvoFont.body.copy(color = OnvoColor.label),
                                cursorBrush = SolidColor(OnvoColor.brand),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            )
                        }
                        TextButton(
                            onClick = { viewModel.add() },
                            enabled = state.canAdd,
                        ) {
                            Text(
                                text = tr("settings.safety.addWord"),
                                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                                color = if (state.canAdd) OnvoColor.brand else OnvoColor.tertiaryLabel,
                            )
                        }
                    }
                }

                if (state.words.isNotEmpty()) {
                    SettingsGroupCard {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.words.forEach { word ->
                                Row(
                                    modifier =
                                        Modifier
                                            .clip(CircleShape)
                                            .background(OnvoColor.secondarySystemBackground)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = word,
                                        style = OnvoFont.subheadline,
                                        color = OnvoColor.label,
                                    )
                                    Box(
                                        modifier =
                                            Modifier
                                                .clickable(role = Role.Button) { viewModel.remove(word) }
                                                .padding(2.dp),
                                    ) {
                                        CupertinoIcon(
                                            iconCode = CupertinoIcons.xmarkCircleFill,
                                            size = 16.dp,
                                            tint = OnvoColor.secondaryLabel,
                                            contentDescription = tr("settings.safety.removeWord", "word" to word),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.loading) {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = OnvoColor.brand,
                )
            }
        }
    }
}

/**
 * Blocked accounts list (ports iOS `BlockedAccountsView` in `SafetyDetailViews.swift`),
 * rendering BOTH real users AND anonymous guest (`vuse`) blocks.
 */
@Composable
fun BlockedAccountsRoot(
    onBack: () -> Unit,
    viewModel: BlockedAccountsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        if (effect is BlockedAccountsEffect.Error) {
            ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    SettingsScaffold(
        title = tr("settings.safety.blocked"),
        onBack = onBack,
    ) { modifier ->
        Box(modifier.background(OnvoColor.systemBackground)) {
            if (state.rows.isEmpty() && !state.loading) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(OnvoSpacing.xxl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.handRaised,
                        size = 44.dp,
                        tint = OnvoColor.tertiaryLabel,
                    )
                    Text(
                        text = tr("settings.safety.noBlocked"),
                        style = OnvoFont.headline,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items = state.rows, key = { it.id }) { row ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                        ) {
                            Avatar(
                                url = row.targetAvatarUrl,
                                name = row.targetLabel,
                                size = 40.dp,
                                isGuest = row.isGuest,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = row.targetLabel,
                                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = OnvoColor.label,
                                )
                                row.targetHandle?.takeIf { it.isNotBlank() }?.let { handle ->
                                    Text(
                                        text = handle,
                                        style = OnvoFont.caption1,
                                        color = OnvoColor.secondaryLabel,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { viewModel.unblock(row) },
                                shape = RoundedCornerShape(OnvoRadius.sm),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                border = BorderStroke(0.5.dp, OnvoColor.separator),
                                colors =
                                    ButtonDefaults.outlinedButtonColors(
                                        containerColor = OnvoColor.secondarySystemBackground,
                                        contentColor = OnvoColor.brand,
                                    ),
                            ) {
                                Text(
                                    text = tr("profile.unblock"),
                                    style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                                    color = OnvoColor.brand,
                                )
                            }
                        }
                        SettingsRowDivider(startInset = 68.dp)
                    }
                }
            }

            if (state.loading) {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = OnvoColor.brand,
                )
            }
        }
    }
}

/**
 * Inbox preferences (ports iOS `InboxPrefsView` in `SettingsView.swift`).
 *
 * Fixes iOS bug #11: toggles only fire `POST settings/preferences` on explicit user interaction
 * after hydration completes — NEVER on initial load.
 */
@Composable
fun InboxRulesRoot(
    onBack: () -> Unit,
    viewModel: SettingsPrefsViewModel? = koinOrNull(),
) {
    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value ?: SettingsPrefsUiState()

    LaunchedEffect(viewModel) {
        viewModel?.load()
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            if (effect is SettingsPrefsEffect.Error) {
                ToastCenter.error(effect.error.toSettingsToastMessage())
            }
        }
    }

    val enabled = state.hydration.canPersistUserToggle

    SettingsScaffold(
        title = tr("settings.inboxPrefs.title"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard {
                SettingsToggleRow(
                    title = tr("settings.inboxPrefs.allow_only_following"),
                    checked = state.inbox.allowOnlyFollowing,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleInbox { it.copy(allowOnlyFollowing = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.inboxPrefs.stop_drawing"),
                    checked = state.inbox.stopDrawing,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleInbox { it.copy(stopDrawing = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.inboxPrefs.stop_music"),
                    checked = state.inbox.stopMusic,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleInbox { it.copy(stopMusic = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.inboxPrefs.stop_movie"),
                    checked = state.inbox.stopMovie,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleInbox { it.copy(stopMovie = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.inboxPrefs.stop_all"),
                    checked = state.inbox.stopAll,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleInbox { it.copy(stopAll = v) } },
                )
            }
        }
    }
}

/**
 * Notification preferences (ports iOS `NotifPrefsView` in `SettingsView.swift`, all 7 toggles
 * including `notify_new_like`).
 *
 * Fixes iOS bug #11: never fires a spurious POST on initial hydration.
 */
@Composable
fun NotificationPrefsRoot(
    onBack: () -> Unit,
    viewModel: SettingsPrefsViewModel? = koinOrNull(),
) {
    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value ?: SettingsPrefsUiState()

    LaunchedEffect(viewModel) {
        viewModel?.load()
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            if (effect is SettingsPrefsEffect.Error) {
                ToastCenter.error(effect.error.toSettingsToastMessage())
            }
        }
    }

    val enabled = state.hydration.canPersistUserToggle

    SettingsScaffold(
        title = tr("settings.notif.title"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard {
                SettingsToggleRow(
                    title = tr("settings.notif.notify_new_question"),
                    checked = state.notifications.notifyNewQuestion,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyNewQuestion = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_new_follower"),
                    checked = state.notifications.notifyNewFollower,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyNewFollower = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_new_reply"),
                    checked = state.notifications.notifyNewReply,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyNewReply = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_new_like"),
                    checked = state.notifications.notifyNewLike,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyNewLike = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_recommendation"),
                    checked = state.notifications.notifyRecommendation,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyRecommendation = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_story_like"),
                    checked = state.notifications.notifyStoryLike,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyStoryLike = v) } },
                )
                SettingsRowDivider()
                SettingsToggleRow(
                    title = tr("settings.notif.notify_story_views"),
                    checked = state.notifications.notifyStoryViews,
                    enabled = enabled,
                    onCheckedChange = { v -> viewModel?.toggleNotification { it.copy(notifyStoryViews = v) } },
                )
            }
        }
    }
}
