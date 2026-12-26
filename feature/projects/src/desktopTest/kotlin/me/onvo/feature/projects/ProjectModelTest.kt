package me.onvo.feature.projects

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.build.GameImage
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectBoardState
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.build.pickedArtwork
import me.onvo.domain.games.GameManifest
import me.onvo.feature.projects.project.ProjectModel
import me.onvo.feature.projects.project.ProjectModelState
import me.onvo.feature.projects.project.ProjectModels
import me.onvo.feature.projects.project.ProjectNotice
import me.onvo.feature.projects.project.ProjectServices
import me.onvo.feature.projects.project.Work

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectModelTest {
    private val server = ProjectServer()
    private val disk = MemoryEdits()
    private val notices = mutableListOf<ProjectNotice>()
    private val sent = mutableListOf<Int>()
    private var agents = emptyList<AgentAccess>()
    private var upload: AppResult<String, AppError> = AppResult.Success("file")

    private fun TestScope.board() = ProjectBoard(server, disk, backgroundScope, { "7" }, { NOW })

    private fun TestScope.services(board: ProjectBoard = board()) = ProjectServices(
        board = board,
        builds = server,
        card = { AppResult.Failure(AppError.Network.NoConnection()) },
        agents = { AppResult.Success(agents) },
        upload = { picture, onProgress ->
            onProgress(0.5f)
            sent += picture.size
            onProgress(1f)
            upload
        },
        untitled = { "Untitled game" },
        now = { NOW },
    )

    private suspend fun TestScope.open(services: ProjectServices = services()): ProjectModel {
        val model = ProjectModel(GAME, services, backgroundScope)
        backgroundScope.launch { model.notices.collect(notices::add) }
        model.load()
        runCurrent()
        return model
    }

    private val ProjectModel.now: ProjectModelState get() = state.value

    private fun ProjectModel.rename(title: String) = edit { it.copy(form = it.form.copy(english = it.form.english.copy(title = title))) }

    private fun ProjectModel.addPicture(file: String) = edit { it.copy(artwork = (it.artwork + pickedArtwork(file)).toImmutableList()) }

    @Test
    fun aPageKnowsWhatComesNext() = runTest {
        val services = services()
        val model = open(services)
        assertTrue(model.now.isCurrent)
        assertEquals(Project.NextStep.CreateLink, model.now.nextStep)
        assertEquals(
            listOf(GAME),
            services.board.state.value.projects
                .map { it.id },
        )
    }

    @Test
    fun saveAndCreateLinkRunsInOrder() = runTest {
        val model = open()
        model.rename("Late Shift")
        assertFalse(model.now.isCurrent)
        assertNull(model.writer.goLive())
        runCurrent()
        assertEquals(listOf("update Late Shift", "reuse 1", "link 2"), server.writes)
        assertEquals(
            2,
            model.now.project
                ?.link
                ?.version,
        )
        assertTrue(model.now.isCurrent)
        assertFalse(model.now.hasEdits)
        assertEquals(listOf<ProjectNotice>(ProjectNotice.LinkLive(2)), notices)
    }

    @Test
    fun aNewVersionOfAnAgentDoesNotStopASave() = runTest {
        val model = open()
        model.rename("Late Shift")
        server.add()
        assertNull(model.writer.save())
        assertEquals("Late Shift", server.listing.title)
        assertNull(model.now.conflict)
    }

    @Test
    fun aChangeElsewhereAsksAndKeepingMineKeepsTheirOtherFields() = runTest {
        val model = open()
        model.rename("Mine")
        server.edit { it.copy(description = "Theirs") }
        assertEquals(ProjectFailure.Conflict, model.writer.save())
        assertNotNull(model.now.conflict)
        assertEquals(
            "Mine",
            model.now.form
                ?.english
                ?.title,
        )
        model.keepMine()
        assertNull(model.writer.save())
        assertEquals("Mine" to "Theirs", server.listing.title to server.listing.description)
    }

    @Test
    fun loadingTheNewerDraftDropsMine() = runTest {
        val model = open()
        model.rename("Mine")
        server.edit { it.copy(description = "Theirs") }
        model.writer.save()
        model.discard()
        assertNull(model.now.conflict)
        assertFalse(model.now.hasEdits)
        assertEquals(
            "Theirs",
            model.now.form
                ?.english
                ?.description,
        )
        assertTrue(disk.edits.isEmpty())
    }

    @Test
    fun aLostAnswerToASaveIsFound() = runTest {
        val model = open()
        model.rename("Late Shift")
        server.lose("update")
        assertNull(model.writer.save())
        assertFalse(model.now.hasEdits)
        assertEquals(1, server.writes.size)
    }

    @Test
    fun aLostAnswerToAReuseMakesOneVersion() = runTest {
        val model = open()
        server.lose("reuse")
        assertNull(model.writer.reuse(1))
        runCurrent()
        assertEquals(2, server.latest)
        assertEquals(listOf<ProjectNotice>(ProjectNotice.VersionMade(2)), notices)
    }

    @Test
    fun aFailedSaveKeepsTheEdits() = runTest {
        val model = open()
        model.rename("Late Shift")
        server.next("update", 429)
        assertEquals(ProjectFailure.Wait, model.writer.save())
        runCurrent()
        assertEquals(
            "Late Shift",
            model.now.form
                ?.english
                ?.title,
        )
        assertNull(model.now.work)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun publishingThatAnswersTooLateIsFound() = runTest {
        val model = open()
        server.lose("publish")
        assertNull(model.writer.publish(1, live = null, restartsPlayers = false))
        runCurrent()
        assertEquals(listOf<ProjectNotice>(ProjectNotice.Published(1)), notices)
        assertEquals(1, model.now.project?.live)
        assertEquals(listOf("publish 1 for null notify"), server.writes)
    }

    @Test
    fun aGatewayThatGaveUpDoesNotHideARelease() = runTest {
        val model = open()
        server.next("publish", ProjectServer.refused(504), isDone = true)
        assertNull(model.writer.publish(1, live = null, restartsPlayers = false))
        assertEquals(1, model.now.project?.live)
    }

    @Test
    fun aReleaseThatNeverArrivedIsAFailure() = runTest {
        val model = open()
        server.next("publish", AppError.Network.Timeout())
        assertEquals(ProjectFailure.Offline, model.writer.publish(1, live = null, restartsPlayers = false))
        assertNull(model.now.project?.live)
        server.live = 1
        server.next("publish", 409, "The live release changed. Review it again.")
        assertEquals(ProjectFailure.LiveChanged, model.writer.publish(1, live = null, restartsPlayers = false))
        assertEquals(1, model.now.project?.live)
    }

    @Test
    fun roomsThatDidNotHearAreMentioned() = runTest {
        val model = open()
        server.isUnheard = true
        model.writer.publish(1, live = null, restartsPlayers = true)
        runCurrent()
        assertEquals(listOf<ProjectNotice>(ProjectNotice.Published(1, isUnheard = true)), notices)
        assertEquals("publish 1 for null reload", server.writes.last())
    }

    @Test
    fun aReviewThatAsksForChangesShowsThem() = runTest {
        val model = open()
        server.decision = GameReview.Decision.ChangesRequested
        assertNull(model.writer.review())
        runCurrent()
        assertEquals(listOf<ProjectNotice>(ProjectNotice.ChangesRequested), notices)
        assertEquals(Project.NextStep.FixReview, model.now.nextStep)
        assertEquals(Project.StoreStage.ChangesRequested, model.now.storeStage)
        assertEquals(
            listOf("cover"),
            model.now.project
                ?.review
                ?.issues
                ?.map { it.id },
        )
    }

    @Test
    fun editsComeBackAfterARestart() = runTest {
        val model = open()
        model.rename("Late Shift")
        assertTrue(disk.edits.isEmpty())
        advanceTimeBy(501)
        assertEquals(1, disk.edits.size)
        val again = open(services(board()))
        assertTrue(again.now.isRestored)
        assertEquals(
            "Late Shift",
            again.now.form
                ?.english
                ?.title,
        )
        again.discard()
        assertTrue(disk.edits.isEmpty())
    }

    @Test
    fun picturesAreUploadedOnce() = runTest {
        val model = open()
        model.addPicture(disk.add("7", GAME, byteArrayOf(1)))
        server.next("update", 503)
        assertEquals(ProjectFailure.Server, model.writer.save())
        assertEquals(
            "file",
            model.now.edits
                ?.artwork
                ?.last()
                ?.fileId,
        )
        assertNull(model.writer.save())
        assertEquals(1, sent.size)
        assertEquals(listOf(GameImage.Existing(0), GameImage.Uploaded("file")), server.edit?.gallery)
    }

    @Test
    fun aRefusedUploadIsSentAgain() = runTest {
        val model = open()
        model.addPicture(disk.add("7", GAME, byteArrayOf(1)))
        server.next("update", 400, "invalid_upload")
        assertEquals(ProjectFailure.Image, model.writer.save())
        assertNull(
            model.now.edits
                ?.artwork
                ?.last()
                ?.fileId,
        )
        assertNull(
            disk.edits.values
                .single()
                .artwork
                .last()
                .fileId,
        )
        assertNull(model.writer.save())
        assertEquals(2, sent.size)
    }

    @Test
    fun aPictureThatIsNotTakenStopsTheSave() = runTest {
        val model = open()
        model.addPicture(disk.add("7", GAME, byteArrayOf(1)))
        upload = AppResult.Failure(AppError.Local.CorruptedData())
        assertEquals(ProjectFailure.Image, model.writer.save())
        assertTrue(server.writes.isEmpty())
        upload = AppResult.Failure(AppError.Network.NoConnection())
        assertEquals(ProjectFailure.Offline, model.writer.save())
    }

    @Test
    fun aGameThatIsGoneLeavesTheList() = runTest {
        val services = services()
        val model = open(services)
        server.exists = false
        model.reload()
        assertEquals(ProjectModelState.Phase.Missing, model.now.phase)
        assertTrue(
            services.board.state.value.projects
                .isEmpty(),
        )
    }

    @Test
    fun aFirstVisitWithoutAConnectionCanBeRepeated() = runTest {
        server.isOnline = false
        val model = open()
        assertIs<ProjectModelState.Phase.Failed>(model.now.phase)
        server.isOnline = true
        model.load()
        assertEquals(ProjectModelState.Phase.Ready, model.now.phase)
    }

    @Test
    fun workThatDidNotStartIsNotDone() = runTest {
        val model = open()
        model.update { it.copy(work = Work.Review) }
        assertEquals(ProjectFailure.Busy, model.writer.setLink(1))
        assertTrue(server.writes.isEmpty())
        // Nor does typing change what is being sent.
        model.rename("Late")
        assertFalse(model.now.hasEdits)
    }

    @Test
    fun aLostAnswerToRemovingTheLinkIsFound() = runTest {
        server.link = 1
        val model = open()
        server.lose("unlink")
        assertNull(model.writer.removeLink())
        runCurrent()
        assertNull(model.now.project?.link)
        assertEquals(listOf<ProjectNotice>(ProjectNotice.LinkRemoved), notices)
    }

    @Test
    fun aLinkThatCouldNotBeRemovedStays() = runTest {
        server.link = 1
        val model = open()
        server.next("unlink", AppError.Network.NoConnection())
        assertEquals(ProjectFailure.Offline, model.writer.removeLink())
        assertEquals(
            1,
            model.now.project
                ?.link
                ?.version,
        )
    }

    // Watching

    private val wideAgent = AgentAccess(id = "a", label = "Codex", channel = AgentAccess.Channel.OAuth, accountWide = true)

    @Test
    fun aVersionOfAnAgentForTheWholeAccountShowsByItself() = runTest {
        agents = listOf(wideAgent)
        val model = open()
        backgroundScope.launch { model.watchAgents() }
        runCurrent()
        server.add()
        advanceTimeBy(7_900)
        assertTrue(notices.isEmpty())
        advanceTimeBy(200)
        assertEquals(listOf<ProjectNotice>(ProjectNotice.VersionArrived(2)), notices)
    }

    @Test
    fun newsWaitForAnOpenSheet() = runTest {
        agents = listOf(wideAgent)
        val model = open()
        model.isInterrupted = true
        backgroundScope.launch { model.watchAgents() }
        server.add()
        advanceTimeBy(8_100)
        assertTrue(notices.isEmpty())
        model.isInterrupted = false
        advanceTimeBy(8_100)
        assertEquals(1, notices.size)
    }

    // Leaving and coming back

    @Test
    fun aReleaseGoesOnWhenThePageIsLeft() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow =
            ProjectServices(
                board = board(),
                builds =
                    object : me.onvo.domain.build.BuildRepository by server {
                        override suspend fun reuse(
                            version: Int,
                            game: String,
                        ) = gate.await().let { server.reuse(version, game) }
                    },
                card = { AppResult.Failure(AppError.Unknown()) },
                agents = { AppResult.Success(emptyList()) },
                upload = { _, _ -> upload },
                untitled = { "" },
            )
        val models = ProjectModels(slow, backgroundScope)
        val model = models.open(GAME)
        model.load()
        val page = launch { model.writer.reuse(1) }
        runCurrent()
        page.cancel()
        models.close(model)
        runCurrent()
        val again = models.open(GAME)
        assertEquals(Work.Version, again.now.work)
        gate.complete(Unit)
        runCurrent()
        assertNull(again.now.work)
        assertEquals(2, server.latest)
        models.close(again)
        runCurrent()
        assertTrue(models.open(GAME) !== again)
    }

    // The list

    @Test
    fun aPageOpenedFirstDoesNotHideTheListOfLastTime() = runTest {
        val known = Project(GAME, GameManifest("Night Shift"), 1, updatedAt = "2026-12-24T21:00:00.000Z")
        server.known = listOf(known)
        server.isOnline = false
        val board = board()
        board.apply(Project("other", GameManifest("Other"), 1, updatedAt = "2026-12-24T22:00:00.000Z"))
        board.load()
        assertEquals(
            listOf("other", GAME),
            board.state.value.projects
                .map { it.id },
        )
        assertNotNull(board.state.value.refreshError)
        assertFalse(board.state.value.isComplete)
    }

    @Test
    fun anEmptyListThatFailedSaysSo() = runTest {
        server.isOnline = false
        val board = board()
        board.load()
        assertIs<ProjectBoardState.Phase.Failed>(board.state.value.phase)
        server.isOnline = true
        board.load()
        assertEquals(ProjectBoardState.Phase.Loaded, board.state.value.phase)
        assertTrue(board.state.value.isComplete)
    }

    @Test
    fun theNextAccountStartsWithNothing() = runTest {
        val board = board()
        board.load()
        board.keep(
            ProjectEdits
                .of(
                    board.state.value.projects
                        .single(),
                ).let { it.copy(form = it.form.copy(capacity = 4)) },
        )
        assertEquals(1, disk.edits.size)
        board.clearSession()
        runCurrent()
        assertEquals(ProjectBoardState(), board.state.value)
        assertTrue(disk.edits.isEmpty())
    }

    private companion object {
        val NOW = Instant.parse("2026-12-24T22:00:00Z")
    }
}
