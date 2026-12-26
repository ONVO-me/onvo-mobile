package me.onvo.feature.auth.recovery

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.error.field
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthRules
import me.onvo.domain.account.RecoveryCode
import me.onvo.domain.account.ResetProof
import me.onvo.feature.auth.signin.Complaint
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.Secret

enum class RecoveryField { Identifier, Code, Password, Confirmation }

data class RecoveryState(
    val identifier: String = "",
    /** Without the gap that the field shows. */
    val code: Secret = Secret(),
    val password: Secret = Secret(),
    val confirmation: Secret = Secret(),
    val isBusy: Boolean = false,
    /**
     * Whom the code was sent to. It cannot be edited afterwards: a code used with another
     * identifier is lost.
     */
    val sentTo: String? = null,
    /** The link was used before, is too old, or is none. */
    val isLinkDead: Boolean = false,
    val isDone: Boolean = false,
    private val complaints: Map<RecoveryField, Complaint> = emptyMap(),
) {
    /** What to say under a field. Null once its text has changed. */
    fun problem(field: RecoveryField): Problem? = complaints[field]?.takeIf { it.about == text(field) }?.problem

    /** The code did not work, or a new one could not be sent. Another mail is the way on. */
    val needsNewCode: Boolean get() = problem(RecoveryField.Code).let { it != null && it != Problem.CodeIncomplete }

    internal fun text(field: RecoveryField): String =
        when (field) {
            RecoveryField.Identifier -> identifier
            RecoveryField.Code -> code.text
            RecoveryField.Password -> password.text
            RecoveryField.Confirmation -> confirmation.text
        }

    internal fun complain(problem: Problem, at: RecoveryField) = copy(complaints = complaints + (at to Complaint(problem, text(at))))

    internal fun content() = copy(complaints = emptyMap())

    internal fun cleared() = content().copy(code = Secret(), password = Secret(), confirmation = Secret())
}

/**
 * A new password with the code or the link from a mail. The server never says whether an account
 * exists, and neither does this.
 *
 * @param token from the address of a link. Then there is no code to type.
 */
class PasswordRecovery(
    private val auth: AuthRepository,
    private val token: String? = null,
) {
    private val current = MutableStateFlow(RecoveryState(isLinkDead = token != null && token.length !in TOKEN_LENGTH))
    val state: StateFlow<RecoveryState> = current.asStateFlow()

    fun start(identifier: String) = current.update { it.cleared().copy(identifier = identifier, isDone = false) }

    /** After the app was closed while somebody looked for the mail. */
    fun resume(sentTo: String) = current.update { it.cleared().copy(identifier = sentTo, sentTo = sentTo) }

    fun type(field: RecoveryField, text: String) =
        current.update {
            when (field) {
                RecoveryField.Identifier -> it.copy(identifier = text)
                RecoveryField.Code -> it.copy(code = Secret(RecoveryCode.clean(text)))
                RecoveryField.Password -> it.copy(password = Secret(text))
                RecoveryField.Confirmation -> it.copy(confirmation = Secret(text))
            }
        }

    /** Asks for a mail. True when the code can be entered. */
    suspend fun send(): Boolean {
        if (current.value.isBusy) return false
        val account = AuthRules.identifier(current.value.identifier)
        if (account.isEmpty()) {
            current.update { it.complain(Problem.IdentifierMissing, RecoveryField.Identifier) }
            return false
        }
        current.update { it.copy(identifier = account) }
        return when (val answer = busy { auth.requestPasswordReset(account) }) {
            is AppResult.Success -> {
                current.update { it.content().copy(sentTo = account, code = Secret()) }
                true
            }
            is AppResult.Failure -> {
                val problem = Problem.ofMail(answer.error)
                // The same request can come from the page with the code.
                current.update { it.complain(problem, RecoveryField.Identifier).complain(problem, RecoveryField.Code) }
                false
            }
        }
    }

    /** True when the new password counts. Every session of the account is over then. */
    suspend fun submit(): Boolean {
        val asked = current.value
        if (asked.isBusy || !check(asked)) return false
        current.update { it.content() }
        val proof = token?.let(ResetProof::Token) ?: ResetProof.Code(asked.code.text, asked.sentTo)
        return when (val answer = busy { auth.resetPassword(proof, asked.password.text) }) {
            is AppResult.Success -> {
                current.update { it.cleared().copy(isDone = true) }
                true
            }
            is AppResult.Failure -> {
                refuse(answer.error)
                false
            }
        }
    }

    private fun check(asked: RecoveryState): Boolean {
        val isCodeMissing = token == null && asked.code.text.length < RecoveryCode.LENGTH
        val isShort = !AuthRules.isNewPassword(asked.password.text)
        val isDifferent = !isShort && asked.password != asked.confirmation
        current.update { old ->
            var new = old
            if (isCodeMissing) new = new.complain(Problem.CodeIncomplete, RecoveryField.Code)
            if (isShort) new = new.complain(Problem.PasswordShort, RecoveryField.Password)
            if (isDifferent) new = new.complain(Problem.PasswordsDiffer, RecoveryField.Confirmation)
            new
        }
        return !isCodeMissing && !isShort && !isDifferent
    }

    private fun refuse(error: AppError) =
        current.update {
            when {
                error.status == 401 && token != null -> it.copy(isLinkDead = true)
                error.status == 401 -> it.complain(Problem.CodeWrong, RecoveryField.Code)
                error.field == "new_password" -> it.complain(Problem.PasswordShort, RecoveryField.Password)
                error is AppError.Network.RateLimited || error.isOffline -> it.complain(Problem.of(error), RecoveryField.Confirmation)
                else -> it.complain(Problem.Refused, RecoveryField.Confirmation)
            }
        }

    private suspend fun <T> busy(work: suspend () -> T): T {
        current.update { it.copy(isBusy = true) }
        try {
            return work()
        } finally {
            current.update { it.copy(isBusy = false) }
        }
    }

    private companion object {
        val TOKEN_LENGTH = 32..128
    }
}
