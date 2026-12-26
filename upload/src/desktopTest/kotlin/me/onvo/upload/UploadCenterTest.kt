package me.onvo.upload

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.domain.games.GameManifest
import me.onvo.upload.cdn.GameCdn
import me.onvo.upload.files.GameSource

class UploadCenterTest {
    private val root = Samples.temporary()
    private val cdn = ScriptedCdn()
    private val server = ScriptedServer(cdn)
    private val owner = MutableStateFlow<UploadOwner>(UploadOwner.Member("7"))
    private val connections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var process = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var source: GameSource = Samples.folder("index.html" to Samples.PAGE.encodeToByteArray(), "a.bin" to Samples.noise(4000))

    private fun center() =
        UploadCenter(root, process, { source }, server, GameCdn(cdn.transport, sleep = {}), owner, connections, sleep = {})

    /** The system ends the app. */
    private fun die() {
        process.cancel()
        process = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @AfterTest
    fun end() = process.cancel()

    private suspend fun UploadCenter.ready(): CheckedGame = assertIs<CheckResult.Ready>(check(PickedFiles("a"))).game

    private suspend fun UploadCenter.until(fits: (GameUpload?) -> Boolean): GameUpload? = withTimeout(20_000) { current.first(fits) }

    private suspend fun UploadCenter.done() = until { it?.phase is GameUpload.Phase.Done }

    private val new = UploadTarget.NewGame("night-run-1", GameManifest(title = "Night Run", capacity = 1, online = false))

    private fun test(work: suspend () -> Unit) = runBlocking { work() }

    @Test
    fun aNewGameGetsItsProjectAndItsFirstBuild() = test {
        server.exists = false
        val center = center()
        center.start(center.ready(), new)
        assertEquals(GameUpload.Phase.Done(2), center.done()?.phase)
        assertEquals(listOf(new.listing), server.created.map { it.listing })
        assertEquals("night-run-1", center.current.value?.project)
        assertEquals(0, root.list()?.size, "Nothing of the game stays on the phone")
    }

    @Test
    fun theProjectIsMadeOnceHoweverOftenItIsTried() = test {
        server.exists = false
        server.next(ScriptedServer.Call.Create, ScriptedServer.refusal(409, "Game limit reached"))
        server.next(ScriptedServer.Call.Commit, ScriptedServer.refusal(409, "Release limit reached"))
        val center = center()
        center.start(center.ready(), new)
        assertEquals(
            "studio.error.gameLimit",
            assertIs<GameUpload.Phase.Failed>(
                center
                    .until {
                        it?.phase is GameUpload.Phase.Failed
                    }?.phase,
            ).textKey,
        )
        center.goOn()
        center.until { it?.phase == GameUpload.Phase.Failed("studio.error.buildLimit") }
        center.goOn()
        center.done()
        assertEquals(1, server.created.size)
        assertEquals(2, server.calls.count { it == ScriptedServer.Call.Create })
    }

    @Test
    fun theCoverIsThereBeforeTheBuild() = test {
        server.exists = false
        server.next(ScriptedServer.Call.Cover, ScriptedServer.refusal(422, "This is not a game image"))
        val center = center()
        center.start(center.ready(), UploadTarget.NewGame("night-run-1", new.listing, cover = byteArrayOf(1, 2, 3)))
        center.until { it?.phase is GameUpload.Phase.Failed }
        center.goOn()
        center.done()
        assertEquals(listOf<Byte>(1, 2, 3), server.covers.single().toList())
        assertEquals(
            listOf(
                ScriptedServer.Call.Create,
                ScriptedServer.Call.Cover,
                ScriptedServer.Call.Cover,
                ScriptedServer.Call.Permit,
                ScriptedServer.Call.Commit,
            ),
            server.calls,
        )
    }

    @Test
    fun anUploadGoesOnAfterTheEndOfTheApp() = test {
        val reached = CompletableDeferred<Unit>()
        var count = 0
        cdn.onCall = {
            if (it == ScriptedCdn.Call.Piece && ++count == 3) {
                reached.complete(Unit)
                awaitCancellation()
            }
        }
        val first = center()
        first.start(first.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        reached.await()
        die()
        cdn.onCall = {}

        val second = center()
        assertEquals(2, assertIs<GameUpload.Phase.Done>(second.done()?.phase).version)
        assertEquals("Night Shift", second.current.value?.title)
        assertEquals(1, cdn.archives)
        assertEquals(listOf(0, 1000, 2000, 3000, 4000), cdn.starts)
    }

    @Test
    fun aStoppedUploadWaitsForThePerson() = test {
        val reached = CompletableDeferred<Unit>()
        cdn.onCall = {
            if (it == ScriptedCdn.Call.Piece) {
                reached.complete(Unit)
                awaitCancellation()
            }
        }
        val first = center()
        first.start(first.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        reached.await()
        first.stop()
        first.until { it?.phase == GameUpload.Phase.Stopped }
        // Written down after it is shown.
        withTimeout(5_000) { while (!record().contains("\"isStopped\":true")) kotlinx.coroutines.delay(5) }
        die()
        cdn.onCall = {}

        val second = center()
        assertEquals(GameUpload.Phase.Stopped, second.until { it != null }?.phase)
        second.goOn()
        second.done()
        assertEquals(1, cdn.archives)
    }

    private fun record() = root
        .listFiles()
        .orEmpty()
        .map { File(it, "upload.json") }
        .firstOrNull { it.isFile }
        ?.readText()
        .orEmpty()

    @Test
    fun filesOfOneAccountNeverReachAnother() = test {
        val reached = CompletableDeferred<Unit>()
        cdn.onCall = {
            reached.complete(Unit)
            awaitCancellation()
        }
        val center = center()
        center.start(center.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        reached.await()
        val waiting = center.ready()
        owner.value = UploadOwner.Member("8")
        center.until { it == null }
        withTimeout(5_000) { while (root.list()?.isNotEmpty() == true) kotlinx.coroutines.delay(5) }
        center.start(waiting, new)
        kotlinx.coroutines.delay(50)
        assertNull(center.current.value)
    }

    @Test
    fun whatAnOtherAccountLeftBehindIsRemovedAtTheStart() = test {
        val center = center()
        val reached = CompletableDeferred<Unit>()
        cdn.onCall = {
            reached.complete(Unit)
            awaitCancellation()
        }
        center.start(center.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        // The last progress update may precede the atomic record write.
        withTimeout(20_000) { reached.await() }
        assertTrue(record().contains("sha256"))
        die()
        owner.value = UploadOwner.Unknown
        center()
        kotlinx.coroutines.delay(50)
        assertTrue(root.list()?.isNotEmpty() == true, "Nobody knows yet whose it is")
        owner.value = UploadOwner.Nobody
        withTimeout(5_000) { while (root.list()?.isNotEmpty() == true) kotlinx.coroutines.delay(5) }
    }

    @Test
    fun theNetworkEndsAPause() = test {
        // The pauses are real here, so only the network can end them in time.
        repeat(3) { cdn.next(ScriptedCdn.Call.Open, ScriptedCdn.Trouble.Unreachable) }
        val center = center()
        center.start(center.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        assertNotNull(center.until { it?.rest == UploadRest.Offline })
        connections.emit(Unit)
        withTimeout(2_000) { center.done() }
    }

    @Test
    fun forgottenFilesAreGone() = test {
        cdn.onCall = { awaitCancellation() }
        val center = center()
        center.start(center.ready(), UploadTarget.Project("night-shift", "Night Shift"))
        center.until { it != null }
        center.forget()
        center.until { it == null }
        withTimeout(5_000) { while (root.list()?.isNotEmpty() == true) kotlinx.coroutines.delay(5) }
        assertEquals(1, server.latest)
    }
}
