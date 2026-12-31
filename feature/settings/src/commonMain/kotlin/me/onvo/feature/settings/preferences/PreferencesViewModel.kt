package me.onvo.feature.settings.preferences

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.value
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.DirectAudience
import me.onvo.domain.account.PreferenceField
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.session.SessionStore
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.words

@Immutable
data class PreferencesPageState(
    val preferences: AccountPreferences? = null,
    val error: AppError? = null,
    val isRefreshing: Boolean = false,
    /** What stands below a row whose last change was taken back. */
    val failures: ImmutableMap<PreferenceField, Words> = persistentMapOf(),
    /** Whether the account becomes private or public shows only after the server took it. */
    val isSavingPrivacy: Boolean = false,
    val showGender: Boolean? = null,
    val isSavingGender: Boolean = false,
    val blockedWords: Int? = null,
    val blockedAccounts: Int? = null,
)

sealed interface PreferencesIntent {
    data object Refresh : PreferencesIntent

    data class Set(
        val key: PreferenceKey,
        val value: Boolean,
    ) : PreferencesIntent

    data class SetDirectAudience(
        val audience: DirectAudience,
    ) : PreferencesIntent

    data class SetPrivate(
        val isPrivate: Boolean,
    ) : PreferencesIntent

    data class SetShowGender(
        val isOn: Boolean,
    ) : PreferencesIntent
}

/** The switches of Inbox, Notifications and Privacy. */
class PreferencesViewModel(
    private val preferences: PreferencesRepository,
    private val session: SessionStore,
    private val accounts: AccountRepository? = null,
) : SettingsViewModel<PreferencesPageState, PreferencesIntent>(PreferencesPageState()) {
    init {
        preferences.preferences
            .onEach { now ->
                val failures =
                    now.failures.entries
                        .mapNotNull { (field, error) -> error.words("settings.save.error")?.let { field to it } }
                        .toMap()
                        .toImmutableMap()
                update { copy(preferences = now.shown, error = now.error, failures = failures) }
            }.launchIn(viewModelScope)
        accounts?.account?.onEach { update { copy(showGender = it.value?.showGender) } }?.launchIn(viewModelScope)
        preferences.blockedWords.onEach { update { copy(blockedWords = it.value?.size) } }.launchIn(viewModelScope)
        preferences.blockedAccounts.onEach { update { copy(blockedAccounts = it.value?.size) } }.launchIn(viewModelScope)
        viewModelScope.launch { preferences.loadPreferences() }
        viewModelScope.launch { accounts?.load() }
    }

    override fun onIntent(intent: PreferencesIntent) {
        when (intent) {
            PreferencesIntent.Refresh ->
                viewModelScope.launch {
                    update { copy(isRefreshing = true) }
                    preferences.loadPreferences(force = true)
                    accounts?.load(force = true)
                    update { copy(isRefreshing = false) }
                }
            // The row itself says when it fails, so there is no message on top of it.
            is PreferencesIntent.Set -> viewModelScope.launch { preferences.set(intent.key, intent.value) }
            is PreferencesIntent.SetDirectAudience -> viewModelScope.launch { preferences.setDirectAudience(intent.audience) }
            is PreferencesIntent.SetPrivate -> setPrivate(intent.isPrivate)
            is PreferencesIntent.SetShowGender -> setShowGender(intent.isOn)
        }
    }

    private fun setShowGender(isOn: Boolean) {
        val repo = accounts ?: return
        if (state.value.isSavingGender) return
        val before = state.value.showGender
        update { copy(showGender = isOn, isSavingGender = true) }
        viewModelScope.launch {
            if (!save { repo.updateProfile(ProfileUpdate(showGender = isOn)) }) {
                update { copy(showGender = before) }
            }
            update { copy(isSavingGender = false) }
        }
    }

    private fun setPrivate(isPrivate: Boolean) {
        if (state.value.isSavingPrivacy) return
        update { copy(isSavingPrivacy = true) }
        viewModelScope.launch {
            if (save { preferences.setPrivate(isPrivate) }) session.refresh()
            update { copy(isSavingPrivacy = false) }
        }
    }
}
