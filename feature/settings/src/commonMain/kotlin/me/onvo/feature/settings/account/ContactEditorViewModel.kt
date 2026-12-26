package me.onvo.feature.settings.account

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.value
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthRules
import me.onvo.domain.session.SessionStore
import me.onvo.feature.settings.common.OwnerCheck
import me.onvo.feature.settings.common.SettingsEffect
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.words

enum class Contact(
    val key: String,
) {
    Username("settings.account.username"),
    Email("settings.account.email"),
    Phone("settings.account.phone"),
}

@Immutable
data class ContactState(
    /** Null while no editor is open. */
    val contact: Contact? = null,
    val current: String = "",
    val text: String = "",
    val check: Check = Check.None,
    /** Why the text can not be saved. It goes with the next letter. */
    val refusal: Words? = null,
    val isSaving: Boolean = false,
    /** The new mail address counts, and is not confirmed yet. */
    val needsConfirmation: Boolean = false,
    val isSendingLink: Boolean = false,
) {
    /** Whether somebody else has the username. */
    enum class Check { None, Checking, Free, Taken, Failed }

    /** The text the way it would be saved. */
    val typed: String
        get() =
            when (contact) {
                Contact.Email -> text.trim().lowercase()
                else -> text.trim()
            }

    val isUsernameValid: Boolean get() = AuthRules.isUsername(text)

    val canSave: Boolean
        get() =
            when (contact) {
                Contact.Username -> isUsernameValid && text != current && check != Check.Taken
                Contact.Email -> typed.isNotEmpty() && typed != current.lowercase()
                Contact.Phone -> typed.isNotEmpty() && typed != current
                null -> false
            }

    val problem: Words?
        get() =
            when {
                refusal != null -> refusal
                contact != Contact.Username || text == current || text.isEmpty() -> null
                check == Check.Taken -> Words("settings.account.usernameTaken")
                isUsernameValid -> null
                else -> Words("settings.account.usernameInvalid")
            }
}

sealed interface ContactIntent {
    data class Open(
        val contact: Contact,
    ) : ContactIntent

    data class Type(
        val text: String,
    ) : ContactIntent

    data object Save : ContactIntent

    data object SendLink : ContactIntent

    data object Close : ContactIntent
}

