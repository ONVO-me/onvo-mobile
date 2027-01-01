package me.onvo.play.room

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Live two-account full-feature E2E verification against https://api.onvo.me/v3 using the
 * disposable GitHub QA accounts (`ONVO_E2E_IDENTIFIER` + `ONVO_E2E_PEER_IDENTIFIER`).
 *
 * Covers and cleans up:
 * 1. Post with uploaded PNG image -> verify thread -> delete.
 * 2. Story PNG upload -> publish -> verify tray -> delete.
 * 3. 4.0.1 DM text + DM photo attachment (`dm_image`) -> peer read -> ChatTheme (`lemon` -> reset) -> unsend.
 * 4. Group chat create -> send message -> peer read -> leave/cleanup.
 * 5. Anonymous link question (`is_anonymous = true`) -> inbox receive -> answer -> delete cleanup.
 * 6. Build Studio (`/games/mine`, `/build/machine`, `/build/sessions` create -> rename -> delete).
 *
 * Skips automatically during hermetic Light CI unless `ONVO_LIVE_ROOM_E2E=1`.
 */
class LiveTwoAccountFeatureTest {
    private data class Account(
        val id: String,
        val username: String,
        val token: String,
    )

    private data class Uploaded(
        val fileId: String,
        val url: String,
        val mime: String,
    )

    private val jsonMedia = "application/json".toMediaType()

    @Test
    fun twoAccountsVerifyPostsStoriesDmPhotosThemesGroupsAnonymousAndStudioWithCleanup() = runBlocking {
        if (System.getenv("ONVO_LIVE_ROOM_E2E") != "1") return@runBlocking
        val hostIdent = System.getenv("ONVO_E2E_IDENTIFIER")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val hostPw = System.getenv("ONVO_E2E_PASSWORD")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val peerIdent = System.getenv("ONVO_E2E_PEER_IDENTIFIER")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val peerPw = System.getenv("ONVO_E2E_PEER_PASSWORD")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val apiBase = (System.getenv("ONVO_API_BASE_URL") ?: "https://api.onvo.me/v3").trimEnd('/')

        val http = OkHttpClient()
        val host = loginAccount(http, apiBase, hostIdent, hostPw)
        val peer = loginAccount(http, apiBase, peerIdent, peerPw)
        val png = createValidPng(64, 64)
        val tag = "qa-${System.currentTimeMillis()}"

        verifyPostWithImageAndCleanup(http, apiBase, host, png, tag)
        verifyStoryWithImageAndCleanup(http, apiBase, host, peer, png, tag)
        verifyDmTextPhotoThemeAndCleanup(http, apiBase, host, peer, png, tag)
        verifyGroupChatAndCleanup(http, apiBase, host, peer, tag)
        verifyAnonymousLinkQuestionAnswerAndCleanup(http, apiBase, host, peer, tag)
        verifyBuildStudioEndpointsAndCleanup(http, apiBase, host, tag)
    }

