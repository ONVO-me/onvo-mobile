package me.onvo.feature.settings.sessions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.account.Device
import me.onvo.domain.account.DeviceNames
import me.onvo.domain.account.DevicesRepository
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words

@Immutable
data class SessionsState(
    val isKnown: Boolean = false,
    val current: Device? = null,
    val others: ImmutableList<Device> = persistentListOf(),
    val error: AppError? = null,
    val isRefreshing: Boolean = false,
    val isEndingOthers: Boolean = false,
)

sealed interface SessionsIntent {
    data object Refresh : SessionsIntent

    /** Signs another device out. This one leaves through the sign-out of the app. */
    data class SignOut(
        val device: Device,
    ) : SessionsIntent

    /** Signs out every other device while keeping this device signed in. */
    data object SignOutOthers : SessionsIntent
}

class SessionsViewModel(
    private val devices: DevicesRepository,
) : SettingsViewModel<SessionsState, SessionsIntent>(SessionsState()) {
    init {
        devices.devices
            .onEach { loaded ->
                update {
                    copy(
                        isKnown = loaded.value != null,
                        current = loaded.value?.firstOrNull { it.isCurrent },
                        others =
                            loaded.value
                                .orEmpty()
                                .filterNot { it.isCurrent }
                                .toImmutableList(),
                        error = loaded.error,
                    )
                }
            }.launchIn(viewModelScope)
        viewModelScope.launch { devices.load() }
    }

    override fun onIntent(intent: SessionsIntent) {
        when (intent) {
            SessionsIntent.Refresh ->
                viewModelScope.launch {
                    update { copy(isRefreshing = true) }
                    devices.load()
                    update { copy(isRefreshing = false) }
                }
            is SessionsIntent.SignOut ->
                viewModelScope.launch {
                    if (save("settings.devices.signOutError") { devices.revoke(intent.device.id) }) {
                        say(Words("settings.devices.signedOut", "device" to intent.device.words()))
                    }
                }
            SessionsIntent.SignOutOthers ->
                viewModelScope.launch {
                    if (state.value.isEndingOthers) return@launch
                    update { copy(isEndingOthers = true) }
                    try {
                        if (save("settings.devices.signOutError") { devices.revokeOthers() }) {
                            say(Words("settings.devices.othersSignedOut"))
                        }
                    } finally {
                        update { copy(isEndingOthers = false) }
                    }
                }
        }
    }
}

/** The name of a session, or the words for a device without one. */
fun Device.words(): Any {
    val label = label
    return label.name ?: Words(
        when {
            platform == "android" -> "settings.devices.android"
            platform == "web" || label.kind == DeviceNames.Kind.Computer -> "settings.devices.web"
            else -> "settings.devices.unknown"
        },
    )
}