/** The sheets for a new username, mail address and phone number. */
class ContactEditorViewModel(
    private val accounts: AccountRepository,
    private val auth: AuthRepository,
    private val session: SessionStore,
    private val owner: OwnerCheck,
) : SettingsViewModel<ContactState, ContactIntent>(ContactState()) {
    private var checking: Job? = null

    override fun onIntent(intent: ContactIntent) {
        when (intent) {
            is ContactIntent.Open -> open(intent.contact)
            is ContactIntent.Type -> type(intent.text)
            ContactIntent.Save -> save()
            ContactIntent.SendLink -> sendLink()
            ContactIntent.Close -> close()
        }
    }

    private fun open(contact: Contact) {
        val account = accounts.account.value.value ?: return
        val current =
            when (contact) {
                Contact.Username -> account.username
                Contact.Email -> account.email
                Contact.Phone -> account.phone
            }.orEmpty()
        update { ContactState(contact, current, current) }
    }

    private fun close() {
        checking?.cancel()
        update { ContactState() }
    }

    private fun type(text: String) {
        val contact = state.value.contact ?: return
        if (state.value.isSaving) return
        // Pasted handles come with an @ and spaces around them.
        val clean = if (contact == Contact.Username) text.trim { it == '@' || it.isWhitespace() } else text
        if (clean == state.value.text) return
        update { copy(text = clean, refusal = null, check = ContactState.Check.None) }
        if (contact == Contact.Username) checkUsername(clean)
    }

    /** The server allows few of these questions, so only a finished and valid name is asked for. */
    private fun checkUsername(name: String) {
        checking?.cancel()
        if (!state.value.isUsernameValid || name == state.value.current) return
        update { copy(check = ContactState.Check.Checking) }
        checking =
            viewModelScope.launch {
                delay(CHECK_PAUSE)
                val check =
                    when (val result = accounts.checkUsername(name)) {
                        is AppResult.Success -> if (result.value) ContactState.Check.Free else ContactState.Check.Taken
                        is AppResult.Failure -> ContactState.Check.Failed
                    }
                update { if (text == name) copy(check = check) else this }
            }
    }

    private fun save() {
        val now = state.value
        if (now.isSaving || !now.canSave) return
        when (now.contact) {
            Contact.Username -> submit(ownerFirst = false) { accounts.setUsername(now.text) }
            Contact.Email ->
                if (AuthRules.isEmail(now.typed)) {
                    submit(ownerFirst = true) { accounts.setEmail(now.typed) }
                } else {
                    update { copy(refusal = Words("settings.account.emailInvalid")) }
                }
            Contact.Phone -> {
                val number = AuthRules.phone(now.typed)
                if (number != null) {
                    submit(ownerFirst = false) { accounts.setPhone(number) }
                } else {
                    update { copy(refusal = Words("settings.security.phoneInvalid")) }
                }
            }
            null -> Unit
        }
    }

    private fun submit(
        ownerFirst: Boolean,
        change: suspend () -> EmptyResult<AppError>,
    ) {
        val contact = state.value.contact ?: return
        checking?.cancel()
        update {
            copy(
                isSaving = true,
                refusal = null,
                check =
                    if (check ==
                        ContactState.Check.Checking
                    ) {
                        ContactState.Check.None
                    } else {
                        check
                    },
            )
        }
        viewModelScope.launch {
            if (ownerFirst && !owner.confirm()) return@launch update { copy(isSaving = false) }
            when (val result = change()) {
                is AppResult.Success -> saved(contact)
                is AppResult.Failure -> update { copy(isSaving = false).refused(contact, result.error) }
            }
        }
    }

    private suspend fun saved(contact: Contact) {
        send(SettingsEffect.Saved)
        if (contact == Contact.Email) {
            // Newer servers send the link by themselves, older ones do not, and the app can not tell.
            // So it promises nothing and leaves the button to the person.
            update { copy(isSaving = false, needsConfirmation = true) }
        } else {
            say(Words("settings.account.fieldSaved", "field" to Words(contact.key)))
            send(SettingsEffect.CloseEditor)
        }
        session.refresh()
    }

    private fun ContactState.refused(
        contact: Contact,
        error: AppError,
    ): ContactState {
        val status = error.status
        val isTaken = status == 409 || error is AppError.Auth.UsernameAlreadyTaken || error is AppError.Auth.EmailAlreadyTaken
        val isInvalid = status == 400 || status == 422
        return when {
            isTaken && contact == Contact.Username -> copy(check = ContactState.Check.Taken)
            isTaken ->
                copy(
                    refusal =
                        Words(
                            if (contact ==
                                Contact.Email
                            ) {
                                "settings.security.emailTaken"
                            } else {
                                "settings.security.phoneTaken"
                            },
                        ),
                )
            isInvalid -> copy(refusal = Words(invalid(contact)))
            else -> copy(refusal = error.words("settings.account.actionError"))
        }
    }

    private fun invalid(contact: Contact) = when (contact) {
        Contact.Username -> "settings.account.usernameInvalid"
        Contact.Email -> "settings.account.emailInvalid"
        Contact.Phone -> "settings.security.phoneInvalid"
    }

    private fun sendLink() {
        if (state.value.isSendingLink) return
        update { copy(isSendingLink = true) }
        viewModelScope.launch {
            val isSent = save("verifyBanner.error") { auth.resendVerificationEmail() }
            update { copy(isSendingLink = false) }
            if (isSent) {
                say(Words("verifyBanner.sent"))
                send(SettingsEffect.CloseEditor)
            }
        }
    }

    private companion object {
        const val CHECK_PAUSE = 500L
    }
}
