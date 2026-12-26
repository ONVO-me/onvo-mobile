package me.onvo.feature.settings

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.agents.AgentAccess
import me.onvo.feature.settings.account.AccountIntent
import me.onvo.feature.settings.account.AccountState
import me.onvo.feature.settings.account.AccountViewModel
import me.onvo.feature.settings.account.Contact
import me.onvo.feature.settings.account.ContactEditorViewModel
import me.onvo.feature.settings.account.ContactIntent
import me.onvo.feature.settings.account.ContactState.Check
import me.onvo.feature.settings.account.Gender
import me.onvo.feature.settings.account.PasswordIntent
import me.onvo.feature.settings.account.PasswordState.Field
import me.onvo.feature.settings.account.PasswordViewModel
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.OwnerCheck
import me.onvo.feature.settings.common.SettingsEffect

@OptIn(ExperimentalCoroutinesApi::class)
class AccountTest {
    private val dispatcher = StandardTestDispatcher()
    private val accounts = FakeAccount()
    private val auth = FakeAuth()
    private val session = FakeSession()
    private var isOwner = true
    private val owner = OwnerCheck { isOwner }

    @BeforeTest fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest fun stop() = Dispatchers.resetMain()

    private fun editor() = ContactEditorViewModel(accounts, auth, session, owner)

    private fun password(vararg agents: AgentAccess) = PasswordViewModel(accounts, session, FakeAgents(*agents), owner, FixedClock())

    // Username

