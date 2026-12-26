package me.onvo.feature.studio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameManifest
import me.onvo.feature.studio.importing.ImportEffect
import me.onvo.feature.studio.importing.ImportIntent
import me.onvo.feature.studio.importing.ImportRequest
import me.onvo.feature.studio.importing.ImportState
import me.onvo.feature.studio.importing.ImportViewModel
import me.onvo.upload.CheckResult
import me.onvo.upload.EntryChoice
import me.onvo.upload.GameUpload
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal
import me.onvo.upload.PickedFiles
import me.onvo.upload.UploadTarget

@OptIn(ExperimentalCoroutinesApi::class)
internal class ImportViewModelTest : ViewModelTest() {
    private val uploads = FakeUploads()
    private val builds = FakeBuilds()
    private val files = PickedFiles("content://files/1")

    private fun model(request: ImportRequest = ImportRequest()) = ImportViewModel(request, uploads, builds, FakeSession(member()))

    private fun upload(phase: GameUpload.Phase) = GameUpload(checked(), "night_run", "Night Run", phase)

    @Test
    fun `the page of the game suggests its name`() = runTest(dispatcher) {
        val model = model()
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        assertEquals("Night Run", model.state.value.details.title)
        assertTrue(model.state.value.canSend)
    }

    @Test
    fun `a name that was typed stays when other files come`() = runTest(dispatcher) {
        val model = model()
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        model.onIntent(ImportIntent.Rename("Mine"))
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        assertEquals("Mine", model.state.value.details.title)
        assertEquals(1, uploads.discarded.size)
    }

    @Test
    fun `choosing the first page looks at the same files again`() = runTest(dispatcher) {
        val choice = EntryChoice("site/play.html", 4, 1_000)
        uploads.result = CheckResult.Refused("site.zip", ImportRefusal(ImportProblem.NoEntry, listOf(choice)))
        val model = model()
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        assertIs<ImportState.Files.Refused>(model.state.value.files)
        uploads.result = CheckResult.Ready(checked())
        model.onIntent(ImportIntent.UseEntry(choice.path))
        advanceUntilIdle()
        assertEquals(files to choice.path, uploads.asked.last())
        assertIs<ImportState.Files.Ready>(model.state.value.files)
    }

    @Test
    fun `players decide whether a new game is online`() = runTest(dispatcher) {
        val model = model()
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        model.onIntent(ImportIntent.SetPlayers(1))
        model.onIntent(ImportIntent.Send)
        val target = assertIs<UploadTarget.NewGame>(uploads.started.single())
        assertEquals(1, target.listing.capacity)
        assertEquals(false, target.listing.online)
    }

    @Test
    fun `a version waits until its game is known`() = runTest(dispatcher) {
        val model = model(ImportRequest(gameId = "night_run"))
        model.onIntent(ImportIntent.Read(files))
        advanceUntilIdle()
        assertEquals(true, assertIs<ImportState.Target.Unknown>(model.state.value.target).hasFailed)
        model.onIntent(ImportIntent.Send)
        assertTrue(uploads.started.isEmpty())
        builds.projects["night_run"] = Project("night_run", GameManifest(title = "Night Run"))
        model.onIntent(ImportIntent.RetryProject)
        advanceUntilIdle()
        model.onIntent(ImportIntent.Send)
        assertEquals("night_run", assertIs<UploadTarget.Project>(uploads.started.single()).id)
    }

    @Test
    fun `an upload that ends here is reported once`() = runTest(dispatcher) {
        uploads.current.value = upload(GameUpload.Phase.Verifying)
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        uploads.current.value = upload(GameUpload.Phase.Done(3))
        advanceUntilIdle()
        assertEquals(ImportEffect.Done("night_run", 3), effects.single())
        assertEquals(1, uploads.forgotten)
    }

    @Test
    fun `an old result does not open a page`() = runTest(dispatcher) {
        uploads.current.value = upload(GameUpload.Phase.Done(3))
        val model = model()
        val effects = collected(model.effects)
        advanceUntilIdle()
        assertTrue(effects.isEmpty())
        assertNull(model.state.value.upload)
    }
}
