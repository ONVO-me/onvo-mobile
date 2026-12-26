package me.onvo.feature.settings.account

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.feature.settings.common.SettingsEffect
import me.onvo.feature.settings.common.SettingsViewModel

@Immutable
data class AccountState(
    val account: AccountDetails? = null,
    val error: AppError? = null,
    val isRefreshing: Boolean = false,
    val mail: Mail = Mail.Idle,
    /** The choice on its way to the server. */
    val savingGender: Gender? = null,
    val savingCountry: String? = null,
) {
    enum class Mail { Idle, Sending, Sent }

    val gender: Gender get() = savingGender ?: Gender.of(account?.gender)
    val needsVerification: Boolean get() = account != null && account.email != null && !account.emailVerified
}

/** The server keeps any text. What the app has no word for counts as not set. */
enum class Gender(
    val wire: String,
    val key: String,
) {
    NotSet("", "settings.account.notSet"),
    Male("male", "settings.account.genderMale"),
    Female("female", "settings.account.genderFemale"),
    Other("other", "settings.account.genderOther"),
    ;

    companion object {
        fun of(wire: String?): Gender = entries.firstOrNull { it.wire == wire } ?: NotSet
    }
}

sealed interface AccountIntent {
    data object Refresh : AccountIntent

    data object SendVerification : AccountIntent

    data class ChooseGender(
        val gender: Gender,
    ) : AccountIntent

    data class ChooseCountry(
        val code: String,
    ) : AccountIntent
}

/** Sign-in and security. The editors have a model of their own, see [ContactEditorViewModel]. */
class AccountViewModel(
    private val accounts: AccountRepository,
    private val auth: AuthRepository,
) : SettingsViewModel<AccountState, AccountIntent>(AccountState()) {
    init {
        accounts.account
            .onEach { loaded ->
                update {
                    // Another address needs a mail of its own.
                    val sameMail = account == null || loaded.value?.email == account.email
                    copy(account = loaded.value, error = loaded.error, mail = if (sameMail) mail else AccountState.Mail.Idle)
                }
            }.launchIn(viewModelScope)
        viewModelScope.launch { accounts.load() }
    }

    override fun onIntent(intent: AccountIntent) {
        when (intent) {
            AccountIntent.Refresh -> refresh()
            AccountIntent.SendVerification -> sendVerification()
            is AccountIntent.ChooseGender -> chooseGender(intent.gender)
            is AccountIntent.ChooseCountry -> chooseCountry(intent.code)
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            update { copy(isRefreshing = true) }
            accounts.load(force = true)
            update { copy(isRefreshing = false) }
        }
    }

    private fun sendVerification() {
        if (state.value.mail != AccountState.Mail.Idle) return
        update { copy(mail = AccountState.Mail.Sending) }
        viewModelScope.launch {
            val isSent = save("verifyBanner.error") { auth.resendVerificationEmail() }
            update { copy(mail = if (isSent) AccountState.Mail.Sent else AccountState.Mail.Idle) }
        }
    }

    private fun chooseGender(gender: Gender) {
        val now = state.value
        if (now.savingGender != null || now.account == null || gender == now.gender) return
        update { copy(savingGender = gender) }
        viewModelScope.launch {
            save("settings.account.actionError") { accounts.setGender(gender.wire) }
            update { copy(savingGender = null) }
        }
    }

    /** The sheet closes at once when it is the country that is already set. */
    private fun chooseCountry(code: String) {
        val now = state.value
        if (now.savingCountry != null) return
        if (code.equals(now.account?.country, ignoreCase = true)) return send(SettingsEffect.CloseEditor)
        update { copy(savingCountry = code) }
        viewModelScope.launch {
            val isSaved = save("settings.account.actionError") { accounts.setCountry(code) }
            update { copy(savingCountry = null) }
            if (isSaved) {
                send(SettingsEffect.Saved)
                send(SettingsEffect.CloseEditor)
            }
        }
    }
}
