package me.onvo.feature.auth.signin

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthRules
import me.onvo.domain.account.CodeFailure
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.PendingLogin
import me.onvo.domain.account.RegistrationFailure
import me.onvo.domain.account.SignInProvider
import me.onvo.feature.auth.recovery.PasswordRecovery
import me.onvo.feature.auth.system.SavedPasswords
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.SignInReason

/**
 * Signing in and creating an account, one question after the other.
 *
 * An answer of the server can take many seconds. Somebody may have gone back to an earlier question
 * by then, so nothing moves a page that is not the one that asked.
 */
class SignInViewModel(
    reason: SignInReason?,
    private val auth: AuthRepository,
    private val memory: SignInMemory,
    private val passwords: SavedPasswords,
    saved: SavedStateHandle = SavedStateHandle(),
    private val clock: Clock = Clock.System,
) : MviViewModel<SignInState, SignInIntent, SignInEffect>(
        SignInState(
            reason = reason,
            ways = auth.providers.toImmutableList(),
            lastWay = memory.lastWay,
            face = memory.face,
        ),
    ) {
    private val now get() = state.value
    private val recovery = PasswordRecovery(auth)
    private val names = UsernameCheck(auth, viewModelScope, clock) { text, status -> nameIs(text, status) }
    private val answers = SavedAnswers(saved)

    /** Of a provider, while its owner looks at the name of the new account. */
    private var pending: PendingLogin? = null
    private var wrongCodes = 0
    private var hasAskedForSaved = false

    init {
        findWaiting()
        answers.restore(now)?.let { old ->
            update { old }
            if (SignInStep.RecoverCode in old.path) recovery.resume(old.recovery.sentTo.orEmpty())
            if (old.step == SignInStep.Code) resume()
        }
        viewModelScope.launch { recovery.state.collect { update { copy(recovery = it) } } }
        viewModelScope.launch { state.collectLatest(answers::keep) }
    }

    override fun onIntent(intent: SignInIntent) {
        if (now.isDone) return
        when (intent) {
            is SignInIntent.Type -> type(intent.step, intent.text)
            is SignInIntent.TypeRecovery -> recovery.type(intent.field, intent.text)
            SignInIntent.Next -> next()
            SignInIntent.Back -> back()
            SignInIntent.Leave -> leave()
            is SignInIntent.Start -> start(intent.provider)
            SignInIntent.StartWithEmail -> startWithEmail()
            SignInIntent.ContinueAsFace -> continueAsFace()
            SignInIntent.ForgetFace -> {
                memory.forgetFace()
                update { copy(face = null) }
            }
            SignInIntent.ForgotPassword -> {
                recovery.start(now.account)
                push(SignInStep.Recover)
            }
            SignInIntent.CreateAccount -> createAccount()
            is SignInIntent.PickIdea -> {
                type(if (now.step == SignInStep.Handle) SignInStep.Handle else SignInStep.Username, intent.username)
            }
            SignInIntent.SkipName -> {
                update { copy(name = "") }
                go(SignInStep.NewPassword)
            }
            SignInIntent.Resend -> resend()
            SignInIntent.StartAgain -> startAgain()
            SignInIntent.UseAnotherEmail -> {
                forget()
                go(SignInStep.Identifier)
            }
            SignInIntent.Resume -> resume()
            SignInIntent.Discard -> forget()
            SignInIntent.KeepHandle -> pending?.let { login -> work { install(login) } }
            SignInIntent.SendRecoveryAgain -> work { if (recovery.send()) send(SignInEffect.MailSent) else send(SignInEffect.Refused) }
            SignInIntent.ChangeRecoveryAccount -> pop()
        }
    }

    // Moving

    private fun next() {
        when (now.step) {
            null -> Unit
            SignInStep.Identifier -> work { continueWithIdentifier() }
            SignInStep.Password -> work { signIn(now.password) }
            SignInStep.Username -> work { continueWithUsername() }
            SignInStep.Name -> if (now.canUseName) go(SignInStep.NewPassword) else refuse(Problem.NameInvalid, SignInStep.Name)
            SignInStep.NewPassword -> work { register() }
            SignInStep.Code -> work { confirm() }
            SignInStep.Recover -> work {
                val isSent = recovery.send()
                // The mail took a while, and the page may be gone.
                if (isSent && now.step == SignInStep.Recover) push(SignInStep.RecoverCode)
                if (!isSent) send(SignInEffect.Refused)
            }
            SignInStep.RecoverCode -> work { replacePassword() }
            SignInStep.Handle -> work { saveHandle() }
        }
    }

    private fun back() {
        when (now.step) {
            null -> leave()
            // The account exists. There is nothing to go back to, and its name is fine.
            SignInStep.Handle -> onIntent(SignInIntent.KeepHandle)
            else -> pop()
        }
    }

    /** Closing the question about the name keeps the name. The account is there already. */
    private fun leave() {
        if (now.step == SignInStep.Handle) onIntent(SignInIntent.KeepHandle) else send(SignInEffect.Leave)
    }

    private fun push(step: SignInStep) = update { copy(path = (path + step).toPersistentList()) }

    private fun pop() = update { copy(path = path.dropLast(1).toPersistentList()) }

    /** Goes back to a question, or forward through the ones before it. */
    private fun go(step: SignInStep) =
        update {
            val order = listOf(SignInStep.Identifier) + SignInStep.registration
            val place = path.indexOf(step)
            val next = if (place >= 0) path.take(place + 1) else order.take(order.indexOf(step) + 1)
            copy(path = next.toPersistentList())
        }

    private fun type(step: SignInStep, text: String) {
        update {
            when (step) {
                SignInStep.Identifier -> copy(identifier = text)
                SignInStep.Password -> copy(password = Secret(text))
                SignInStep.Username -> copy(username = text)
                SignInStep.Name -> copy(name = text)
                SignInStep.NewPassword -> copy(newPassword = Secret(text))
                SignInStep.Code -> copy(code = Secret(digits(text)))
                SignInStep.Handle -> copy(handle = text)
                SignInStep.Recover, SignInStep.RecoverCode -> this
            }
        }
        when {
            step == SignInStep.Username -> names.typed(text)
            step == SignInStep.Handle && text != now.givenHandle -> names.typed(text)
            step == SignInStep.Handle -> update { copy(nameStatus = NameStatus.Unknown) }
            // The last digit sends the code.
            step == SignInStep.Code && now.code.text.length == AuthRules.CODE_LENGTH -> work { confirm() }
        }
    }

    /** Arabic keyboards type their own digits. */
    private fun digits(text: String) =
        text.filter(Char::isDigit).take(AuthRules.CODE_LENGTH).map { it.digitToInt().digitToChar() }.joinToString("")

    private fun nameIs(text: String, status: NameStatus) =
        update {
            val shown = if (step == SignInStep.Handle) handle else username
            when {
                shown != text -> this
                status == NameStatus.Taken -> copy(nameStatus = status, ideas = UsernameIdeas.instead(AuthRules.identifier(text)).toImmutableList())
                else -> copy(nameStatus = status)
            }
        }

    /** One thing at a time. */
    private fun work(step: suspend () -> Unit) {
        if (now.isAtWork || now.isChoosingSaved) return
        viewModelScope.launch { step() }
    }

    private suspend fun <T> busy(ask: suspend () -> T): T {
        update { copy(isBusy = true) }
        try {
            return ask()
        } finally {
            update { copy(isBusy = false) }
        }
    }

    private fun refuse(problem: Problem, at: SignInStep) {
        update { complain(problem, at) }
        send(SignInEffect.Refused)
    }

    private suspend fun finish(way: String, isNew: Boolean = false, keep: Pair<String, Secret>? = null) {
        names.stop()
        update { copy(isDone = true, password = Secret(), newPassword = Secret(), code = Secret()) }
        memory.lastWay = way
        memory.forgetFace()
        keep?.let { (identifier, password) -> passwords.offer(identifier, password.text) }
        send(SignInEffect.Done(isNew))
    }

    // Who it is

    private fun startWithEmail() {
        if (now.isAtWork) return
        push(SignInStep.Identifier)
        offerSaved()
    }

    private fun continueAsFace() {
        val face = now.face ?: return
        val provider = memory.lastProvider
        if (provider != null && provider in now.ways) return start(provider)
        if (now.isAtWork) return
        update { copy(identifier = face.username, path = listOf(SignInStep.Identifier, SignInStep.Password).toPersistentList()) }
        offerSaved()
    }

    /** The password manager gets one chance to do all of it. */
    private fun offerSaved() {
        if (hasAskedForSaved) return
        hasAskedForSaved = true
        update { copy(isChoosingSaved = true) }
        viewModelScope.launch {
            val login = try {
                passwords.ask()
            } finally {
                update { copy(isChoosingSaved = false) }
            }
            if (login == null || now.isAtWork) return@launch
            update {
                copy(identifier = login.identifier, path = listOf(SignInStep.Identifier, SignInStep.Password).toPersistentList())
            }
            signIn(Secret(login.password), isSaved = true)
        }
    }

    private suspend fun continueWithIdentifier() {
        val asked = now.account
        if (asked.isEmpty()) return refuse(Problem.IdentifierMissing, SignInStep.Identifier)
        update { copy(identifier = asked, hasRecovered = false, isUnsure = false).content(SignInStep.Identifier) }
        val origin = now.path
        val answer = busy { auth.exists(asked) }
        if (now.path != origin || now.account != asked) return
        when (answer) {
            is AppResult.Success ->
                when {
                    answer.value -> push(SignInStep.Password)
                    AuthRules.isEmail(asked) -> createAccount()
                    else -> refuse(Problem.UnknownAccount(asked), SignInStep.Identifier)
                }
            is AppResult.Failure ->
                if (answer.error is AppError.Network.RateLimited) {
                    update { copy(isUnsure = true) }
                    push(SignInStep.Password)
                } else {
                    refuse(Problem.of(answer.error), SignInStep.Identifier)
                }
        }
    }

    private suspend fun signIn(password: Secret, isSaved: Boolean = false) {
        if (password.text.isEmpty()) return refuse(Problem.Empty, SignInStep.Password)
        update { content(SignInStep.Password) }
        val identifier = now.account
        when (val answer = busy { auth.signIn(identifier, password.text) }) {
            is AppResult.Success -> finish(SignInMemory.EMAIL, keep = if (isSaved) null else identifier to password)
            is AppResult.Failure -> refuse(Problem.Login(LoginFailure.of(answer.error)), SignInStep.Password)
        }
    }

    // Google, Apple and X

    private fun start(provider: SignInProvider) {
        if (now.isAtWork) return
        update { copy(running = provider) }
        viewModelScope.launch {
            try {
                when (val answer = auth.open(provider)) {
                    is AppResult.Success -> arrived(answer.value)
                    is AppResult.Failure -> ProviderFailure.of(answer.error)?.let { send(SignInEffect.ProviderFailed(it, provider)) }
                }
            } finally {
                update { copy(running = null) }
            }
        }
    }

    private suspend fun arrived(login: PendingLogin) {
        val given = login.newUsername ?: return install(login)
        pending = login
        update { copy(givenHandle = given, handle = given, nameStatus = NameStatus.Unknown, ideas = persistentEmpty) }
        push(SignInStep.Handle)
    }

    private suspend fun install(login: PendingLogin) {
        // The sheet closes in the middle of this, which must not stop the rest.
        val answer = withContext(NonCancellable) { busy { auth.install(login) } }
        when (answer) {
            is AppResult.Success -> {
                pending = null
                finish(login.provider.wire, isNew = login.newUsername != null)
            }
            is AppResult.Failure ->
                if (now.step == SignInStep.Handle) {
                    refuse(Problem.of(answer.error), SignInStep.Handle)
                } else {
                    ProviderFailure.of(answer.error)?.let { send(SignInEffect.ProviderFailed(it, login.provider)) }
                }
        }
    }

    private suspend fun saveHandle() {
        val login = pending ?: return
        val wanted = AuthRules.identifier(now.handle)
        update { copy(handle = wanted) }
        names.stop()
        if (wanted == now.givenHandle) return install(login)
        if (!AuthRules.isUsername(wanted)) return refuse(Problem.UsernameInvalid, SignInStep.Handle)
        when (val answer = busy { auth.chooseUsername(login, wanted) }) {
            is AppResult.Success -> install(login)
            is AppResult.Failure -> {
                val error = answer.error
                val problem = when {
                    error is AppError.Auth.UsernameAlreadyTaken || error is AppError.Network.Conflict -> Problem.UsernameTaken
                    error.status == 400 || error.status == 422 -> Problem.UsernameInvalid
                    else -> Problem.of(error)
                }
                if (problem == Problem.UsernameTaken) takenIs(wanted)
                refuse(problem, SignInStep.Handle)
            }
        }
    }

    // A new account

    private fun createAccount() {
        update { if (username.isBlank()) copy(ideas = UsernameIdeas.first(account, name).toImmutableList()) else this }
        go(SignInStep.Username)
    }

    private fun takenIs(username: String) {
        names.learn(username, isTaken = true)
        update { copy(nameStatus = NameStatus.Taken, ideas = UsernameIdeas.instead(username).toImmutableList()) }
    }

    private suspend fun continueWithUsername() {
        val wanted = AuthRules.identifier(now.username)
        update { copy(username = wanted).content(SignInStep.Username) }
        if (!AuthRules.isUsername(wanted)) return refuse(Problem.UsernameInvalid, SignInStep.Username)
        names.stop()
        val origin = now.path
        val answer = names.isTaken(wanted)?.let { AppResult.success(it) } ?: busy { auth.exists(wanted) }
        if (now.path != origin || now.username != wanted) return
        when (answer) {
            is AppResult.Success ->
                if (answer.value) {
                    takenIs(wanted)
                    refuse(Problem.UsernameTaken, SignInStep.Username)
                } else {
                    names.learn(wanted, isTaken = false)
                    go(SignInStep.Name)
                }
            is AppResult.Failure ->
                // Asked too often. The last step says it anyway.
                if (answer.error is AppError.Network.RateLimited) go(SignInStep.Name) else refuse(Problem.of(answer.error), SignInStep.Username)
        }
    }

    /** Sends the code. The account starts to exist when it is entered. */
    private suspend fun register() {
        val password = now.newPassword
        if (!AuthRules.isNewPassword(password.text)) return refuse(Problem.PasswordShort, SignInStep.NewPassword)
        update { content(SignInStep.NewPassword) }
        val origin = now.path
        val answer = busy {
            auth.startRegistration(now.username, now.account, password.text, AuthRules.name(now.name))
        }
        when (answer) {
            is AppResult.Success -> {
                wrongCodes = 0
                update {
                    copy(
                        registration = answer.value,
                        hasExpired = false,
                        code = Secret(),
                        resendAt = clock.now() + AuthRules.RESEND_SECONDS.seconds,
                    ).content(SignInStep.Code)
                }
                // Otherwise the code waits on the first page.
                if (now.path == origin) go(SignInStep.Code)
            }
            is AppResult.Failure -> if (now.path == origin) place(RegistrationFailure.of(answer.error), SignInStep.NewPassword)
        }
    }

    /** Shows a refusal at the question it is about. */
    private fun place(failure: RegistrationFailure, otherwise: SignInStep) {
        val place = when (failure) {
            RegistrationFailure.UsernameInvalid, RegistrationFailure.UsernameTaken -> SignInStep.Username
            RegistrationFailure.EmailInvalid, RegistrationFailure.EmailTaken -> SignInStep.Identifier
            RegistrationFailure.NameInvalid -> SignInStep.Name
            RegistrationFailure.PasswordInvalid -> SignInStep.NewPassword
            else -> otherwise
        }
        go(place)
        if (failure == RegistrationFailure.UsernameTaken) takenIs(now.username)
        refuse(Problem.of(failure), place)
    }

    // The code

    private suspend fun confirm() {
        val registration = now.registration ?: return
        val code = now.code
        if (now.isExpired(clock.now()) || code.text.length != AuthRules.CODE_LENGTH) return
        update { content(SignInStep.Code) }
        when (val answer = busy { auth.confirmRegistration(registration, code.text) }) {
            is AppResult.Success -> {
                val password = now.newPassword.takeIf { it.text.isNotEmpty() }
                finish(SignInMemory.EMAIL, isNew = true, keep = password?.let { registration.email to it })
            }
            is AppResult.Failure -> codeFailed(CodeFailure.of(answer.error))
        }
    }

    private fun codeFailed(failure: CodeFailure) {
        when (failure) {
            CodeFailure.Wrong -> {
                wrongCodes += 1
                update { copy(code = Secret()) }
                if (wrongCodes >= AuthRules.CODE_ATTEMPTS) expire() else refuse(Problem.CodeWrong, SignInStep.Code)
            }
            CodeFailure.Expired -> expire()
            is CodeFailure.Taken -> {
                forget()
                place(failure.failure, SignInStep.Username)
            }
            CodeFailure.Limited -> refuse(Problem.Limited, SignInStep.Code)
            CodeFailure.Offline -> refuse(Problem.Offline, SignInStep.Code)
            CodeFailure.Other -> refuse(Problem.Unreachable, SignInStep.Code)
        }
    }

    private fun expire() {
        update { copy(hasExpired = true) }
        auth.forgetRegistration()
        send(SignInEffect.Refused)
    }

    /** The same code again, to the same address. It does not get more time. */
    private fun resend() {
        val registration = now.registration ?: return
        if (now.isAtWork || now.isResending || now.isExpired(clock.now()) || now.resendAt > clock.now()) return
        update { copy(isResending = true) }
        viewModelScope.launch {
            val answer = try {
                auth.resendRegistrationCode(registration)
            } finally {
                update { copy(isResending = false) }
            }
            when (answer) {
                is AppResult.Success -> {
                    update { copy(resendAt = clock.now() + AuthRules.RESEND_SECONDS.seconds) }
                    send(SignInEffect.MailSent)
                }
                is AppResult.Failure -> resendFailed(answer.error, registration == now.registration)
            }
        }
    }

    private fun resendFailed(error: AppError, isCurrent: Boolean) {
        if (CodeFailure.of(error) == CodeFailure.Expired) {
            if (isCurrent) expire()
            return
        }
        if (error is AppError.Network.RateLimited) {
            update { copy(resendAt = clock.now() + (error.retryAfter ?: AuthRules.RESEND_SECONDS.seconds)) }
        }
        send(SignInEffect.MailNotSent(Problem.ofMail(error)))
    }

    /**
     * Once more with the same answers. After a restart of the app they are gone, because a password
     * is never stored, and the questions start again.
     */
    private fun startAgain() {
        if (now.newPassword.text.isNotEmpty() && now.username.isNotEmpty()) return work { register() }
        forget()
        createAccount()
    }

    /** Forgets the registration, but not its address. */
    private fun forget() {
        val address = now.registration?.email
        auth.forgetRegistration()
        update {
            copy(registration = null, hasExpired = false, code = Secret(), identifier = identifier.ifEmpty { address.orEmpty() })
        }
    }

    // A registration from before

    private fun findWaiting() {
        val waiting = auth.pendingRegistration() ?: return
        if (waiting.expiresAt > clock.now()) update { copy(registration = waiting) } else auth.forgetRegistration()
    }

    private fun resume() {
        val waiting = now.registration
        if (waiting == null || waiting.expiresAt <= clock.now()) {
            forget()
            return update { copy(path = persistentEmptyPath) }
        }
        wrongCodes = 0
        update {
            copy(identifier = waiting.email, hasExpired = false, code = Secret(), path = listOf(SignInStep.Code).toPersistentList())
                .content(SignInStep.Code)
        }
    }

    // A forgotten password

    private suspend fun replacePassword() {
        val password = Secret(recovery.state.value.password.text)
        if (!recovery.submit()) return send(SignInEffect.Refused)
        val account = recovery.state.value.sentTo ?: now.account
        update { copy(identifier = account, password = Secret(), isUnsure = false).content(SignInStep.Password) }
        when (val answer = busy { auth.signIn(account, password.text) }) {
            is AppResult.Success -> finish(SignInMemory.EMAIL, keep = account to password)
            // It is a new password in any case. The next try is by hand.
            is AppResult.Failure -> update {
                copy(hasRecovered = true, path = listOf(SignInStep.Identifier, SignInStep.Password).toPersistentList())
            }
        }
    }

    private companion object {
        val persistentEmpty = emptyList<String>().toPersistentList()
        val persistentEmptyPath = emptyList<SignInStep>().toPersistentList()
    }
}
