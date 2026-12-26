package me.onvo.feature.settings.preferences

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.platform.push.NotificationChannels
import me.onvo.platform.push.PushAccess
import me.onvo.platform.push.PushPermission

@Immutable
data class NotificationAccessState(
    /** Unknown before the first look, so that nothing flashes by. */
    val access: PushAccess = PushAccess.Unknown,
    val channels: ImmutableList<NotificationChannels.Channel> = persistentListOf(),
)

sealed interface NotificationAccessIntent {
    /** Also after a visit to the system settings. */
    data object Look : NotificationAccessIntent

    data object Ask : NotificationAccessIntent

    /** Null opens the page of the app. */
    data class OpenSettings(
        val channelId: String? = null,
    ) : NotificationAccessIntent
}

/** What the system lets ONVO show on this device. */
class NotificationAccessViewModel(
    private val permission: PushPermission,
    private val channels: NotificationChannels,
) : SettingsViewModel<NotificationAccessState, NotificationAccessIntent>(NotificationAccessState()) {
    init {
        permission.access.onEach { update { copy(access = it) } }.launchIn(viewModelScope)
        look()
    }

    override fun onIntent(intent: NotificationAccessIntent) {
        when (intent) {
            NotificationAccessIntent.Look -> look()
            NotificationAccessIntent.Ask -> viewModelScope.launch { permission.request() }
            is NotificationAccessIntent.OpenSettings ->
                if (intent.channelId == null || !channels.open(intent.channelId)) permission.openSettings()
        }
    }

    private fun look() {
        permission.refresh()
        update { copy(channels = this@NotificationAccessViewModel.channels.all().toImmutableList()) }
    }
}
