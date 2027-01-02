package me.onvo.feature.settings.sessions

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.ErrorState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.OnvoRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.Device
import me.onvo.domain.account.DeviceNames
import me.onvo.feature.settings.account.PasswordIntent
import me.onvo.feature.settings.account.PasswordSheet
import me.onvo.feature.settings.account.PasswordViewModel
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.feature.settings.common.SettingsSystem
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.rememberSay
import me.onvo.feature.settings.common.setting
import me.onvo.navigation.LocalNavigator
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SessionsRoot(
    model: SessionsViewModel = koinViewModel(),
    password: PasswordViewModel = koinViewModel(),
    exit: AccountExit = koinInject(),
    system: SettingsSystem = koinInject(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    val leaving by exit.running.collectAsStateWithLifecycle()
    val say = rememberSay()
    SettingsEffects(model.effects)
    SessionsScreen(
        state = state,
        onIntent = model::onIntent,
        onLeave = { everywhere -> exit.signOut(everywhere, say) },
        onChangePassword = { password.onIntent(PasswordIntent.Open) },
        onBack = LocalNavigator.current::back,
        isLeaving = leaving == AccountExit.Step.SigningOut,
        is24Hour = system.is24Hour(),
    )
    PasswordSheet(password)
}

/** Where this account is signed in. */
@Composable
fun SessionsScreen(
    state: SessionsState,
    onIntent: (SessionsIntent) -> Unit,
    onLeave: (everywhere: Boolean) -> Unit,
    onChangePassword: () -> Unit,
    onBack: () -> Unit,
    isLeaving: Boolean = false,
    is24Hour: Boolean = false,
    now: Instant = remember(state) { Clock.System.now() },
) {
    // IDs outlive a change of the device's settings, whole devices would not.
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    var asksForOthers by rememberSaveable { mutableStateOf(false) }
    var asksForAll by rememberSaveable { mutableStateOf(false) }

    fun find(id: String?) = id?.let { (state.others + listOfNotNull(state.current)).firstOrNull { device -> device.id == it } }
    SettingsPage(
        title = tr("settings.home.sessions"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(SessionsIntent.Refresh) },
    ) {
        Text(tr("settings.sessions.description"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        when {
            state.isKnown -> {
                state.current?.let { device ->
                    GroupedSection(title = tr("settings.sessions.thisDevice")) {
                        DeviceRow(device, now, { shown = device.id }, { asked = device.id })
                    }
                }
                GroupedSection(title = tr("settings.devices.other")) {
                    if (state.others.isEmpty()) {
                        Text(
                            text = tr("settings.devices.onlyThis"),
                            modifier = Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                            style = OnvoTheme.type.callout,
                            color = OnvoTheme.colors.textSecondary,
                        )
                    }
                    for (device in state.others) key(device.id) { DeviceRow(device, now, { shown = device.id }, { asked = device.id }) }
                }
                GroupedSection {
                    if (state.others.isNotEmpty()) {
                        ActionRow(
                            title = tr("settings.devices.signOutOthers"),
                            onClick = { asksForOthers = true },
                            modifier = Modifier.setting("settings.devices.signOutOthers"),
                            icon = OnvoIcon.SignOut,
                            isDestructive = true,
                            isLoading = state.isEndingOthers,
                        )
                    }
                    ActionRow(
                        title = tr("settings.devices.signOutAll"),
                        onClick = { asksForAll = true },
                        modifier = Modifier.setting("settings.devices.signOutAll"),
                        icon = OnvoIcon.SignOut,
                        isDestructive = true,
                        isLoading = isLeaving,
                    )
                }
                InfoNote(
                    text = tr("settings.devices.help"),
                    icon = OnvoIcon.Shield,
                    actionTitle = tr("settings.account.changePassword"),
                    onAction = onChangePassword,
                )
            }
            state.error != null ->
                ErrorState(
                    error = state.error,
                    onRetry = { onIntent(SessionsIntent.Refresh) },
                    message = tr("settings.devices.error"),
                    isRetrying = state.isRefreshing,
                )
            else -> SettingsSkeleton(1, 3)
        }
    }
    find(shown)?.let { device ->
        DeviceDetails(device, now, is24Hour, onDismiss = { shown = null }) {
            shown = null
            asked = device.id
        }
    }
    find(asked)?.let { device ->
        ConfirmDialog(
            title = if (device.isCurrent) tr("settings.sessions.thisDevice") else device.name(),
            message = tr(if (device.isCurrent) "settings.sessions.logOutCurrentBody" else "settings.sessions.logOutBody"),
            confirmTitle = tr("settings.sessions.logOut"),
            onConfirm = { if (device.isCurrent) onLeave(false) else onIntent(SessionsIntent.SignOut(device)) },
            onDismiss = { asked = null },
            isDestructive = true,
        )
    }
    if (asksForOthers) {
        ConfirmDialog(
            title = tr("settings.devices.signOutOthers"),
            message = tr("settings.devices.signOutOthersText"),
            confirmTitle = tr("settings.devices.signOutOthers"),
            onConfirm = { onIntent(SessionsIntent.SignOutOthers) },
            onDismiss = { asksForOthers = false },
            isDestructive = true,
        )
    }
    if (asksForAll) {
        ConfirmDialog(
            title = tr("settings.devices.signOutAll"),
            message = tr("settings.devices.signOutAllText"),
            confirmTitle = tr("settings.devices.signOutAll"),
            onConfirm = { onLeave(true) },
            onDismiss = { asksForAll = false },
            isDestructive = true,
        )
    }
}

@Composable
private fun DeviceRow(
    device: Device,
    now: Instant,
    onOpen: () -> Unit,
    onSignOut: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ActionRow(
            title = device.name(),
            onClick = onOpen,
            modifier = Modifier.weight(1f),
            detail = device.summary(now),
            icon = device.icon,
        )
        IconButton(
            icon = OnvoIcon.SignOut,
            label = tr("settings.sessions.logOut") + ", " + device.name(),
            onClick = onSignOut,
            modifier = Modifier.padding(end = OnvoSpacing.sm),
        )
    }
}

/** Everything the server knows about one session. */
@Composable
private fun DeviceDetails(
    device: Device,
    now: Instant,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onSignOut: () -> Unit,
) {
    val language = LocalLanguage.current
    OnvoSheet(onDismiss) {
        SheetHeader(device.name(), subtitle = if (device.isCurrent) tr("settings.sessions.thisDevice") else null)
        GroupedSection(
            Modifier
                .weight(
                    1f,
                    fill = false,
                ).verticalScroll(rememberScrollState())
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
            isRaised = true,
        ) {
            Fact(
                "settings.devices.seen",
                if (device.isCurrent) {
                    tr("agents.row.justNow")
                } else {
                    device.lastSeenAt?.let {
                        OnvoFormat.spoken(it, now, language)
                    }
                },
            )
            Fact("settings.devices.address", device.ipAddress?.let(OnvoFormat::leftToRight))
            Fact("settings.devices.system", device.system?.let(OnvoFormat::leftToRight))
            Fact("settings.devices.app", device.appVersion?.let(OnvoFormat::leftToRight))
            Fact("settings.devices.since", device.createdAt?.let { OnvoFormat.dateTime(it, is24Hour, language) })
        }
        OnvoButton(
            title = tr("settings.sessions.logOut"),
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            icon = OnvoIcon.SignOut,
            kind = ButtonKind.Destructive,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

@Composable
private fun Fact(
    key: String,
    value: String?,
) {
    if (value != null) OnvoRow(tr(key), value = value)
}

@Composable
private fun Device.name(): String = when (val words = words()) {
    is Words -> words.text(LocalLanguage.current)
    else -> OnvoFormat.leftToRight(words.toString())
}

private val Device.icon: OnvoIcon
    get() =
        when (label.kind) {
            DeviceNames.Kind.Phone, DeviceNames.Kind.Tablet -> OnvoIcon.PhoneDevice
            DeviceNames.Kind.Computer -> OnvoIcon.Computer
            DeviceNames.Kind.Other -> OnvoIcon.Globe
        }

private val Device.system: String?
    get() =
        osVersion?.let {
            when (platform) {
                "ios" -> "iOS $it"
                "android" -> "Android $it"
                else -> it
            }
        }

/** This device by its versions, others by their place and when they were used. */
@Composable
private fun Device.summary(now: Instant): String? {
    val parts =
        if (isCurrent) {
            listOfNotNull(
                system,
                appVersion?.let { "ONVO $it" },
            ).joinToString(" · ").ifEmpty { null }?.let { listOf(OnvoFormat.leftToRight(it)) }
        } else {
            val seen =
                lastSeenAt?.let {
                    if (now - it <
                        1.minutes
                    ) {
                        tr("agents.row.justNow")
                    } else {
                        tr(
                            "settings.sessions.lastSeen",
                            "when" to OnvoFormat.spoken(it, now, LocalLanguage.current),
                        )
                    }
                }
            listOfNotNull(seen, ipAddress?.let(OnvoFormat::leftToRight))
        }
    return parts?.joinToString(" · ")?.ifEmpty { null }
}
