package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.SettingsInfo
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StatusRepository

data class SettingsPrefsUiState(
    val info: SettingsInfo? = null,
    val safety: SafetySettings = SafetySettings(profanityFilter = true),
    val inbox: InboxPrefs = InboxPrefs(),
    val notifications: NotificationPrefs = NotificationPrefs(),
    val privateAccount: Boolean = false,
    val hydration: PreferenceHydrationState = PreferenceHydrationState(),
    val savingPrivacy: Boolean = false,
    val savingSafetyKeys: Set<String> = emptySet(),
    val signingOut: Boolean = false,
) {
    val loaded: Boolean get() = hydration.loaded
    val loading: Boolean get() = hydration.loading
}

sealed interface SettingsPrefsEffect {
    data class Error(val error: AppError) : SettingsPrefsEffect

    data object SignedOut : SettingsPrefsEffect
}

/**
 * Shared Settings preferences state owner (ports iOS `SettingsModel.swift`).
 *
 * Fixes:
 * - iOS bug #11 (`PrefToggleList` spurious POST on initial load): [load] only hydrates state and
 *   never invokes save callbacks; user toggle handlers guard on `hydration.canPersistUserToggle`.
 * - iOS single-lock safety quirk: tracks in-flight saves per key (`savingSafetyKeys`) so toggling
 *   one switch does not freeze all 7 switches.
 */
class SettingsPrefsViewModel(
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
    private val statusRepository: StatusRepository,
    private val appEvents: AppEvents,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsPrefsUiState())
    val state: StateFlow<SettingsPrefsUiState> = _state.asStateFlow()

    private val _effect = Channel<SettingsPrefsEffect>(Channel.BUFFERED)
    val effect: Flow<SettingsPrefsEffect> = _effect.receiveAsFlow()

    fun load(force: Boolean = false) {
        val current = _state.value
        if ((!force && current.loaded) || current.loading) return
        _state.update { it.copy(hydration = it.hydration.copy(loading = true, failed = false)) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.fetchSettingsInfo() }
            when (result) {
                is AppResult.Success -> {
                    val info = result.value
                    val isPrivate = info.privacyStatus == "private" || info.safety.privateAccount
                    _state.update {
                        it.copy(
                            info = info,
                            safety = info.safety.copy(privateAccount = isPrivate),
                            inbox = info.inbox,
                            notifications = info.notifications,
                            privateAccount = isPrivate,
                            hydration = PreferenceHydrationState(loaded = true, loading = false, failed = false),
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            hydration = PreferenceHydrationState(loaded = false, loading = false, failed = true),
                        )
                    }
                }
            }
        }
    }

    fun setPrivate(enabled: Boolean) {
        val current = _state.value
        if (!current.hydration.canPersistUserToggle || current.savingPrivacy || enabled == current.privateAccount) {
            return
        }
        val previous = current.privateAccount
        _state.update { it.copy(savingPrivacy = true, privateAccount = enabled) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    settingsRepository.update("privacy_status", "privacy_status", enabled)
                }
            when (result) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            savingPrivacy = false,
                            privateAccount = enabled,
                            safety = it.safety.copy(privateAccount = enabled),
                        )
                    }
                    if (!enabled) statusRepository.updateRequestCount(0)
                    appEvents.emit(AppEvent.RelationshipChanged)
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(savingPrivacy = false, privateAccount = previous) }
                    _effect.send(SettingsPrefsEffect.Error(result.error))
                }
            }
        }
    }

    fun toggleSafety(
        key: String,
        enabled: Boolean,
        updateSafety: (SafetySettings, Boolean) -> SafetySettings,
    ) {
        val current = _state.value
        if (!current.hydration.canPersistUserToggle || key in current.savingSafetyKeys) return
        val previous = current.safety
        val next = updateSafety(previous, enabled)
        _state.update { it.copy(safety = next, savingSafetyKeys = it.savingSafetyKeys + key) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.update("safety", key, enabled) }
            when (result) {
                is AppResult.Success -> {
                    _state.update { it.copy(savingSafetyKeys = it.savingSafetyKeys - key) }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            safety = updateSafety(it.safety, readSafetyKey(previous, key)),
                            savingSafetyKeys = it.savingSafetyKeys - key,
                        )
                    }
                    _effect.send(SettingsPrefsEffect.Error(result.error))
                }
            }
        }
    }

    fun toggleInbox(transform: (InboxPrefs) -> InboxPrefs) {
        val current = _state.value
        if (!current.hydration.canPersistUserToggle) return
        val previous = current.inbox
        val next = transform(previous)
        if (next == previous) return
        _state.update { it.copy(inbox = next) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.setInbox(next) }
            if (result is AppResult.Failure) {
                _state.update { it.copy(inbox = previous) }
                _effect.send(SettingsPrefsEffect.Error(result.error))
            }
        }
    }

    fun toggleNotification(transform: (NotificationPrefs) -> NotificationPrefs) {
        val current = _state.value
        if (!current.hydration.canPersistUserToggle) return
        val previous = current.notifications
        val next = transform(previous)
        if (next == previous) return
        _state.update { it.copy(notifications = next) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.setNotifications(next) }
            if (result is AppResult.Failure) {
                _state.update { it.copy(notifications = previous) }
                _effect.send(SettingsPrefsEffect.Error(result.error))
            }
        }
    }

    fun signOut() {
        if (_state.value.signingOut) return
        _state.update { it.copy(signingOut = true) }
        viewModelScope.launch {
            withContext(dispatchers.io) { authRepository.logout() }
            statusRepository.clear()
            appEvents.emit(AppEvent.SignedOut)
            _state.update { it.copy(signingOut = false) }
            _effect.send(SettingsPrefsEffect.SignedOut)
        }
    }

    private fun readSafetyKey(
        safety: SafetySettings,
        key: String,
    ): Boolean =
        when (key) {
            KEY_ALLOW_ONLY_REGISTERED -> safety.allowOnlyRegistered
            KEY_PROFANITY_FILTER -> safety.profanityFilter
            KEY_ALLOW_ONLY_VERIFIED -> safety.allowOnlyVerified
            KEY_ALLOW_ONLY_FROM_COUNTRY -> safety.allowOnlyFromCountry
            KEY_HIDE_STORIES_VIEW -> safety.hideStoriesView
            KEY_HIDE_LIKES -> safety.hideLikes
            KEY_ALLOW_ANON_STORIES -> safety.allowAnonStories
            else -> false
        }

    companion object {
        const val KEY_ALLOW_ONLY_REGISTERED = "allow_only_registered"
        const val KEY_PROFANITY_FILTER = "profanity_filter"
        const val KEY_ALLOW_ONLY_VERIFIED = "allow_only_verified"
        const val KEY_ALLOW_ONLY_FROM_COUNTRY = "allow_only_from_country"
        const val KEY_HIDE_STORIES_VIEW = "hide_stories_view"
        const val KEY_HIDE_LIKES = "hide_likes"
        const val KEY_ALLOW_ANON_STORIES = "allow_anon_stories"
    }
}
