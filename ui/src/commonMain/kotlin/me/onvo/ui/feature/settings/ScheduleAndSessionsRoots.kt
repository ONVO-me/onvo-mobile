package me.onvo.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.dialog.uikit.AlertDialogIosStyle
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.timepicker.AdaptiveTimePicker
import io.github.nativra.ui.timepicker.rememberAdaptiveTimePickerState
import me.onvo.core.time.RelativeTime
import me.onvo.domain.repository.DeviceSession
import me.onvo.domain.repository.ScheduleType
import me.onvo.presentation.feature.settings.ScheduleEffect
import me.onvo.presentation.feature.settings.ScheduleViewModel
import me.onvo.presentation.feature.settings.SessionsEffect
import me.onvo.presentation.feature.settings.SessionsViewModel
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Quiet hours & auto-archive schedule screen (ports iOS `ScheduleView` in `SettingsView.swift`).
 *
 * Fixes iOS bug #14: displays existing windows and Nativra `AdaptiveTimePicker` controls in the
 * user's LOCAL time zone (converting local ↔ UTC at the API boundary) and names the local offset
 * in the footer hint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleRoot(
    type: ScheduleType,
    onBack: () -> Unit,
    viewModel: ScheduleViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(type) {
        viewModel.load(type)
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        if (effect is ScheduleEffect.Error) {
            ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    val startPickerState =
        rememberAdaptiveTimePickerState(
            initialHour = state.start.hour,
            initialMinute = state.start.minute,
            is24Hour = true,
        )
    val endPickerState =
        rememberAdaptiveTimePickerState(
            initialHour = state.end.hour,
            initialMinute = state.end.minute,
            is24Hour = true,
        )

    LaunchedEffect(startPickerState.hour, startPickerState.minute) {
        viewModel.onStartChanged(startPickerState.hour, startPickerState.minute)
    }
    LaunchedEffect(endPickerState.hour, endPickerState.minute) {
        viewModel.onEndChanged(endPickerState.hour, endPickerState.minute)
    }

    val titleKey = if (type == ScheduleType.Quiet) "hours.title" else "hours.archive"
    val footerKey = if (type == ScheduleType.Quiet) "hours.hintLocal" else "hours.archiveHintLocal"

    SettingsScaffold(
        title = tr(titleKey),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md)
                    .alpha(if (state.busy) 0.6f else 1f),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard(footer = tr(footerKey, "tz" to state.timeZoneLabel)) {
                state.windows.forEachIndexed { index, window ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${window.startLocal} – ${window.endLocal}",
                            style = OnvoFont.body.copy(fontFeatureSettings = "tnum"),
                            color = OnvoColor.label,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { viewModel.remove(window.id) },
                            enabled = !state.busy,
                            modifier = Modifier.size(32.dp),
                        ) {
                            CupertinoIcon(
                                iconCode = CupertinoIcons.trash,
                                size = 18.dp,
                                tint = OnvoColor.destructive,
                                contentDescription = tr("hours.remove"),
                            )
                        }
                    }
                    if (index < state.windows.lastIndex) {
                        SettingsRowDivider()
                    }
                }
                if (state.busy) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                        contentAlignment = Alignment.Center,
                    ) {
                        AdaptiveCircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = OnvoColor.brand,
                        )
                    }
                }
                if (!state.busy && !state.ready) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { viewModel.load(type) }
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
                Column(
                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    Text(
                        text = tr("hours.start"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                        color = OnvoColor.label,
                    )
                    AdaptiveTimePicker(
                        state = startPickerState,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                SettingsRowDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    Text(
                        text = tr("hours.end"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                        color = OnvoColor.label,
                    )
                    AdaptiveTimePicker(
                        state = endPickerState,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                SettingsRowDivider()
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .alpha(if (state.canAdd) 1f else 0.45f)
                            .clickable(
                                enabled = state.canAdd,
                                role = Role.Button,
                                onClick = { viewModel.add() },
                            )
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    Text(
                        text = tr("hours.schedule"),
                        style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                    )
                }
            }

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}

/**
 * Devices & active sessions screen (ports iOS `SessionsView` in `SettingsDetailViews.swift`).
 */
@Composable
fun SessionsRoot(
    onBack: () -> Unit,
    onSignedOut: () -> Unit = {},
    viewModel: SessionsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val locale = LocalAppLocale.current
    var revokingDevice by remember { mutableStateOf<DeviceSession?>(null) }

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is SessionsEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
            SessionsEffect.SignedOut -> {
                onSignedOut()
                onBack()
            }
        }
    }

    val deviceFallback = tr("settings.sessions.deviceFallback")

    SettingsScaffold(
        title = tr("settings.sessions.title"),
        onBack = onBack,
    ) { modifier ->
        Box(modifier) {
            if (state.devices.isEmpty() && !state.loading) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(OnvoSpacing.xxl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.deviceLaptop,
                        size = 44.dp,
                        tint = OnvoColor.tertiaryLabel,
                    )
                    Text(
                        text = tr("settings.sessions.empty"),
                        style = OnvoFont.headline,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    items(items = state.devices, key = { it.id }) { device ->
                        SettingsGroupCard {
                            SessionDeviceRow(
                                device = device,
                                fallbackTitle = deviceFallback,
                                localeCode = locale.code,
                                revoking = device.id in state.revokingIds,
                                onRevoke = { revokingDevice = device },
                            )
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

    revokingDevice?.let { device ->
        val body =
            if (device.current) {
                tr("settings.sessions.logOutCurrentBody")
            } else {
                tr("settings.sessions.logOutBody")
            }
        AdaptiveAlertDialog(
            onConfirm = {
                revokingDevice = null
                viewModel.revoke(device)
            },
            onDismiss = { revokingDevice = null },
            confirmText = tr("settings.sessions.logOut"),
            dismissText = tr("confirm.cancel"),
            title = tr("settings.sessions.logOut"),
            text = body,
            iosDialogStyle = AlertDialogIosStyle.ActionSheet,
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}

@Composable
private fun SessionDeviceRow(
    device: DeviceSession,
    fallbackTitle: String,
    localeCode: String,
    revoking: Boolean,
    onRevoke: () -> Unit,
) {
    val title = device.model.takeIf { it.isNotBlank() } ?: device.platform.takeIf { it.isNotBlank() } ?: fallbackTitle
    val metadata = listOfNotNull(device.platform.takeIf { it.isNotBlank() }, device.ipAddress?.takeIf { it.isNotBlank() })
        .joinToString(" · ")
    val lastSeenFormatted =
        device.lastSeen.takeIf { it.isNotBlank() }?.let { iso ->
            RelativeTime.short(iso = iso, locale = localeCode)
        }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                Text(
                    text = title,
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                )
                if (device.current) {
                    Text(
                        text = tr("settings.sessions.thisDevice"),
                        style = OnvoFont.caption2.copy(fontWeight = FontWeight.Bold),
                        color = OnvoColor.brand,
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .background(OnvoColor.brand.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (metadata.isNotEmpty()) {
                Text(
                    text = metadata,
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                )
            }
            if (!lastSeenFormatted.isNullOrBlank()) {
                Text(
                    text = tr("settings.sessions.lastSeen", "when" to lastSeenFormatted),
                    style = OnvoFont.caption2,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
        TextButton(
            onClick = onRevoke,
            enabled = !revoking,
        ) {
            Text(
                text = tr("settings.sessions.logOut"),
                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.destructive,
            )
        }
    }
}
