package me.onvo.feature.settings.account

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRules
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.feature.settings.common.OwnerCheck
import me.onvo.feature.settings.common.SettingsEffect
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.words

@Immutable
data class PasswordState(
    val isOpen: Boolean = false,
    /** The password manager files the new password under this name. */
    val username: String = "",
    /** Where a reset code would go. */
    val email: String? = null,
    val current: String = "",
    val new: String = "",
    val repeated: String = "",
    val problem: Problem? = null,
    val isSaving: Boolean = false,
    val isDone: Boolean = false,
    /** Agents have keys of their own, which a new password does not end. */
    val hasAgents: Boolean = false,
) {
    /** The field that is wrong, and why. */
    @Immutable
    data class Problem(
        val field: Field,
        val words: Words,
    )

    enum class Field { Current, New, Repeated }

    val canSave: Boolean get() = current.isNotEmpty() && new.isNotEmpty() && repeated.isNotEmpty()

    fun problem(field: Field): Words? = problem?.takeIf { it.field == field }?.words

    /** The passwords stay out of every log. */
    override fun toString(): String = "PasswordState(isSaving=$isSaving, isDone=$isDone)"
}

sealed interface PasswordIntent {
    data object Open : PasswordIntent

    class Type(
        val field: PasswordState.Field,
        val text: String,
    ) : PasswordIntent

    data object Save : PasswordIntent

    data object Close : PasswordIntent
}

class PasswordViewModel(
    private val accounts: AccountRepository,
    private val session: SessionStore,
    private val agents: AgentsRepository,
    private val owner: OwnerCheck,
    private val clock: Clock,
) : SettingsViewModel<PasswordState, PasswordIntent>(PasswordState()) {
    override fun onIntent(intent: PasswordIntent) {
        when (intent) {
            PasswordIntent.Open -> open()
            is PasswordIntent.Type -> type(intent.field, intent.text)
            PasswordIntent.Save -> save()
            PasswordIntent.Close -> update { PasswordState() }
        }
    }

    private fun open() {
        val account = accounts.account.value.value
        update { PasswordState(isOpen = true, username = account?.username ?: account?.email.orEmpty(), email = account?.email) }
        viewModelScope.launch {
            if (account == null) {
                accounts.load()
                update {
                    copy(
                        email =
                            accounts.account.value.value
                                ?.email,
                    )
                }
            }
            if (agents.connections.value.value == null) agents.load()
        }
    }

    private fun type(
        field: PasswordState.Field,
        text: String,
    ) {
        if (state.value.isSaving) return
        update {
            when (field) {
                PasswordState.Field.Current -> copy(current = text)
                PasswordState.Field.New -> copy(new = text)
                PasswordState.Field.Repeated -> copy(repeated = text)
            }.copy(problem = null)
        }
    }

    private fun save() {
        val now = state.value
        if (now.isSaving || !now.canSave) return
        if (!AuthRules.isNewPassword(now.new)) return fail(PasswordState.Field.New, Words("settings.password.errorLength"))
        if (now.new != now.repeated) return fail(PasswordState.Field.Repeated, Words("settings.password.errorMatch"))
        update { copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            if (!owner.confirm()) return@launch update { copy(isSaving = false) }
            when (val result = accounts.changePassword(now.current, now.new)) {
                is AppResult.Success -> {
                    val connected =
                        agents.connections.value.value
                            .orEmpty()
                            .any { it.isConnected(clock.now()) }
                    update { PasswordState(isOpen = true, email = email, isDone = true, hasAgents = connected) }
                    send(SettingsEffect.Saved)
                    session.refresh()
                }
                is AppResult.Failure -> {
                    update { copy(isSaving = false) }
                    refuse(result.error)
                }
            }
        }
    }

    private fun refuse(error: AppError) {
        // This 401 is about the password. The session goes on.
        if (error is AppError.Auth.InvalidCredentials || error.status == 401) {
            fail(PasswordState.Field.Current, Words("settings.password.errorWrong"))
        } else {
            error.words("settings.password.error")?.let { fail(PasswordState.Field.Repeated, it) }
        }
    }

    private fun fail(
        field: PasswordState.Field,
        words: Words,
    ) = update { copy(problem = PasswordState.Problem(field, words)) }
}
