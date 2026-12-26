package me.onvo.upload

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.play.bundles.PackedGame
import me.onvo.upload.ScriptedCdn.Call
import me.onvo.upload.ScriptedCdn.Trouble
import me.onvo.upload.ScriptedServer.Companion.refusal
import me.onvo.upload.cdn.GameCdn
import me.onvo.upload.files.GameFile

/** A whole upload against a scripted server and a scripted CDN. */
class GameDeliveryTest {
    private val cdn = ScriptedCdn()
    private val server = ScriptedServer(cdn)
    private val folder = Samples.temporary()
    private val archive = File(folder, "game.zip")
    private val files =
        listOf(
            "index.html" to Samples.PAGE.encodeToByteArray(),
            "empty.txt" to ByteArray(0),
            "js/a.js" to Samples.noise(4500),
        ).mapIndexed { index, (path, data) -> GameFile(path, data.size.toLong(), File(folder, "f$index").apply { writeBytes(data) }) }
    private val kept = ArrayList<PackedGame?>()
    private val shown = CopyOnWriteArrayList<Pair<GameUpload.Phase, UploadRest?>>()
    private val naps = CopyOnWriteArrayList<Duration>()
    private val whole = listOf(0, 1000, 2000, 3000, 4000)

    private fun delivery(packed: PackedGame? = null): GameDelivery {
        val shipment = GameShipment(files, archive, server, GameCdn(cdn.transport, sleep = {}), packed, kept::add) {}
        return GameDelivery(null, shipment, { phase, rest -> shown += phase to rest }) { pause, _ -> naps += pause }
    }

    private suspend fun problem(delivery: GameDelivery) = UploadCenter.textKey(assertFailsWith<Exception> { delivery.send("night-shift") })

    @Test
    fun aGameArrivesAsOneArchive() = runTest {
        assertEquals(2, delivery().send("night-shift"))
        assertEquals(listOf(Call.Open) + List(5) { Call.Piece } + Call.Complete + List(3) { Call.State }, cdn.received)
        assertEquals(whole, cdn.starts)
        assertEquals(emptyList(), cdn.complaints)
        assertFalse(archive.exists(), "Nothing of the archive or its key is left")
        assertEquals(null, kept.last())
    }

    @Test
    fun theStepsComeInTheirOrder() = runTest {
        delivery().send("night-shift")
        val phases = shown.map { it.first }
        val parts = phases.filterIsInstance<GameUpload.Phase.Sending>().map { it.part }
        assertTrue(parts.size > 4)
        assertEquals(parts.sorted(), parts)
        assertTrue(phases.first() is GameUpload.Phase.Preparing || phases.first() is GameUpload.Phase.Sending)
        assertEquals(GameUpload.Phase.Verifying, phases.last())
    }

    @Test
    fun oneFailureAnywhereIsMadeGoodSilently() = runTest {
        for (call in Call.entries) {
            for (trouble in listOf(
                Trouble.Unreachable,
                Trouble.LostAnswer,
                Trouble.Status(503),
                Trouble.Status(429),
                Trouble.Status(408),
            )) {
                val test = GameDeliveryTest()
                test.cdn.next(call, trouble)
                assertEquals(2, test.delivery().send("night-shift"), "$call $trouble")
                assertEquals(whole, test.cdn.starts, "$call $trouble")
                assertEquals(1, test.cdn.archives)
                assertEquals(emptyList(), test.cdn.complaints)
                assertEquals(0, test.naps.size)
            }
        }
    }

    @Test
    fun aLongOutageAnywhereWaitsAndGoesOnWithTheSameArchive() = runTest {
        for (call in Call.entries) {
            val test = GameDeliveryTest()
            test.cdn.next(call, Trouble.Unreachable, Trouble.Unreachable, Trouble.Unreachable)
            assertEquals(2, test.delivery().send("night-shift"))
            assertEquals(1, test.naps.size)
            assertTrue(test.shown.any { it.second == UploadRest.Offline })
            assertEquals(null, test.shown.last().second)
            assertEquals(1, test.cdn.archives)
            assertEquals(whole, test.cdn.starts, "Nothing is sent twice")
        }
    }

    @Test
    fun aLongOutageIsOnlyLookedAtNowAndThen() = runTest {
        // Three requests in each of seven tries.
        repeat(21) { cdn.next(Call.Open, Trouble.Status(502)) }
        delivery().send("night-shift")
        assertTrue(naps.take(6).all { it < 100.seconds })
        assertEquals(300.seconds, naps[6])
        assertTrue(shown.any { it.second == UploadRest.Unavailable })
        assertEquals(1, cdn.archives)
    }

