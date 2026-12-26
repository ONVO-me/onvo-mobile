package me.onvo.data.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.data.TestServer
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.json
import me.onvo.data.text
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatRestriction
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind

internal object Recording {
    private fun read(name: String) = checkNotNull(javaClass.getResource("/fixtures/$name.json")) { name }.readText()

    fun data(name: String): JsonRow = JsonRow(
        ApiJson
            .parseToJsonElement(read(name))
            .jsonObject
            .getValue("data")
            .jsonObject,
    )

    fun row(text: String): JsonRow = JsonRow(ApiJson.parseToJsonElement(text).jsonObject)

    private val requests by lazy { ApiJson.parseToJsonElement(read("requests-chats")).jsonObject }

    class Request(
        val method: String,
        val path: String,
        val body: JsonElement?,
    )

    fun request(name: String): Request = requests.getValue(name).jsonObject.let {
        Request(it.getValue("method").jsonPrimitive.content, "/v3" + it.getValue("path").jsonPrimitive.content, it["body"])
    }
}

/** Answers and requests of the real server, recorded with invented accounts. */
class ChatRecordingsTest {
    @Test
    fun directChats() {
        val list = Recording.data("chats/direct-list").list("items") { it.directChat() }
        assertEquals(listOf("330", "323", "321", "318", "317", "315", "314"), list.map { it.lastMessage.id })
        assertEquals("mosslight", list[0].lastMessage.game?.id)
        val games = Recording.data("chats/direct-list-games").list("items") { it.directChat() }
        assertEquals(
            GameShareKind.Room,
            games
                .single()
                .lastMessage.game
                ?.kind,
        )
        val groups = Recording.data("chats/group-list").list("items") { it.groupChat() }
        assertEquals("3", groups.single().lastMessage?.id)
        assertTrue(groups.single().count > 1)
        assertNotNull(groups.single().updatedAt)
    }

    @Test
    fun aDirectThread() {
        val page = Recording.data("chats/direct-thread").directPage()
        assertEquals(8, page.items.size)
        assertFalse(page.hasMore)
        assertEquals(false, page.direct?.peerUnavailable)
        assertNull(page.direct?.restriction)
        assertNull(Recording.data("chats/direct-thread-page-2").directPage().direct, "Only the first page has the state")
        assertNotNull(Recording.data("chats/direct-thread-page-2").directPage().cursor)

        val rich = Recording.data("chats/direct-thread-rich").directPage()
        assertEquals("3", rich.revision)
        assertTrue(rich.items[0].removed)
        assertEquals(GameShareKind.Room, rich.items[1].game?.kind)
        assertEquals(GameShareKind.Invite, rich.items[2].game?.kind)
        assertEquals("❤️", rich.items[4].myReaction)
        assertEquals("379", rich.items[4].reply?.id)
        assertNotNull(rich.items[5].editedAt)
        assertTrue(rich.items.none { it.hasOtherAttachment })
    }

    @Test
    fun aGroupThread() {
        val page = Recording.data("chats/group-thread-rich").groupPage()
        val group = assertNotNull(page.group)
        assertTrue(group.members.any { it.id == group.ownerId })
        assertEquals(
            "leo",
            page.items
                .last()
                .mentions
                .single()
                .username,
        )
        assertEquals("5", page.items[1].reply?.id)
    }

    @Test
    fun theStateOfAChat() {
        val gone = Recording.row("""{"items":[],"has_more":false,"muted":false,"revision":"0"}""").directPage()
        assertEquals(true, gone.direct?.peerUnavailable)
        val refused = Recording.row("""{"items":[],"has_more":false,"revision":"3","restriction":"moon"}""").directPage()
        assertEquals(ChatRestriction.Other, refused.direct?.restriction)
        assertEquals(false, refused.direct?.peerUnavailable)
        assertFailsWith<IllegalArgumentException> { Recording.row("""{"revision":"3"}""").directPage() }
    }

