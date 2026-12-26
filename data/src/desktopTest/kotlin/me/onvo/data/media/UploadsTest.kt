package me.onvo.data.media

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.social.Answer
import me.onvo.data.social.FakeServer
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadState
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.picture.pictureEncoder

class UploadsTest {
    private val permit = "POST /uploads/permit"
    private val cdn = "POST /cdn/api/upload"

    private fun FakeServer.permits(url: String = "http://127.0.0.1/cdn/api/upload") =
        on(permit, """{"data":{"upload_token":"permit","upload_id":"up_1","upload_url":"$url"}}""")

    private fun uploads(server: FakeServer) =
        UploadsRepositoryImpl(server.api, server.http, server.app, pictureEncoder(), allowsLocal = true)

    private fun picture(
        width: Int,
        height: Int,
        format: String = "jpg",
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out)
        return out.toByteArray()
    }

    @Test
    fun asksForAPermitAndSendsTheFileWithIt() = runTest {
        val server = FakeServer(this).permits().fixture(cdn, "uploads/receipt")
        val file = checkNotNull(uploads(server).upload(picture(3000, 1000), UploadKind.Story).getOrNull())
        assertEquals("4eac6c75-f5c5-450f-b407-311ee2f98e87", file.id)
        assertContains(checkNotNull(file.variants["game_card"]), "game_card")
        val about = checkNotNull(server.seen[0].body).jsonObject
        assertEquals("story", about.getValue("kind").jsonPrimitive.content)
        assertEquals(
            "image/jpeg",
            about
                .getValue("file")
                .jsonObject
                .getValue("mime")
                .jsonPrimitive.content,
        )
        assertEquals("Bearer permit", server.seen[1].raw.headers["Authorization"])
    }

    @Test
    fun makesALargePictureSmaller() = runTest {
        val small = checkNotNull(pictureEncoder().jpeg(picture(4000, 1000), 1600, 3 shl 20))
        val image = ImageIO.read(small.inputStream())
        assertEquals(1600 to 400, image.width to image.height)
    }

    @Test
    fun waitsUntilTheCropsAreMade() = runTest {
        val server = FakeServer(this).permits().on(cdn, "{}", 202)
        server.on("GET /uploads/status/up_1", """{"data":{"ready":false}}""").offline("GET /uploads/status/up_1")
        server.fixture("GET /uploads/status/up_1", "uploads/status")
        assertIs<AppResult.Success<*>>(uploads(server).upload(picture(10, 10), UploadKind.Avatar))
        assertTrue(server.count("GET /uploads/status/up_1") >= 3)
    }

    @Test
    fun neverSendsAFileToAnotherHost() = runTest {
        val server = FakeServer(this).permits("https://cdn.oblien.com.example.org/cdn/api/upload")
        assertIs<AppResult.Failure<AppError>>(uploads(server).upload(picture(10, 10), UploadKind.Avatar))
        assertEquals(listOf(permit), server.lines)
        assertTrue(UploadTransfer.isTrusted("https://cdn.oblien.com/api/upload", allowsLocal = false))
        assertTrue(UploadTransfer.isTrusted("https://eu.cdn.oblien.com/api/upload", allowsLocal = false))
        listOf(
            "http://cdn.oblien.com/api/upload",
            "http://127.0.0.1/api/upload",
            "https://cdn.oblien.com@example.org/api/upload",
            "https://example.org\\@cdn.oblien.com/api/upload",
            "https://cdn.oblien.com:8443/api/upload",
            "https://evilcdn.oblien.com/api/upload",
            "not an address",
        ).forEach { assertFalse(UploadTransfer.isTrusted(it, allowsLocal = false), it) }
    }

    @Test
    fun refusesWhatIsNoPicture() = runTest {
        val server = FakeServer(this).permits()
        val answer = uploads(server).upload("<html>".encodeToByteArray(), UploadKind.Avatar)
        assertIs<AppError.Validation>(assertIs<AppResult.Failure<AppError>>(answer).error)
        assertTrue(server.seen.isEmpty())
    }

    @Test
    fun aFailedUploadStartsAgainAndACancelledOneStops() = runTest {
        val server = FakeServer(this).permits().on(cdn, "{}", 500).fixture(cdn, "uploads/receipt")
        val upload = uploads(server).start(picture(10, 10), UploadKind.Avatar)
        settle { upload.state.value is UploadState.Failed }
        assertIs<UploadState.Failed>(upload.state.value)
        upload.retry()
        settle { upload.state.value is UploadState.Done }
        assertIs<UploadState.Done>(upload.state.value)
        upload.cancel()
        assertIs<UploadState.Done>(upload.state.value)

        val gate = CompletableDeferred<Unit>()
        val slow =
            FakeServer(this).permits().on(cdn) {
                gate.await()
                Answer(FakeServer.fixture("uploads/receipt"))
            }
        val stopped = uploads(slow).start(picture(10, 10), UploadKind.Avatar)
        settle { slow.count(cdn) == 1 }
        stopped.cancel()
        gate.complete(Unit)
        runCurrent()
        assertEquals(UploadState.Cancelled, stopped.state.value)
        assertIs<AppResult.Failure<AppError>>(stopped.await())
    }

    @Test
    fun aFileDoesNotReachTheNextAccount() = runTest {
        val gate = CompletableDeferred<Unit>()
        val server =
            FakeServer(this).permits().on(cdn) {
                gate.await()
                Answer(FakeServer.fixture("uploads/receipt"))
            }
        val answer = async { runCatching { uploads(server).upload(picture(10, 10), UploadKind.Avatar) } }
        settle { server.count(cdn) == 1 }
        SessionGeneration.advance()
        gate.complete(Unit)
        assertTrue(answer.await().isFailure)
    }

    /** Pictures are made smaller on a real thread, which the clock of the test does not know. */
    private fun TestScope.settle(isDone: () -> Boolean) {
        repeat(200) {
            runCurrent()
            if (isDone()) return
            Thread.sleep(10)
        }
    }
}