    @Test
    fun aTokenThatEndsIsReplacedForTheSameUpload() = runTest {
        var count = 0
        cdn.onCall = { call ->
            // Twice in one upload, each time after some more has arrived.
            if (call == Call.Piece && ++count in setOf(3, 5)) cdn.endTokens()
        }
        assertEquals(2, delivery().send("night-shift"))
        assertEquals(3, cdn.permits)
        assertEquals(1, cdn.archives)
        assertEquals(whole, cdn.starts)
    }

    @Test
    fun tokensThatNeverCountEndTheUpload() = runTest {
        repeat(10) { cdn.next(Call.Open, Trouble.Status(401)) }
        assertEquals("studio.upload.error.storage", problem(delivery()))
        assertTrue(cdn.permits <= 2)
        assertEquals(1, server.latest)
    }

    @Test
    fun theTokenGoesToNoOtherAddress() = runTest {
        for (address in listOf(
            "https://cdn.oblien.com.evil.test/api/uploads",
            "http://cdn.oblien.com/api/uploads",
            "https://cdn.oblien.com/api/uploads/",
        )) {
            cdn.address = address
            assertEquals("studio.upload.error.storage", problem(delivery()))
            assertEquals(emptyList(), cdn.received)
        }
    }

    @Test
    fun anUploadThatIsOverStartsAgainWithANewArchive() = runTest {
        for (status in listOf("expired", "failed", "canceled", "cleaning")) {
            val test = GameDeliveryTest()
            var isOver = false
            test.cdn.onCall = { call ->
                if (call == Call.Complete && !isOver) {
                    isOver = true
                    test.cdn.end(status)
                }
            }
            assertEquals(2, test.delivery().send("night-shift"))
            assertEquals(2, test.cdn.archives, status)
        }
    }

    @Test
    fun twoRefusedArchivesAreEnough() = runTest {
        cdn.onCall = { if (it == Call.Piece) cdn.end("failed") }
        assertEquals("studio.upload.error.storage", problem(delivery()))
        assertEquals(2, cdn.archives)
        assertEquals(1, server.latest)
    }

    @Test
    fun aCheckWithoutAnEndIsToldAndGoesOnLater() = runTest {
        cdn.checksNeeded = 400
        val delivery = delivery()
        assertEquals("studio.upload.error.slow", problem(delivery))
        assertEquals(2, delivery.send("night-shift"))
        assertEquals(whole, cdn.starts)
    }

    @Test
    fun aLostAnswerToTheCommitMakesOneBuild() = runTest {
        server.next(ScriptedServer.Call.Commit, AppError.Network.NoConnection(), works = true)
        assertEquals(2, delivery().send("night-shift"))
        assertEquals(2, server.latest)
        assertEquals(1, server.keys.toSet().size)
    }

    @Test
    fun anArchiveThatDoesNotMatchIsMadeAgainOnce() = runTest {
        val words = "The game upload does not match this project and version."
        server.next(ScriptedServer.Call.Commit, refusal(422, words))
        assertEquals(2, delivery().send("night-shift"))
        assertEquals(2, cdn.archives)
        repeat(2) { server.next(ScriptedServer.Call.Commit, refusal(422, words)) }
        assertEquals("studio.upload.error.storage", problem(delivery()))
    }

    @Test
    fun refusalsKeepTheArchiveForAnotherTry() = runTest {
        val answers =
            listOf(
                Triple(409, "Release limit reached", "studio.error.buildLimit"),
                Triple(429, "Slow down", "studio.error.wait"),
                Triple(503, "Game file storage is unavailable. Try again later.", "studio.upload.error.storage"),
            )
        for ((status, words, key) in answers) {
            val test = GameDeliveryTest()
            test.server.next(ScriptedServer.Call.Commit, refusal(status, words))
            val delivery = test.delivery()
            assertEquals(key, problem(delivery))
            assertTrue(test.archive.exists())
            assertEquals(2, delivery.send("night-shift"))
            assertEquals(1, test.cdn.archives)
            assertEquals(whole, test.cdn.starts)
        }
    }

    @Test
    fun aGameOfSomebodyElseIsMissing() = runTest {
        server.exists = false
        assertEquals("studio.error.missing", problem(delivery()))
        assertEquals(0, naps.size)
    }

    @Test
    fun aStoppedUploadGoesOnWhereItWasEvenInANewProcess() = runTest {
        val sending = Job()
        var count = 0
        cdn.onCall = { if (it == Call.Piece && ++count == 3) sending.cancel() }
        assertFailsWith<CancellationException> { async(sending) { delivery().send("night-shift") }.await() }
        assertEquals(1, server.latest)
        assertTrue(archive.exists())

        // Only what was written down is known now.
        cdn.onCall = {}
        assertEquals(2, delivery(packed = kept.last()).send("night-shift"))
        assertEquals(1, cdn.archives)
        assertEquals(2, cdn.permits)
        assertEquals(whole, cdn.starts)
    }

    @Test
    fun aPermitDoesNotDescribeItself() {
        assertFalse("token" in cdn.permit("a", 1).toString())
    }
}