    /** `media_url` of a chat is any text the sender chose. */
    @Test
    fun foreignAttachments() {
        val message =
            Recording
                .row(
                    """{"id":"1","sender_id":"2","media_type":"image","media_url":"https://x.test/a.png","media":"old",
              "created_at":"2026-12-24T19:31:10.000Z"}""",
                ).chatMessage()
        assertTrue(message.hasOtherAttachment)
        assertNull(message.game)
        assertFailsWith<IllegalArgumentException> { Recording.row("""{"id":"1","sender_id":"2"}""").chatMessage() }
    }

    /** One broken row must not cost the list. */
    @Test
    fun aBrokenRowCostsItself() {
        val list =
            Recording
                .row(
                    """{"items":[{"peer":null},{"peer":{"id":"2","username":"maya"},"last_message":
              {"id":"1","sender_id":"2","body":"Hi","created_at":"2026-12-24T19:31:10.000Z"}}]}""",
                ).list("items") { it.directChat() }
        assertEquals(listOf("1"), list.map { it.lastMessage.id })
    }

    @Test
    fun requests() = runTest {
        val server = TestServer(StandardTestDispatcher(testScheduler)) { json("""{"data":{"id":"1"}}""") }
        server.signIn()
        val api = ChatsApi(server.api)
        val now = Instant.parse("2026-12-24T12:00:00Z")

        suspend fun same(
            name: String,
            call: suspend () -> Unit,
        ) {
            call()
            val sent = server.requests.last()
            val recorded = Recording.request("chats/$name")
            assertEquals(recorded.method, sent.method.value, name)
            assertEquals(recorded.path, sent.url.encodedPath, name)
            val body = sent.text().takeIf { it.isNotEmpty() }?.let(ApiJson::parseToJsonElement)
            assertEquals(recorded.body, body, name)
        }

        suspend fun sends(
            name: String,
            chat: ChatID,
            text: String?,
            game: GameRef? = null,
            reply: String? = null,
        ) = same(name) {
            val quote = reply?.let { ChatQuote(it, "2", null, null, null) }
            val id =
                Recording
                    .request("chats/$name")
                    .body
                    ?.jsonObject
                    ?.getValue("client_id")
                    ?.jsonPrimitive
                    ?.content
                    .orEmpty()
            api.send(OutboxMessage.to(chat, text.orEmpty(), game, quote, createdAt = now).copy(id = id))
        }
        val direct = ChatID.Direct("3")
        val other = ChatID.Direct("10")
        val group = ChatID.Group("4")
        val room = GameRef("slipstream", GameShareKind.Room, room = "000045a4212cf8547bce")
        sends("write-direct-send", direct, "Are you around tonight?")
        sends("write-direct-game", other, null, GameRef("slipstream", GameShareKind.Game))
        sends("write-direct-invite", direct, "Laps?", GameRef("slipstream", GameShareKind.Invite))
        sends("write-direct-room", other, "Your seat is ready", room)
        sends("write-direct-reply", other, "After eight, yes.", reply = "379")
        sends("write-group-send", group, "New level is up. @leo first run?")
        sends("write-group-reply", group, "On it.", reply = "5")
        sends("write-group-room", group, "Meet me here after", room)
        same("write-direct-edit") { api.change(direct, "379", ChatChange.Edit("Are you around tonight, around nine?")) }
        same("write-direct-react") { api.change(direct, "380", ChatChange.React("❤️")) }
        same("write-direct-delete") { api.change(direct, "384", ChatChange.Unsend) }
        same("write-direct-mute") { api.setMuted(direct, true) }
        same("write-direct-read") { api.markRead(other, "9") }
        assertEquals(
            "through=9",
            server.requests
                .last()
                .url.encodedQuery,
        )
        same("write-group-edit") { api.change(group, "5", ChatChange.Edit("The new level is up. @leo first run?")) }
        same("write-group-react") { api.change(group, "5", ChatChange.React("🔥")) }
        same("write-group-mute") { api.setMuted(group, true) }
        same("write-group-read") { api.markRead(group, "7") }
        same("write-group-create") { api.createGroup("Late trams", listOf("3", "6")) }
        same("write-group-members-add") { api.addMembers("4", listOf("8")) }
        same("write-group-member-remove") { api.removeMember("4", "8") }
        api.change(group, "5", ChatChange.React(null))
        assertEquals("""{"emoji":null}""", server.requests.last().text(), "The server asks for an explicit null")
    }
}
