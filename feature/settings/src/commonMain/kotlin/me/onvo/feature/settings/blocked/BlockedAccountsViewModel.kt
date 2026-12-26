package me.onvo.feature.settings.blocked

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.PreferencesRepository
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words

@Immutable
data class BlockedAccountsState(
    /** Null until the list is known. */
    val rows: ImmutableList<BlockedAccount>? = null,
    val error: AppError? = null,
    val isRefreshing: Boolean = false,
)

sealed interface BlockedAccountsIntent {
    data object Refresh : BlockedAccountsIntent

    data class Unblock(
        val row: BlockedAccount,
    ) : BlockedAccountsIntent
}

class BlockedAccountsViewModel(
    private val preferences: PreferencesRepository,
) : SettingsViewModel<BlockedAccountsState, BlockedAccountsIntent>(BlockedAccountsState()) {
    init {
        preferences.blockedAccounts
            .onEach { update { copy(rows = it.value?.toImmutableList(), error = it.error) } }
            .launchIn(viewModelScope)
        viewModelScope.launch { preferences.loadBlockedAccounts() }
    }

    override fun onIntent(intent: BlockedAccountsIntent) {
        when (intent) {
            BlockedAccountsIntent.Refresh ->
                viewModelScope.launch {
                    update { copy(isRefreshing = true) }
                    preferences.loadBlockedAccounts()
                    update { copy(isRefreshing = false) }
                }
            is BlockedAccountsIntent.Unblock ->
                viewModelScope.launch {
                    if (save("settings.blocked.unblockError") { preferences.unblock(intent.row.id) }) {
                        say(Words("settings.blocked.unblocked", "name" to intent.row.words()))
                    }
                }
        }
    }
}

/** What to call a blocked sender: some have no name, and some names mean nothing any more. */
fun BlockedAccount.words(): Any = when {
    isGuest -> Words("guest.name")
    isDeleted -> Words("settings.blocked.deleted")
    else -> label
}
