package me.onvo.feature.projects

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.play.PlayStage
import me.onvo.feature.projects.project.EditorKind
import me.onvo.feature.projects.project.ProjectEffect
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectModels
import me.onvo.feature.projects.project.ProjectPlace
import me.onvo.feature.projects.project.ProjectServices
import me.onvo.feature.projects.project.ProjectSheet
import me.onvo.feature.projects.project.ProjectState
import me.onvo.feature.projects.project.ProjectViewModel
import me.onvo.feature.projects.release.Audience
import me.onvo.feature.projects.release.Release
import me.onvo.navigation.AppLink
import me.onvo.navigation.GameFocus
import me.onvo.navigation.Route

/** What the page does with taps: sheets, editors, releases and the ways out. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModelTest {
    private val server = ProjectServer()
    private val main = StandardTestDispatcher()
    private val isOnline = MutableStateFlow(true)
    private val effects = mutableListOf<ProjectEffect>()

    @BeforeTest
    fun start() = Dispatchers.setMain(main)

    @AfterTest
    fun end() = Dispatchers.resetMain()

    private fun TestScope.open(target: Route.Project = Route.Project(GAME)): ProjectViewModel {
        val board = ProjectBoard(server, MemoryEdits(), backgroundScope, { "7" }, { NOW })
        val services =
            ProjectServices(
                board = board,
                builds = server,
                card = { AppResult.Failure(AppError.Network.NoConnection()) },
                agents = { AppResult.Success(emptyList()) },
                upload = { _, _ -> AppResult.Success("file") },
                untitled = { "Untitled game" },
                now = { NOW },
            )
        val model =
            ProjectViewModel(target, ProjectModels(services, backgroundScope), board, isOnline, MutableStateFlow(PlayStage.None)) {
                "https://onvo.test/$it"
            }
        backgroundScope.launch { model.effects.collect(effects::add) }
        runCurrent()
        return model
    }

    private fun TestScope.tell(
        model: ProjectViewModel,
        vararg intents: ProjectIntent,
    ): ProjectState {
        for (intent in intents) {
            model.onIntent(intent)
            runCurrent()
        }
        return model.state.value
    }

    private fun rename(title: String) = ProjectIntent.Change { it.with(ListingLanguage.English, it.english.copy(title = title)) }

    private fun editor(kind: EditorKind) = ProjectIntent.Open(ProjectSheet.Editor(kind))

    @Test
    fun aLinkToAPartScrollsThereAfterThePageIsOpen() = runTest(main) {
        open(Route.Project(GAME, AppLink.ProjectSection.Builds))
        assertTrue(effects.isEmpty())
        advanceTimeBy(500)
        assertEquals(listOf<ProjectEffect>(ProjectEffect.ScrollTo(ProjectPlace.Builds)), effects)
    }

    @Test
    fun aLinkToAVersionOpensIt() = runTest(main) {
        val model = open(Route.Project(GAME, version = 1))
        advanceTimeBy(500)
        assertEquals(
            listOf<ProjectSheet>(ProjectSheet.Version(1)),
            model.state.value.sheets
                .toList(),
        )
        assertEquals(1, assertNotNull(model.state.value.version).build?.version)
    }

    @Test
    fun anEditorWithoutChangesClosesAtOnce() = runTest(main) {
        val model = open()
        assertTrue(tell(model, editor(EditorKind.Players), ProjectIntent.CloseSheet).sheets.isEmpty())
    }

    @Test
    fun leavingAnEditorWithChangesAsksAndCanTakeThemBack() = runTest(main) {
        val model = open()
        val asking = tell(model, editor(EditorKind.Details), rename("Late Shift"), ProjectIntent.CloseSheet)
        assertEquals(true, asking.editor?.isAsking)
        val back = tell(model, ProjectIntent.KeepEditing)
        assertEquals("Late Shift", back.form?.english?.title)
        assertFalse(assertNotNull(back.editor).isAsking)
        val gone = tell(model, ProjectIntent.CloseSheet, ProjectIntent.KeepEditing, ProjectIntent.Discard(inEditor = true))
        assertTrue(gone.sheets.isEmpty())
        assertEquals("Night Shift", gone.form?.english?.title)
        assertFalse(gone.model.hasEdits)
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun savingClosesTheEditor() = runTest(main) {
        val model = open()
        val saved = tell(model, editor(EditorKind.Details), rename("Late Shift"), ProjectIntent.SaveEditor)
        assertTrue(saved.sheets.isEmpty())
        assertEquals("Late Shift", server.listing.title)
        assertTrue(ProjectEffect.Feel(isGood = true) in effects)
    }

    @Test
    fun aFailedSaveStaysInTheEditor() = runTest(main) {
        val model = open()
        server.next("update", 500)
        val state = tell(model, editor(EditorKind.Details), rename("Late Shift"), ProjectIntent.SaveEditor)
        assertEquals(ProjectFailure.Server, state.editor?.failure)
        assertEquals("Late Shift", state.form?.english?.title)
    }

    @Test
    fun aMissingNameShowsItsLanguageBeforeAnythingIsSent() = runTest(main) {
        val model = open()
        val describe = ProjectIntent.Change { it.with(ListingLanguage.Arabic, it.arabic.copy(description = "وصف")) }
        val state = tell(model, editor(EditorKind.Details), describe, ProjectIntent.SaveEditor)
        assertEquals(ListingLanguage.Arabic, state.editor?.language)
        assertEquals(true, state.editor?.showsProblems)
        assertTrue(server.writes.isEmpty())
    }

    @Test
    fun aConflictTakesThePlaceOfTheEditorAndMineCanWin() = runTest(main) {
        val model = open()
        tell(model, editor(EditorKind.Details), rename("Mine"))
        server.edit { it.copy(description = "Theirs") }
        val conflict = tell(model, ProjectIntent.SaveEditor)
        assertEquals(listOf<ProjectSheet>(ProjectSheet.Conflict), conflict.sheets.toList())
        // It cannot be swiped away.
        assertEquals(1, tell(model, ProjectIntent.CloseSheet).sheets.size)
        assertTrue(tell(model, ProjectIntent.KeepMine).sheets.isEmpty())
        assertEquals("Mine" to "Theirs", server.listing.title to server.listing.description)
    }

    @Test
    fun theFirstReleaseIsCelebratedAndTheSecondOneIsNot() = runTest(main) {
        val model = open()
        tell(model, ProjectIntent.Review(), ProjectIntent.OpenRelease(Release.Publish(1)))
        val first = tell(model, ProjectIntent.RunRelease)
        assertEquals(listOf<ProjectSheet>(ProjectSheet.Celebration(1)), first.sheets.toList())
        tell(model, ProjectIntent.CloseSheet)
        server.add()
        tell(model, ProjectIntent.Refresh, ProjectIntent.Review(2), ProjectIntent.OpenRelease(Release.Publish(2)))
        val second = tell(model, ProjectIntent.RunRelease)
        assertTrue(second.sheets.isEmpty())
        assertEquals(2, server.live)
    }

    @Test
    fun replacingALiveVersionCountsThePlayersFirst() = runTest(main) {
        server.live = 1
        server.add()
        val model = open()
        val state = tell(model, ProjectIntent.OpenRelease(Release.Publish(2)))
        assertIs<Audience.Known>(assertNotNull(state.release).audience)
        tell(model, ProjectIntent.RestartPlayers(restarts = true), ProjectIntent.RunRelease)
        assertTrue(server.writes.any { it.startsWith("publish 2 for 1") })
    }

    @Test
    fun aRefusedReleaseStaysOpenAndSaysWhy() = runTest(main) {
        val model = open()
        server.next("link", 500)
        server.next("project", 500)
        val state = tell(model, ProjectIntent.OpenRelease(Release.Link), ProjectIntent.RunRelease)
        assertNotNull(state.release?.failure)
        assertEquals(false, state.release?.isRunning)
    }

    @Test
    fun aReviewIssueLeadsToItsEditor() = runTest(main) {
        val model = open()
        assertEquals(EditorKind.Artwork, tell(model, ProjectIntent.Repair(GameReview.Issue("cover"))).editor?.kind)
        val text = tell(model, ProjectIntent.Repair(GameReview.Issue("ar.description"))).editor
        assertEquals(EditorKind.Details to ListingLanguage.Arabic, text?.kind to text?.language)
    }

    @Test
    fun aPrivateVersionPlaysAloneAndAPublicOneOpensItsPage() = runTest(main) {
        val model = open()
        tell(model, ProjectIntent.Preview)
        server.live = 1
        tell(model, ProjectIntent.Refresh, ProjectIntent.Preview, ProjectIntent.OpenStore(GameFocus.Ratings))
        val ways = effects.filter { it is ProjectEffect.PlayPrivate || it is ProjectEffect.OpenGame }
        assertEquals(
            listOf(ProjectEffect.PlayPrivate(GAME, 1), ProjectEffect.OpenGame(GAME), ProjectEffect.OpenGame(GAME, GameFocus.Ratings)),
            ways,
        )
    }

    @Test
    fun anImportSavesTheEditsFirst() = runTest(main) {
        val model = open()
        tell(model, rename("Late Shift"), ProjectIntent.AddFiles)
        assertEquals("Late Shift", server.listing.title)
        assertTrue(ProjectEffect.AddFiles(GAME) in effects)
    }

    @Test
    fun theAddressOfThePlayLinkIsReady() = runTest(main) {
        val model = open()
        assertNull(model.state.value.linkUrl)
        val state = tell(model, ProjectIntent.OpenRelease(Release.Link), ProjectIntent.RunRelease)
        assertEquals("https://onvo.test/link_" + "a".repeat(40), state.linkUrl)
        tell(model, ProjectIntent.CopyLink)
        assertIs<ProjectEffect.Copy>(effects.last())
    }

    @Test
    fun picturesMoveAndOneChangeCanBeTakenBack() = runTest(main) {
        val model = open()
        val added = tell(model, editor(EditorKind.Artwork), ProjectIntent.AddPictures { listOf(byteArrayOf(1), byteArrayOf(2)) })
        val art = assertNotNull(added.model.edits).artwork
        assertEquals(3, art.size)
        val moved = tell(model, ProjectIntent.MovePicture(art.last().key, 0))
        assertEquals(
            art.last().key,
            moved.model.edits
                ?.artwork
                ?.first()
                ?.key,
        )
        val back = tell(model, ProjectIntent.UndoPictures)
        assertEquals(art, back.model.edits?.artwork)
        assertNull(back.editor?.undo)
    }

    @Test
    fun tooManyPicturesAreRefusedTogether() = runTest(main) {
        val model = open()
        val state = tell(model, editor(EditorKind.Artwork), ProjectIntent.AddPictures { List(8) { byteArrayOf(1) } })
        assertEquals("studio.art.error.count", state.editor?.problem)
        assertEquals(
            1,
            state.model.edits
                ?.artwork
                ?.size,
        )
    }

    @Test
    fun nothingIsWrittenWithoutAConnection() = runTest(main) {
        val model = open()
        isOnline.value = false
        val state = tell(model, ProjectIntent.OpenRelease(Release.Link), ProjectIntent.RunRelease)
        assertFalse(state.canWrite)
        assertTrue(server.writes.isEmpty())
    }

    private companion object {
        val NOW = Instant.parse("2026-12-25T09:00:00Z")
    }
}
