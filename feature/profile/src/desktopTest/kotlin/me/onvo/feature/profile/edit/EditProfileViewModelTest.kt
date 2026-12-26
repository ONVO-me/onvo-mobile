package me.onvo.feature.profile.edit

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.people.Author
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.session.SessionState
import me.onvo.feature.profile.edit.EditProfileContract.Effect
import me.onvo.feature.profile.edit.EditProfileContract.Games
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.Target
import me.onvo.feature.profile.edit.EditProfileContract.UsernameCheck
import me.onvo.feature.profile.support.FakeAccount
import me.onvo.feature.profile.support.FakeGames
import me.onvo.feature.profile.support.FakeMembership
import me.onvo.feature.profile.support.FakePeople
import me.onvo.feature.profile.support.FakePreferences
import me.onvo.feature.profile.support.FakeSession
import me.onvo.feature.profile.support.FakeUploads
import me.onvo.feature.profile.support.offline
import me.onvo.feature.profile.support.sampleGame

@OptIn(ExperimentalCoroutinesApi::class)
class EditProfileViewModelTest {
    private val account = FakeAccount(AccountDetails(id = "1", username = "you", displayName = "You", bio = "Hi"))
    private val preferences = FakePreferences()
    private val people = FakePeople()
    private val games = FakeGames()
    private val uploads = FakeUploads()
    private val session = FakeSession(SessionState.Member(Author("1", "you")))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.editor(): EditProfileViewModel =
        EditProfileViewModel(account, preferences, people, games, uploads, FakeMembership(), session).also { advanceUntilIdle() }

    private val EditProfileViewModel.now get() = state.value

