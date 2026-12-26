package me.onvo.data.chats

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.onvo.data.TestServer
import me.onvo.data.api.ApiJson
import me.onvo.data.api.json
import me.onvo.data.bearer
import me.onvo.data.json
import me.onvo.data.text

/**
 * The parts of the chat API that the outbox and an open chat depend on, in memory. It keeps
 * messages, recognizes a repeated `client_id`, and can lose answers on purpose. There is one direct
 * chat with account 2, and group 7 with the same messages.
 */
internal class ChatServer(
    dispatcher: CoroutineDispatcher,
    private val now: () -> Instant,
) {
    sealed interface Trouble {
        data object Offline : Trouble

        data object LostAnswer : Trouble

        data class Status(
            val code: Int,
        ) : Trouble
    }

    private val messages = mutableListOf<MutableMap<String, Any?>>()
    private val known = HashMap<String, String>()
    private val troubles = ArrayDeque<Trouble>()
    private var revision = 0
    private var nextId = 1

    /** Method, path and body of every request, in order. */
    val requests = mutableListOf<String>()

    /** Who asked, by the token. */
    val senders = mutableListOf<String?>()
    var restriction: String? = null
    var isGone = false

    /** Messages of a silent block go nowhere. */
    var isSilent = false
    var members = mutableListOf("1" to "you", "2" to "maya", "3" to "leo")
    var owner = "1"
    var mentionId: String? = null
    var isOffline = false

    val http = TestServer(dispatcher) { receive(it) }

    fun trouble(vararg next: Trouble) {
        troubles += next
    }

    fun receive(
        text: String,
        from: String = "2",
        at: Instant = now(),
        mentions: List<Map<String, String>> = emptyList(),
    ): String = add(text, from, at, null, mentions)

    fun edit(
        id: String,
        text: String,
    ) {
        messages.first { it["id"] == id }.apply {
            put("body", text)
            put("edited_at", now().toString())
        }
        revision += 1
    }

    val bodies: List<String> get() = messages.map { it["body"] as String }

    fun count(start: String) = requests.count { it.startsWith(start) }

    private suspend fun MockRequestHandleScope.receive(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath.removePrefix("/v3/")
        val method = request.method.value
        val body = request.text().takeIf { it.isNotEmpty() }?.let { ApiJson.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())
        val note = body.text("body") ?: body.text("through") ?: request.url.parameters["through"]
        requests += listOfNotNull(method, path, note).joinToString(" ")
        senders += request.bearer
        if (isOffline) throw IOException("No connection")
        when (val trouble = if (method == "GET") null else troubles.removeFirstOrNull()) {
            Trouble.Offline -> throw IOException("No connection")
            is Trouble.Status -> return json(TestServer.refusal("x"), trouble.code)
            Trouble.LostAnswer -> {
                answer(method, path, request, body)
                throw IOException("Lost")
            }
            null -> Unit
        }
        val answer = answer(method, path, request, body) ?: return json(TestServer.refusal("not_found"), 404)
        return json(json(mapOf("data" to answer)).toString())
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.content

    private fun answer(
        method: String,
        path: String,
        request: HttpRequestData,
        body: JsonObject,
    ): Any? {
        val isGroup = path.startsWith("groups")
        if (isGone) return null
        return when {
            method == "POST" && (path == "dms" || path == "groups/7/messages") -> {
                val key = checkNotNull(body.text("client_id"))
                val id =
                    if (isSilent) {
                        "0"
                    } else {
                        known.getOrPut(
                            key,
                        ) { add(body.text("body").orEmpty(), "1", now(), body["media"], emptyList()) }
                    }
                mapOf("id" to id)
            }

            method == "GET" && (path == "dms/2" || path == "groups/7/messages") -> page(request, isGroup)
            method == "GET" && path == "groups" -> mapOf("items" to listOf(groupRow()), "has_more" to false)
            method == "GET" && path == "dms" -> mapOf("items" to listOfNotNull(directRow()), "has_more" to false)
            method == "POST" && path == "groups/7/members" -> {
                members += "4" to "nour"
                mapOf("ok" to true)
            }

            method == "DELETE" && path.startsWith("groups/7/members/") -> {
                members.removeAll { it.first == path.substringAfterLast('/') }
                mapOf("ok" to true)
            }

            method == "PATCH" -> {
                val id = path.substringAfterLast('/')
                if (messages.none { it["id"] == id }) return null
                edit(id, checkNotNull(body.text("body")))
                mapOf("ok" to true)
            }

            else -> mapOf("ok" to true)
        }
    }

    private fun groupRow() = mapOf(
        "id" to "7",
        "name" to "Crew",
        "count" to members.size,
        "unread" to 1,
        "mention_id" to mentionId,
        "updated_at" to now().toString(),
        "last_message" to messages.lastOrNull(),
    )

    private fun directRow() = messages.lastOrNull()?.let {
        mapOf("peer" to mapOf("id" to "2", "username" to "maya"), "last_message" to it, "unread" to 1, "muted" to false)
    }

    private fun page(
        request: HttpRequestData,
        isGroup: Boolean,
    ): Map<String, Any?> {
        val query = request.url.parameters
        val newest = messages.reversed()
        query["anchor"]?.let { anchor ->
            return envelope(newest.filter { it["id"] == anchor }.ifEmpty { return envelope(emptyList(), null, isGroup) }, null, isGroup)
        }
        val limit = query["limit"]?.toInt() ?: 30
        // The cursor is the number of messages above it, so counting starts at the oldest.
        val end = query["cursor"]?.toInt() ?: newest.size
        val items = newest.drop(newest.size - end).take(limit)
        val rest = end - items.size
        return envelope(items, rest.toString().takeIf { rest > 0 }, isGroup)
    }

    private fun envelope(
        items: List<Map<String, Any?>>,
        cursor: String?,
        isGroup: Boolean,
    ): Map<String, Any?> = buildMap {
        put("items", items)
        put("has_more", cursor != null)
        put("next_cursor", cursor)
        put("revision", revision.toString())
        if (isGroup) {
            val people = members.map { (id, name) -> mapOf("id" to id, "username" to name) }
            put("group", mapOf("id" to "7", "owner_id" to owner, "name" to "Crew", "muted" to false, "members" to people))
        } else {
            put("muted", false)
            put("restriction", restriction)
        }
    }

    private fun add(
        text: String,
        from: String,
        at: Instant,
        media: Any?,
        mentions: List<Map<String, String>>,
    ): String {
        val id = (nextId++).toString()
        val message =
            mutableMapOf<String, Any?>(
                "id" to id,
                "sender_id" to from,
                "recipient_id" to if (from == "1") "2" else "1",
                "body" to text,
                "removed" to false,
                "mentions" to mentions,
                "is_seen" to false,
                // Two messages never have the same time.
                "created_at" to maxOf(at, last?.plus(0.001.seconds) ?: at).also { last = it }.toString(),
            )
        if (media is JsonObject) {
            message["media_type"] = "game"
            message["media"] = JsonObject(media + ("title" to JsonPrimitive("Game")) + ("meta" to JsonObject(media - "type" - "id")))
        }
        messages += message
        return id
    }

    private var last: Instant? = null
}