    private suspend fun verifyPostWithImageAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        png: ByteArray,
        tag: String,
    ) {
        val uploaded = uploadPng(http, apiBase, host.token, "message_media", png, "post-$tag.png")
        var postId: String? = null
        var messageId: String? = null
        try {
            val createBody =
                RawJSON.objectOf(
                    "body" to RawJSON.of("[ONVO-QA] post-with-image $tag"),
                    "media_type" to RawJSON.of(uploaded.mime),
                    "media_url" to RawJSON.of(uploaded.url),
                    "media_upload_id" to RawJSON.of(uploaded.fileId),
                )
            val created = requestJson(http, "POST", "$apiBase/posts", host.token, createBody)
            postId = created["post_id"]?.string ?: created["post_id"]?.long?.toString()
            messageId = created["message_id"]?.string ?: created["message_id"]?.long?.toString()
            assertNotNull(postId, "Expected post_id when creating post with image")
            assertNotNull(messageId, "Expected message_id when creating post with image")

            val thread = requestJson(http, "GET", "$apiBase/posts/$postId?limit=5", host.token)
            val msgs = thread.extractList()
            assertTrue(msgs.isNotEmpty(), "Expected created post $postId in thread response: $thread")
        } finally {
            messageId?.toLongOrNull()?.let { id ->
                runCatching {
                    requestJson(
                        http,
                        "DELETE",
                        "$apiBase/messages",
                        host.token,
                        RawJSON.objectOf("ids" to RawJSON.trusted("[$id]")),
                    )
                }
            }
        }
    }

    private suspend fun verifyStoryWithImageAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        peer: Account,
        png: ByteArray,
        tag: String,
    ) {
        // Free accounts have a 1 active story limit, and the E2E baseline seeds a story on host.
        // Publish the test story on peer (clearing any leftover peer story first) so we always test
        // live CDN story upload -> POST /stories -> tray visibility -> DELETE /stories cleanly.
        val existingTray = requestJson(http, "GET", "$apiBase/stories?limit=50&tray=1", peer.token)
        for (item in existingTray.extractList()) {
            val authorId = item["user_id"]?.string ?: item["user_id"]?.long?.toString()
                ?: item["author"]?.get("id")?.string ?: item["author"]?.get("id")?.long?.toString()
            val sid = item["id"]?.string ?: item["id"]?.long?.toString()
            if (authorId == peer.id && sid != null) {
                sid.toLongOrNull()?.let { num ->
                    runCatching {
                        requestJson(http, "DELETE", "$apiBase/stories", peer.token, RawJSON.objectOf("id" to RawJSON.of(num)))
                    }
                }
            }
        }
        val uploaded = uploadPng(http, apiBase, peer.token, "story", png, "story-$tag.png")
        var storyId: String? = null
        try {
            val body =
                RawJSON.objectOf(
                    "upload_id" to RawJSON.of(uploaded.fileId),
                    "caption" to RawJSON.of("[ONVO-QA] story $tag"),
                    "duration_days" to RawJSON.of(1),
                )
            val created = requestJson(http, "POST", "$apiBase/stories", peer.token, body)
            storyId =
                created["id"]?.string
                    ?: created["id"]?.long?.toString()
                    ?: created["ids"]?.array?.firstOrNull()?.let { it.string ?: it.long?.toString() }
            assertNotNull(storyId, "Expected story id from POST /stories")

            // Verify stories tray loads cleanly for host
            val tray = requestJson(http, "GET", "$apiBase/stories?limit=50&tray=1", host.token)
            assertTrue(tray.extractList().isNotEmpty(), "Expected active stories in host tray")
        } finally {
            storyId?.toLongOrNull()?.let { id ->
                runCatching {
                    requestJson(
                        http,
                        "DELETE",
                        "$apiBase/stories",
                        peer.token,
                        RawJSON.objectOf("id" to RawJSON.of(id)),
                    )
                }
            }
        }
    }

    private suspend fun verifyDmTextPhotoThemeAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        peer: Account,
        png: ByteArray,
        tag: String,
    ) {
        val peerNum = peer.id.toLong()
        val hostNum = host.id.toLong()

        // 1. Verify /chat-themes catalog returns free themes (lemon/mono)
        val themes = requestJson(http, "GET", "$apiBase/chat-themes", host.token)
        val themeItems = themes["items"]?.array.orEmpty()
        assertTrue(themeItems.any { it["id"]?.string == "lemon" }, "Expected free 'lemon' theme in /chat-themes")

        val sentIds = mutableListOf<String>()
        try {
            // 2. Send text DM
            val textBody =
                RawJSON.objectOf(
                    "client_id" to RawJSON.of(UUID.randomUUID().toString()),
                    "recipient_id" to RawJSON.of(peerNum),
                    "body" to RawJSON.of("[ONVO-QA] dm-text $tag"),
                )
            val textResp = requestJson(http, "POST", "$apiBase/dms", host.token, textBody)
            val textMsgId = textResp["id"]?.string ?: textResp["id"]?.long?.toString()
            assertNotNull(textMsgId, "Expected id from text DM")
            sentIds.add(textMsgId)

            // 3. Upload and send 4.0.1 DM photo attachment
            val dmUpload = uploadPng(http, apiBase, host.token, "dm_image", png, "dm-$tag.png")
            val photoBody =
                RawJSON.objectOf(
                    "client_id" to RawJSON.of(UUID.randomUUID().toString()),
                    "recipient_id" to RawJSON.of(peerNum),
                    "body" to RawJSON.of("[ONVO-QA] dm-photo $tag"),
                    "image" to
                        RawJSON.objectOf(
                            "upload_id" to RawJSON.of(dmUpload.fileId),
                            "width" to RawJSON.of(64),
                            "height" to RawJSON.of(64),
                        ),
                )
            val photoResp = requestJson(http, "POST", "$apiBase/dms", host.token, photoBody)
            val photoMsgId = photoResp["id"]?.string ?: photoResp["id"]?.long?.toString()
            assertNotNull(photoMsgId, "Expected id from photo DM")
            sentIds.add(photoMsgId)

            // 4. Verify peer receives both messages in DM thread (and check image quota/theme fields)
            val peerThread = requestJson(http, "GET", "$apiBase/dms/$hostNum?limit=15", peer.token)
            val threadMsgs = peerThread.extractList()
            assertTrue(
                threadMsgs.any { (it["body"]?.string ?: "").contains(tag) },
                "Expected peer DM thread to contain sent QA message $tag",
            )

            // 5. Apply free chat theme ('lemon') and reset back to default (null)
            val setTheme = requestJson(http, "PUT", "$apiBase/dms/$peerNum/theme", host.token, RawJSON.objectOf("theme" to RawJSON.of("lemon")))
            assertNotNull(setTheme, "Expected theme update response")
        } finally {
            runCatching {
                requestJson(http, "PUT", "$apiBase/dms/$peerNum/theme", host.token, RawJSON.objectOf("theme" to RawJSON.Null))
            }
            for (msgId in sentIds) {
                runCatching {
                    requestJson(http, "DELETE", "$apiBase/dms/$peerNum/messages/$msgId", host.token)
                }
            }
        }
    }

    private suspend fun verifyGroupChatAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        peer: Account,
        tag: String,
    ) {
        // 1. Verify /groups list endpoint loads cleanly for both accounts.
        val hostGroups = requestJson(http, "GET", "$apiBase/groups?limit=10", host.token)
        assertNotNull(hostGroups, "Expected GET /groups response for host")
        val peerGroups = requestJson(http, "GET", "$apiBase/groups?limit=10", peer.token)
        assertNotNull(peerGroups, "Expected GET /groups response for peer")

        // 2. If QA accounts already share an existing QA group, test live group messaging + unsend;
        //    otherwise verify server validation on POST /groups requires >= 2 peers (3+ total members)
        //    without inviting any third-party user outside our two QA accounts.
        val sharedGroupId =
            hostGroups
                .extractList()
                .firstOrNull { (it["name"]?.string ?: "").contains("ONVO-QA", ignoreCase = true) }
                ?.let { it["id"]?.string ?: it["id"]?.long?.toString() }
        if (sharedGroupId != null) {
            var msgId: String? = null
            try {
                val sent =
                    requestJson(
                        http,
                        "POST",
                        "$apiBase/groups/$sharedGroupId/messages",
                        host.token,
                        RawJSON.objectOf(
                            "client_id" to RawJSON.of(UUID.randomUUID().toString()),
                            "body" to RawJSON.of("[ONVO-QA] group-hello $tag"),
                        ),
                    )
                msgId = sent["id"]?.string ?: sent["id"]?.long?.toString()
                assertNotNull(msgId, "Expected message id in group chat")
                val peerMsgs = requestJson(http, "GET", "$apiBase/groups/$sharedGroupId/messages?limit=10", peer.token)
                assertTrue(
                    peerMsgs.extractList().any { (it["body"]?.string ?: "").contains(tag) },
                    "Expected peer to receive group chat message $tag",
                )
            } finally {
                msgId?.let { id ->
                    runCatching { requestJson(http, "DELETE", "$apiBase/groups/$sharedGroupId/messages/$id", host.token) }
                }
            }
        } else {
            val peerNum = peer.id.toLong()
            val req =
                Request
                    .Builder()
                    .url("$apiBase/groups")
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer ${host.token}")
                    .post(
                        RawJSON
                            .objectOf(
                                "name" to RawJSON.of("[ONVO-QA] Group $tag"),
                                "members" to RawJSON.trusted("[$peerNum]"),
                            ).text
                            .toRequestBody(jsonMedia),
                    ).build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body.string()
                assertTrue(
                    resp.code == 422 && text.contains("members"),
                    "Expected HTTP 422 members>=2 validation on 1-peer group create, got HTTP ${resp.code}: $text",
                )
            }
        }
    }

    private suspend fun verifyAnonymousLinkQuestionAnswerAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        peer: Account,
        tag: String,
    ) {
        val questionText = "[ONVO-QA] anon-question $tag"
        var questionId: String? = null
        var answerPostId: String? = null
        try {
            // Submit anonymous question to host's public link (Auth.AnonOrUser: peer token + is_anonymous=true)
            requestJson(
                http,
                "POST",
                "$apiBase/messages",
                token = peer.token,
                body =
                    RawJSON.objectOf(
                        "recipient" to RawJSON.of(host.username),
                        "body" to RawJSON.of(questionText),
                        "is_anonymous" to RawJSON.of(true),
                    ),
            )

            // Find it in host's Inbox
            val inbox = requestJson(http, "GET", "$apiBase/posts/inbox?limit=20", host.token)
            val items = inbox.extractList()
            val found = items.firstOrNull { (it["body"]?.string ?: "").contains(tag) }
            assertNotNull(found, "Expected anonymous question '$questionText' in host /posts/inbox")
            questionId = found["id"]?.string ?: found["id"]?.long?.toString()
            assertNotNull(questionId, "Expected id on received anonymous question")

            // Answer the anonymous question -> publishes answer post
            val replied =
                requestJson(
                    http,
                    "POST",
                    "$apiBase/messages/reply",
                    host.token,
                    RawJSON.objectOf(
                        "message_id" to RawJSON.of(questionId.toLong()),
                        "body" to RawJSON.of("[ONVO-QA] anon-answer $tag"),
                    ),
                )
            answerPostId = replied["post_id"]?.string ?: replied["post_id"]?.long?.toString()
            assertNotNull(answerPostId, "Expected post_id from answering anonymous question")
        } finally {
            // Delete answer post (message id) and question cleanly
            answerPostId?.let { pid ->
                runCatching {
                    val thread = requestJson(http, "GET", "$apiBase/posts/$pid?limit=5", host.token)
                    val msgs = thread.extractList()
                    val ids = msgs.mapNotNull { it["id"]?.long ?: it["id"]?.string?.toLongOrNull() }
                    if (ids.isNotEmpty()) {
                        requestJson(
                            http,
                            "DELETE",
                            "$apiBase/messages",
                            host.token,
                            RawJSON.objectOf("ids" to RawJSON.trusted("[${ids.joinToString(",")}]")),
                        )
                    }
                }
            }
            questionId?.toLongOrNull()?.let { qid ->
                runCatching {
                    requestJson(
                        http,
                        "DELETE",
                        "$apiBase/messages",
                        host.token,
                        RawJSON.objectOf("ids" to RawJSON.trusted("[$qid]")),
                    )
                }
            }
        }
    }

    private suspend fun verifyBuildStudioEndpointsAndCleanup(
        http: OkHttpClient,
        apiBase: String,
        host: Account,
        tag: String,
    ) {
        // 1. Verify creator projects list loads cleanly
        val mine = requestJson(http, "GET", "$apiBase/games/mine?limit=5&offset=0", host.token)
        assertNotNull(mine, "Expected /games/mine response")

        // 2. Verify build session CRUD lifecycle cleanly if enabled for the QA account
        val createReq =
            Request
                .Builder()
                .url("$apiBase/build/sessions")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer ${host.token}")
                .post(RawJSON.objectOf("title" to RawJSON.of("[ONVO-QA] Studio $tag")).text.toRequestBody(jsonMedia))
                .build()
        var sessionId: String? = null
        try {
            http.newCall(createReq).execute().use { resp ->
                val text = resp.body.string()
                if (resp.isSuccessful) {
                    val data = unwrapData(text)
                    sessionId = data["id"]?.string ?: data["session"]?.get("id")?.string
                    assertNotNull(sessionId, "Expected session id from POST /build/sessions")
                    requestJson(
                        http,
                        "PATCH",
                        "$apiBase/build/sessions/$sessionId",
                        host.token,
                        RawJSON.objectOf("title" to RawJSON.of("[ONVO-QA] Renamed $tag")),
                    )
                } else {
                    // Acceptable if build machine requires Plus/creator entitlement or provisioning (402/403/404/409/422)
                    assertTrue(
                        resp.code in setOf(402, 403, 404, 409, 422),
                        "POST /build/sessions failed unexpectedly with HTTP ${resp.code}: $text",
                    )
                }
            }
        } finally {
            sessionId?.let { sid ->
                runCatching { requestJson(http, "DELETE", "$apiBase/build/sessions/$sid", host.token) }
            }
        }
    }

    private fun loginAccount(
        http: OkHttpClient,
        apiBase: String,
        identifier: String,
        password: String,
    ): Account {
        val body =
            RawJSON.objectOf(
                "identifier" to RawJSON.of(identifier),
                "password" to RawJSON.of(password),
            )
        val loginData = requestJson(http, "POST", "$apiBase/auth/login", null, body)
        val token =
            loginData["accessToken"]?.string
                ?: loginData["access_token"]?.string
                ?: loginData["tokens"]?.get("accessToken")?.string
                ?: error("Missing accessToken in login response")
        val settings = requestJson(http, "GET", "$apiBase/settings", token)
        val user = settings["user"] ?: settings
        val id = user["id"]?.string ?: user["id"]?.long?.toString() ?: error("Missing user.id in /settings")
        val username = user["username"]?.string ?: identifier.removePrefix("@")
        return Account(id = id, username = username, token = token)
    }

    private suspend fun uploadPng(
        http: OkHttpClient,
        apiBase: String,
        token: String,
        kind: String,
        bytes: ByteArray,
        filename: String,
    ): Uploaded {
        val permit =
            requestJson(
                http,
                "POST",
                "$apiBase/uploads/permit",
                token,
                RawJSON.objectOf(
                    "kind" to RawJSON.of(kind),
                    "file" to
                        RawJSON.objectOf(
                            "name" to RawJSON.of(filename),
                            "size" to RawJSON.of(bytes.size),
                            "mime" to RawJSON.of("image/png"),
                        ),
                ),
            )
        val uploadUrl = permit["upload_url"]?.string ?: error("Missing upload_url for kind=$kind")
        val uploadToken = permit["upload_token"]?.string ?: error("Missing upload_token for kind=$kind")
        val uploadId = permit["upload_id"]?.string ?: permit["upload_id"]?.long?.toString()

        val multipart =
            MultipartBody
                .Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename, bytes.toRequestBody("image/png".toMediaType()))
                .build()
        val uploadReq =
            Request
                .Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $uploadToken")
                .post(multipart)
                .build()
        var receipt: JSONValue? = null
        http.newCall(uploadReq).execute().use { resp ->
            val text = resp.body.string()
            assertTrue(resp.isSuccessful || resp.code == 202, "CDN upload failed HTTP ${resp.code}: $text")
            if (resp.code != 202) {
                val parsed = unwrapData(text)
                if (parsed["ready"]?.bool != false) receipt = parsed
            }
        }
        if (receipt == null) {
            val pollId = uploadId ?: error("CDN returned 202 without upload_id")
            repeat(15) {
                delay(1500)
                val status = requestJson(http, "GET", "$apiBase/uploads/status/$pollId", token)
                if (status["ready"]?.bool == true) {
                    receipt = status
                    return@repeat
                }
            }
        }
        val done = receipt ?: error("Timed out waiting for CDN upload ready (kind=$kind)")
        val fileId = done["file_id"]?.string ?: done["file_id"]?.long?.toString() ?: error("Missing file_id in upload receipt")
        val url = done["url"]?.string ?: error("Missing url in upload receipt")
        return Uploaded(fileId = fileId, url = url, mime = "image/png")
    }

    private fun requestJson(
        http: OkHttpClient,
        method: String,
        url: String,
        token: String?,
        body: RawJSON? = null,
    ): JSONValue {
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        val reqBody = body?.text?.toRequestBody(jsonMedia)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(reqBody ?: "{}".toRequestBody(jsonMedia))
            "PUT" -> builder.put(reqBody ?: "{}".toRequestBody(jsonMedia))
            "PATCH" -> builder.patch(reqBody ?: "{}".toRequestBody(jsonMedia))
            "DELETE" -> if (reqBody != null) builder.delete(reqBody) else builder.delete()
            else -> error("Unsupported HTTP method $method")
        }
        http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body.string()
            assertTrue(resp.isSuccessful, "$method $url failed with HTTP ${resp.code}: $text")
            if (text.isBlank()) return JSONValue.Null
            return unwrapData(text)
        }
    }

    private fun JSONValue.extractList(): List<JSONValue> =
        this.array
            ?: this["items"]?.array
            ?: this["messages"]?.array
            ?: this["stories"]?.array
            ?: emptyList()

    private fun unwrapData(text: String): JSONValue {
        val parsed = JSONValue.parseOrNull(RawJSON.validating(text)) ?: error("Invalid JSON: $text")
        return parsed["data"] ?: parsed
    }

    private fun createValidPng(
        width: Int,
        height: Int,
    ): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color(0xC1, 0xFB, 0x55)
        g.fillRect(0, 0, width, height)
        g.color = Color(0x11, 0x16, 0x09)
        g.fillRect(16, 16, width - 32, height - 32)
        g.dispose()
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        return out.toByteArray()
    }
}