    @Test
    fun nothingCanBeSavedUntilSomethingChanged() = runTest {
        val editor = editor()
        assertFalse(editor.now.canSave)
        editor.onIntent(Intent.Bio("Hello"))
        assertTrue(editor.now.canSave)
        editor.onIntent(Intent.Bio("Hi"))
        assertFalse(editor.now.canSave)
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() = runTest {
        account.loadAnswer = offline
        val editor = editor()
        assertNotNull(editor.now.loadError)
        assertNull(editor.now.draft)
        account.loadAnswer = null
        editor.onIntent(Intent.Load)
        advanceUntilIdle()
        assertNull(editor.now.loadError)
        assertEquals("You", editor.now.draft?.displayName)
    }

    @Test
    fun onlyTheFinishedNameIsAskedFor() = runTest {
        val editor = editor()
        for (name in listOf("n", "no", "nor", "nora")) {
            editor.onIntent(Intent.Username(name))
            advanceTimeBy(100)
        }
        assertEquals(UsernameCheck.Checking, editor.now.username)
        assertFalse(editor.now.canSave)
        advanceUntilIdle()
        assertEquals(listOf("nora"), account.checks)
        assertEquals(UsernameCheck.Free, editor.now.username)
        assertTrue(editor.now.canSave)
    }

    @Test
    fun badAndTakenNamesCanNotBeSaved() = runTest {
        account.taken = setOf("nora")
        val editor = editor()
        editor.onIntent(Intent.Username("1"))
        assertEquals(UsernameCheck.Invalid, editor.now.username)
        assertFalse(editor.now.canSave)
        editor.onIntent(Intent.Username(" @nora "))
        advanceUntilIdle()
        assertEquals(UsernameCheck.Taken, editor.now.username)
        assertFalse(editor.now.canSave)
        editor.onIntent(Intent.Username("you"))
        assertEquals(UsernameCheck.None, editor.now.username)
    }

    @Test
    fun aNameNobodyCouldCheckMayStillBeSaved() = runTest {
        account.isOffline = true
        val editor = editor()
        editor.onIntent(Intent.Username("nora"))
        advanceUntilIdle()
        assertEquals(UsernameCheck.Unknown, editor.now.username)
        assertTrue(editor.now.canSave)
    }

    @Test
    fun onlyChangesAreSentAndTheProfileIsReadAgain() = runTest {
        val editor = editor()
        editor.onIntent(Intent.Bio("Hello"))
        editor.onIntent(Intent.Private(true))
        editor.onIntent(Intent.Badge("crown"))
        editor.onIntent(Intent.Save)
        advanceUntilIdle()
        assertEquals(listOf(ProfileUpdate(bio = "Hello")), account.updates)
        assertEquals(0, account.links.size)
        assertEquals(listOf(true), preferences.privacy)
        assertEquals(listOf("crown"), preferences.badges)
        assertEquals(Effect.Saved, editor.effects.first())
        assertEquals(listOf("1"), people.loads)
        assertEquals(1, session.refreshes)
    }

    @Test
    fun aSecondTryOnlySendsTheRest() = runTest {
        account.linksAnswer = offline
        val editor = editor()
        editor.onIntent(Intent.Bio("Hello"))
        editor.onIntent(Intent.AddLink(LinkType.entries.first()))
        val key =
            editor.now.draft
                ?.links
                ?.first()
                ?.key
                .orEmpty()
        editor.onIntent(Intent.ChangeLink(key, LinkType.entries.first().prefix + "you"))
        editor.onIntent(Intent.Save)
        advanceUntilIdle()
        assertEquals(Effect.SaveFailed, editor.effects.first())
        assertTrue(editor.now.saveFailed)
        assertTrue(editor.now.hasChanges)
        assertEquals(listOf("1"), people.loads, "the saved part has to show behind the editor")

        account.linksAnswer = AppResult.Success(Unit)
        editor.onIntent(Intent.Save)
        advanceUntilIdle()
        assertEquals(1, account.updates.size)
        assertEquals(1, account.links.size)
        assertFalse(editor.now.hasChanges)
    }

    @Test
    fun aPictureUploadsAtOnceAndHoldsBackSaving() = runTest {
        val editor = editor()
        editor.onIntent(Intent.Bio("Hello"))
        editor.onIntent(Intent.Use(Target.Cover, ByteArray(3)))
        runCurrent()
        assertEquals(listOf(UploadKind.Header), uploads.kinds)
        uploads.onProgress(0.5f)
        assertEquals(0.5f, editor.now.cover.progress)
        assertFalse(editor.now.canSave)
        uploads.answer.complete(AppResult.Success(UploadedFile(id = "77", mime = "image/webp", url = "h.webp")))
        advanceUntilIdle()
        assertEquals("77", editor.now.draft?.headerUpload)
        assertEquals(ProfileHeader.Image, editor.now.draft?.header)
        assertTrue(editor.now.canSave)
    }

    @Test
    fun aFailedUploadKeepsThePictureBefore() = runTest {
        val editor = editor()
        uploads.answer.complete(AppResult.Success(UploadedFile(id = "7", mime = "image/webp", url = "a.webp")))
        editor.onIntent(Intent.Use(Target.Photo, ByteArray(1)))
        advanceUntilIdle()
        val first = editor.now.photo.bytes
        uploads.answer = CompletableDeferred(offline)
        editor.onIntent(Intent.Use(Target.Photo, ByteArray(2)))
        advanceUntilIdle()
        assertEquals(first, editor.now.photo.bytes)
        assertTrue(editor.now.photo.failed)
        assertEquals(ProfileDraft.Photo.Uploaded("7"), editor.now.draft?.photo)
    }

    @Test
    fun aPhotoThatWasNeverStoredIsJustForgotten() = runTest {
        val editor = editor()
        uploads.answer.complete(AppResult.Success(UploadedFile(id = "7", mime = "image/webp", url = "a.webp")))
        editor.onIntent(Intent.Use(Target.Photo, ByteArray(1)))
        advanceUntilIdle()
        editor.onIntent(Intent.RemovePhoto)
        assertEquals(ProfileDraft.Photo.Kept, editor.now.draft?.photo)
        assertFalse(editor.now.hasPhoto)
    }

    @Test
    fun aCoverPhotoCanNotBeChosenBeforeThereIsOne() = runTest {
        val editor = editor()
        editor.onIntent(Intent.Header(ProfileHeader.Image))
        assertEquals(ProfileHeader.Game, editor.now.draft?.header)
        editor.onIntent(Intent.Header(ProfileHeader.None))
        assertEquals(ProfileHeader.None, editor.now.draft?.header)
    }

    @Test
    fun aPinTakesEffectAtOnceAndComesBackWhenItFails() = runTest {
        games.byCreator["you"] = listOf(sampleGame("a", "you", pinned = true), sampleGame("b", "you"), sampleGame("c", "maya"))
        val editor = editor()
        assertEquals(2, assertIs<Games.Loaded>(editor.now.games).all.size)
        editor.onIntent(Intent.Pin("b"))
        assertEquals("b", assertIs<Games.Loaded>(editor.now.games).pinned?.id)
        advanceUntilIdle()
        assertFalse(editor.now.hasChanges)

        games.pinAnswer = offline
        editor.onIntent(Intent.Pin("a"))
        advanceUntilIdle()
        assertEquals("b", assertIs<Games.Loaded>(editor.now.games).pinned?.id)
        assertEquals(Effect.PinFailed, editor.effects.first())
    }
}