    @Test
    fun aHandleIsCleanedAndAskedForAfterAPause() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Username))
        model.onIntent(ContactIntent.Type(" @mira_"))
        assertEquals("mira_", model.state.value.text)
        assertEquals(Check.Checking, model.state.value.check)
        advanceTimeBy(300)
        model.onIntent(ContactIntent.Type("mira_plays"))
        advanceTimeBy(501)
        runCurrent()
        assertEquals(listOf("check mira_plays"), accounts.calls)
        assertEquals(Check.Free, model.state.value.check)
    }

    @Test
    fun invalidAndUnchangedNamesAreNotAskedFor() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Username))
        assertFalse(model.state.value.canSave)
        for (name in listOf("a", "123", "two words", "ميرا", "mira")) model.onIntent(ContactIntent.Type(name))
        advanceTimeBy(2_000)
        assertEquals(emptyList(), accounts.calls)
        model.onIntent(ContactIntent.Type("1"))
        assertEquals(
            "settings.account.usernameInvalid",
            model.state.value.problem
                ?.key,
        )
    }

    @Test
    fun aNameThatWasTakenInTheMeantimeSaysSo() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Username))
        model.onIntent(ContactIntent.Type("onvo"))
        accounts.answer = AppResult.Failure(AppError.Auth.UsernameAlreadyTaken())
        model.onIntent(ContactIntent.Save)
        runCurrent()
        assertEquals(
            "settings.account.usernameTaken",
            model.state.value.problem
                ?.key,
        )
        assertFalse(model.state.value.canSave)
        assertFalse(model.state.value.isSaving)
    }

    @Test
    fun aSavedNameClosesTheSheet() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Username))
        model.onIntent(ContactIntent.Type("moss"))
        model.onIntent(ContactIntent.Save)
        runCurrent()
        assertIs<SettingsEffect.Saved>(model.effects.first())
        assertIs<SettingsEffect.Say>(model.effects.first())
        assertEquals(SettingsEffect.CloseEditor, model.effects.first())
        assertEquals(
            "moss",
            accounts.account.value.value
                ?.username,
        )
        assertEquals(1, session.refreshes)
    }

    // Mail and phone

    @Test
    fun aNewMailAddressNeedsTheOwner() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Email))
        model.onIntent(ContactIntent.Type(" New@Example.com "))
        isOwner = false
        model.onIntent(ContactIntent.Save)
        runCurrent()
        assertEquals(emptyList(), accounts.calls)
        assertFalse(model.state.value.isSaving)
        isOwner = true
        model.onIntent(ContactIntent.Save)
        runCurrent()
        assertEquals(listOf("email new@example.com"), accounts.calls)
        assertTrue(model.state.value.needsConfirmation)
        model.onIntent(ContactIntent.SendLink)
        runCurrent()
        assertEquals(listOf("mail"), auth.calls)
    }

    @Test
    fun mailProblemsStandBelowTheField() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Email))
        model.onIntent(ContactIntent.Type("mira@nowhere"))
        model.onIntent(ContactIntent.Save)
        assertEquals(
            "settings.account.emailInvalid",
            model.state.value.problem
                ?.key,
        )
        for ((answer, key) in listOf(
            AppResult.Failure(AppError.Network.Conflict()) to "settings.security.emailTaken",
            refused(422) to "settings.account.emailInvalid",
            offline to "settings.save.offline",
            refused(500) to "settings.account.actionError",
        )) {
            accounts.answer = answer
            model.onIntent(ContactIntent.Type("a${key.length}@example.com"))
            assertNull(model.state.value.problem)
            model.onIntent(ContactIntent.Save)
            runCurrent()
            assertEquals(
                key,
                model.state.value.problem
                    ?.key,
            )
        }
    }

    @Test
    fun aPhoneNumberLosesItsSpaces() = runTest(dispatcher) {
        val model = editor()
        model.onIntent(ContactIntent.Open(Contact.Phone))
        model.onIntent(ContactIntent.Type("12"))
        model.onIntent(ContactIntent.Save)
        assertEquals(
            "settings.security.phoneInvalid",
            model.state.value.problem
                ?.key,
        )
        model.onIntent(ContactIntent.Type("+966 50 000 0000"))
        model.onIntent(ContactIntent.Save)
        runCurrent()
        assertEquals(listOf("phone +966500000000"), accounts.calls)
    }

    // Password

    private fun PasswordViewModel.fill(
        current: String,
        new: String,
        repeated: String,
    ) {
        onIntent(PasswordIntent.Open)
        onIntent(PasswordIntent.Type(Field.Current, current))
        onIntent(PasswordIntent.Type(Field.New, new))
        onIntent(PasswordIntent.Type(Field.Repeated, repeated))
        onIntent(PasswordIntent.Save)
    }

    @Test
    fun passwordsAreCheckedBeforeTheyAreSent() = runTest(dispatcher) {
        val model = password()
        model.fill("old", "short", "short")
        assertEquals(
            "settings.password.errorLength",
            model.state.value
                .problem(Field.New)
                ?.key,
        )
        model.onIntent(PasswordIntent.Type(Field.New, "long enough"))
        assertNull(model.state.value.problem)
        model.onIntent(PasswordIntent.Save)
        assertEquals(
            "settings.password.errorMatch",
            model.state.value
                .problem(Field.Repeated)
                ?.key,
        )
        assertEquals(emptyList(), accounts.calls)
    }

    @Test
    fun aWrongPasswordStandsAtItsField() = runTest(dispatcher) {
        accounts.answer = AppResult.Failure(AppError.Auth.InvalidCredentials())
        val model = password()
        model.fill("wrong", "long enough", "long enough")
        runCurrent()
        assertEquals(
            "settings.password.errorWrong",
            model.state.value
                .problem(Field.Current)
                ?.key,
        )
        assertFalse(model.state.value.isDone)
    }

    @Test
    fun aNewPasswordIsForgottenAndTellsAboutAgents() = runTest(dispatcher) {
        val model = password(AgentAccess("a1", "Claude"))
        model.fill("old", "long enough", "long enough")
        runCurrent()
        val state = model.state.value
        assertTrue(state.isDone && state.hasAgents)
        assertEquals("", state.current + state.new + state.repeated)
        assertFalse("long enough" in state.toString())
    }

    // The page

    @Test
    fun aGenderShowsAtOnceAndFallsBack() = runTest(dispatcher) {
        val model = AccountViewModel(accounts, auth)
        runCurrent()
        accounts.gate = CompletableDeferred()
        accounts.answer = refused(500)
        model.onIntent(AccountIntent.ChooseGender(Gender.Female))
        runCurrent()
        assertEquals(Gender.Female, model.state.value.gender)
        accounts.gate?.complete(Unit)
        runCurrent()
        assertEquals(Gender.NotSet, model.state.value.gender)
        assertEquals(SettingsEffect.Tone.Failure, assertIs<SettingsEffect.Say>(model.effects.first()).tone)
    }

    @Test
    fun anUnknownGenderCountsAsNotSet() = assertEquals(Gender.NotSet, Gender.of("something else"))

    @Test
    fun anotherAddressMayAskForAnotherMail() = runTest(dispatcher) {
        accounts.account.value = LoadState.Loaded(AccountDetails("u1", email = "a@example.com"))
        val model = AccountViewModel(accounts, auth)
        runCurrent()
        assertTrue(model.state.value.needsVerification)
        model.onIntent(AccountIntent.SendVerification)
        runCurrent()
        assertEquals(AccountState.Mail.Sent, model.state.value.mail)
        accounts.account.value = LoadState.Loaded(AccountDetails("u1", email = "b@example.com"))
        runCurrent()
        assertEquals(AccountState.Mail.Idle, model.state.value.mail)
    }

    @Test
    fun theOwnCountryOnlyClosesTheSheet() = runTest(dispatcher) {
        val model = AccountViewModel(accounts, auth)
        runCurrent()
        model.onIntent(AccountIntent.ChooseCountry("SA"))
        assertEquals(SettingsEffect.CloseEditor, model.effects.first())
        assertFalse(accounts.calls.any { it.startsWith("country") })
        model.onIntent(AccountIntent.ChooseCountry("JO"))
        runCurrent()
        assertEquals(
            "JO",
            model.state.value.account
                ?.country,
        )
    }

    // Leaving

    @Test
    fun signingOutEndsTheGameAndSaysWhenNobodyHeard() = runTest(dispatcher) {
        val play = FakePlay(room = "r1")
        val said = mutableListOf<String>()
        val exit = AccountExit(auth, accounts, play, owner, this)
        assertTrue(exit.isInRoom)
        exit.signOut { said += it.words.key }
        assertEquals(AccountExit.Step.SigningOut, exit.running.value)
        runCurrent()
        assertTrue(play.isClosed)
        assertEquals(emptyList(), said)
        auth.signOutAnswer = AppResult.Success(false)
        exit.signOut(everywhere = true) { said += it.words.key }
        runCurrent()
        assertEquals(listOf("auth.unheard.everywhere"), said)
        assertNull(exit.running.value)
    }

    @Test
    fun closingAnAccountNeedsTheOwnerAndTheServer() = runTest(dispatcher) {
        val play = FakePlay()
        val said = mutableListOf<String>()
        val exit = AccountExit(auth, accounts, play, owner, this)
        isOwner = false
        exit.close(AccountClosing.Delete) { said += it.words.key }
        runCurrent()
        assertEquals(emptyList(), accounts.calls)
        isOwner = true
        accounts.answer = offline
        exit.close(AccountClosing.Delete) { said += it.words.key }
        runCurrent()
        assertFalse(play.isClosed)
        accounts.answer = done
        exit.close(AccountClosing.Deactivate) { said += it.words.key }
        runCurrent()
        assertTrue(play.isClosed)
        assertEquals(listOf("settings.save.offline", "settings.close.deactivated"), said)
    }
}
