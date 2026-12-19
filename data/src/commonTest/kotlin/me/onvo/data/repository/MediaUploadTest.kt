package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.config.LocalBackend
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.media.MediaUploader
import me.onvo.domain.feature.media.ImageDownscaler
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.platform.storage.LocalFileReader

@OptIn(ExperimentalCoroutinesApi::class)
class MediaUploadTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    private val fakePng = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10) + ByteArray(24) { 1 }

    private fun permitJson(
        uploadToken: String,
        uploadId: String? = null,
        uploadUrl: String = "https://cdn.oblien.com/upload",
    ): String {
        val idField = uploadId?.let { "\"upload_id\":\"$it\"," }.orEmpty()
        return "{\"data\":{$idField\"upload_url\":\"$uploadUrl\",\"upload_token\":\"$uploadToken\"}}"
    }

    private fun mockClient(
        userJwt: String? = null,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): HttpClient =
        HttpClient(MockEngine(handler)) {
            defaultRequest {
                url("https://api.test/v3/")
            }
            if (userJwt != null) {
                install(
                    createClientPlugin("TestUserJwtPlugin") {
                        onRequest { req, _ ->
                            if (req.url.host == "api.test" && req.url.encodedPath.startsWith("/v3/")) {
                                if (req.headers[HttpHeaders.Authorization] == null) {
                                    req.header(HttpHeaders.Authorization, "Bearer $userJwt")
                                }
                            }
                        }
                    },
                )
            }
        }

    private fun repo(
        http: HttpClient,
        downscaler: ImageDownscaler = ImageDownscaler.PassThrough,
        delayFn: (suspend (Long) -> Unit)? = null,
    ): MediaRepositoryImpl =
        if (delayFn != null) {
            MediaRepositoryImpl(
                http = http,
                baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                fileReader = LocalFileReader(),
                downscaler = downscaler,
                delayFn = delayFn,
            )
        } else {
            MediaRepositoryImpl(
                http = http,
                baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                fileReader = LocalFileReader(),
                downscaler = downscaler,
            )
        }

    @Test
    fun immediate200UploadDownscalesAndReturnsFileId() = runTest {
        val seenKinds = mutableListOf<String>()
        val downscaleCalls = mutableListOf<Pair<Int, Float>>()
        val downscaler =
            ImageDownscaler { _, maxPixels, quality ->
                downscaleCalls += maxPixels to quality
                fakeJpeg
            }
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> {
                        val body = Json.parseToJsonElement((req.body as TextContent).text).jsonObject
                        val kind = body.getValue("kind").jsonPrimitive.content
                        val file = body.getValue("file").jsonObject
                        seenKinds += kind
                        assertEquals(fakeJpeg.size.toString(), file.getValue("size").jsonPrimitive.content)
                        assertEquals("image/jpeg", file.getValue("mime").jsonPrimitive.content)
                        respond(
                            permitJson(uploadToken = "tok-$kind", uploadId = "job-$kind"),
                            headers = jsonHeaders,
                        )
                    }
                    "/upload" -> {
                        assertEquals("cdn.oblien.com", req.url.host)
                        assertTrue(req.body.contentType.toString().startsWith("multipart/form-data"))
                        respond(
                            """{"success":true,"url":"https://cdn.oblien.com/img.jpg","file_id":"file-${seenKinds.last()}"}""",
                            headers = jsonHeaders,
                        )
                    }
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val mediaRepo = repo(http, downscaler = downscaler)
            val cases =
                listOf(
                    Triple(UploadPurpose.Avatar, false, "avatar"),
                    Triple(UploadPurpose.Story, false, "story"),
                    Triple(UploadPurpose.Message, false, "message_media"),
                    Triple(UploadPurpose.Message, true, "reply_media"),
                )
            for ((purpose, forReply, expectedKind) in cases) {
                val uploaded =
                    assertIs<AppResult.Success<UploadedMedia>>(
                        mediaRepo.uploadImage(byteArrayOf(9, 9, 9), purpose, forReply),
                    ).value
                assertEquals("file-$expectedKind", uploaded.mediaUploadId)
                assertEquals("https://cdn.oblien.com/img.jpg", uploaded.mediaUrl)
                assertEquals("image/jpeg", uploaded.mediaType)
            }
            assertEquals(listOf("avatar", "story", "message_media", "reply_media"), seenKinds)
            assertEquals(
                listOf(
                    512 to 0.85f,
                    1440 to 0.85f,
                    1280 to 0.72f,
                    1280 to 0.72f,
                ),
                downscaleCalls,
            )
            assertEquals(0L, currentTime)
        } finally {
            http.close()
        }
    }

    @Test
    fun accepted202PollsUntilReadyAtNthAttemptUsingVirtualTime() = runTest {
        var cdnPosts = 0
        var statusPolls = 0
        val targetAttempt = 4
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> respond(
                        """{"data":{"upload_id":"job-42","upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-42"}}""",
                        headers = jsonHeaders,
                    )
                    "/upload" -> {
                        cdnPosts++
                        respond("""{"accepted":true}""", status = HttpStatusCode.Accepted, headers = jsonHeaders)
                    }
                    "/v3/uploads/status/job-42" -> {
                        statusPolls++
                        if (statusPolls < targetAttempt) {
                            respond("""{"data":{"ready":false}}""", headers = jsonHeaders)
                        } else {
                            respond(
                                """{"data":{"ready":true,"url":"https://cdn.oblien.com/ready.jpg","file_id":"file-42"}}""",
                                headers = jsonHeaders,
                            )
                        }
                    }
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val result = repo(http).uploadImage(fakeJpeg, UploadPurpose.Story)
            val uploaded = assertIs<AppResult.Success<UploadedMedia>>(result).value
            assertEquals("file-42", uploaded.mediaUploadId)
            assertEquals("https://cdn.oblien.com/ready.jpg", uploaded.mediaUrl)
            assertEquals(1, cdnPosts)
            assertEquals(targetAttempt, statusPolls)
            assertEquals(targetAttempt * MediaUploader.POLL_INTERVAL_MS, currentTime)
        } finally {
            http.close()
        }
    }

    @Test
    fun accepted202TimesOutAfter20AttemptsUsingVirtualTime() = runTest {
        var statusPolls = 0
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> respond(
                        """{"data":{"upload_id":"job-slow","upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-slow"}}""",
                        headers = jsonHeaders,
                    )
                    "/upload" -> respond("""{"accepted":true}""", status = HttpStatusCode.Accepted, headers = jsonHeaders)
                    "/v3/uploads/status/job-slow" -> {
                        statusPolls++
                        respond("""{"data":{"ready":false}}""", headers = jsonHeaders)
                    }
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val failure =
                assertIs<AppResult.Failure<AppError>>(
                    repo(http).uploadImage(fakeJpeg, UploadPurpose.Message),
                )
            assertIs<AppError.Network.Timeout>(failure.error)
            assertEquals(MediaUploader.MAX_POLL_ATTEMPTS, statusPolls)
            assertEquals(MediaUploader.MAX_POLL_ATTEMPTS * MediaUploader.POLL_INTERVAL_MS, currentTime)
        } finally {
            http.close()
        }
    }

    @Test
    fun cdnMultipartUsesUploadTokenBearerNeverUserJwt() = runTest {
        val userJwt = "user-account-jwt-secret"
        val uploadToken = "scoped-cdn-upload-token"
        var permitAuth: String? = null
        var cdnAuth: String? = null
        var statusAuth: String? = null

        val http =
            mockClient(userJwt = userJwt) { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> {
                        permitAuth = req.headers[HttpHeaders.Authorization]
                        respond(
                            permitJson(uploadToken = uploadToken, uploadId = "job-auth"),
                            headers = jsonHeaders,
                        )
                    }
                    "/upload" -> {
                        cdnAuth = req.headers[HttpHeaders.Authorization]
                        assertEquals(listOf("Bearer $uploadToken"), req.headers.getAll(HttpHeaders.Authorization))
                        respond("""{"accepted":true}""", status = HttpStatusCode.Accepted, headers = jsonHeaders)
                    }
                    "/v3/uploads/status/job-auth" -> {
                        statusAuth = req.headers[HttpHeaders.Authorization]
                        respond(
                            """{"data":{"ready":true,"url":"https://cdn.oblien.com/a.jpg","file_id":"file-auth"}}""",
                            headers = jsonHeaders,
                        )
                    }
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val uploaded =
                assertIs<AppResult.Success<UploadedMedia>>(
                    repo(http).uploadImage(fakeJpeg, UploadPurpose.Avatar),
                ).value
            assertEquals("file-auth", uploaded.mediaUploadId)
            assertEquals("Bearer $userJwt", permitAuth)
            assertEquals("Bearer $uploadToken", cdnAuth)
            assertFalse(cdnAuth.orEmpty().contains(userJwt))
            assertEquals("Bearer $userJwt", statusAuth)
        } finally {
            http.close()
        }
    }

    @Test
    fun accepted202WithoutUploadIdFailsCleanly() = runTest {
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> respond(
                        """{"data":{"upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-no-id"}}""",
                        headers = jsonHeaders,
                    )
                    "/upload" -> respond("""{"accepted":true}""", status = HttpStatusCode.Accepted, headers = jsonHeaders)
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val failure =
                assertIs<AppResult.Failure<AppError>>(
                    repo(http).uploadImage(fakeJpeg, UploadPurpose.Message),
                )
            assertIs<AppError.Network.Serialization>(failure.error)
        } finally {
            http.close()
        }
    }

    @Test
    fun nullFileIdInCdnReceiptIsRejected() = runTest {
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> respond(
                        """{"data":{"upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-null"}}""",
                        headers = jsonHeaders,
                    )
                    "/upload" -> respond(
                        """{"success":true,"url":"https://cdn.oblien.com/img.jpg","file_id":null}""",
                        headers = jsonHeaders,
                    )
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val failure =
                assertIs<AppResult.Failure<AppError>>(
                    repo(http).uploadImage(fakeJpeg, UploadPurpose.Message),
                )
            assertIs<AppError.Network.Serialization>(failure.error)
        } finally {
            http.close()
        }
    }

    @Test
    fun uploadPngSkipsDownscalerAndPreservesDrawingMediaType() = runTest {
        var downscalerCalled = false
        val downscaler =
            ImageDownscaler { bytes, _, _ ->
                downscalerCalled = true
                bytes
            }
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> {
                        val file =
                            Json
                                .parseToJsonElement((req.body as TextContent).text)
                                .jsonObject
                                .getValue("file")
                                .jsonObject
                        assertEquals("image/png", file.getValue("mime").jsonPrimitive.content)
                        respond(
                            """{"data":{"upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-png"}}""",
                            headers = jsonHeaders,
                        )
                    }
                    "/upload" -> respond(
                        """{"success":true,"url":"https://cdn.oblien.com/draw.png","file_id":"file-draw"}""",
                        headers = jsonHeaders,
                    )
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val uploaded =
                assertIs<AppResult.Success<UploadedMedia>>(
                    repo(http, downscaler = downscaler).uploadPng(fakePng, isDrawing = true, forReply = false),
                ).value
            assertFalse(downscalerCalled)
            assertEquals("draw", uploaded.mediaType)
            assertEquals("file-draw", uploaded.mediaUploadId)
        } finally {
            http.close()
        }
    }

    @Test
    fun injectedDelayFnReceivesExact1500msIntervals() = runTest {
        val delays = mutableListOf<Long>()
        var polls = 0
        val http =
            mockClient { req ->
                when (req.url.encodedPath) {
                    "/v3/uploads/permit" -> respond(
                        """{"data":{"upload_id":"job-delay","upload_url":"https://cdn.oblien.com/upload","upload_token":"permit-d"}}""",
                        headers = jsonHeaders,
                    )
                    "/upload" -> respond("""{"accepted":true}""", status = HttpStatusCode.Accepted, headers = jsonHeaders)
                    "/v3/uploads/status/job-delay" -> {
                        polls++
                        if (polls < 3) {
                            respond("""{"data":{"ready":false}}""", headers = jsonHeaders)
                        } else {
                            respond(
                                """{"data":{"ready":true,"url":"https://cdn.oblien.com/ok.jpg","file_id":"file-ok"}}""",
                                headers = jsonHeaders,
                            )
                        }
                    }
                    else -> error("Unexpected request: ${req.url}")
                }
            }
        try {
            val uploaded =
                assertIs<AppResult.Success<UploadedMedia>>(
                    repo(http, delayFn = { millis -> delays += millis }).uploadImage(fakeJpeg, UploadPurpose.Message),
                ).value
            assertEquals("file-ok", uploaded.mediaUploadId)
            assertEquals(listOf(1_500L, 1_500L, 1_500L), delays)
        } finally {
            http.close()
        }
    }
}
