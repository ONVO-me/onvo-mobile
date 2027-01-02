package me.onvo.feature.player.session

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.play.contract.PersonalLinkPort
import me.onvo.play.contract.PlayError
import me.onvo.play.json.RawJSON

/**
 * The personal link an interactive game runs for, and every bridge command the game may ask about it.
 *
 * Mirrors `PersonalLinkDesk.swift`: nothing is written before the player explicitly confirms,
 * and only in response to a user gesture.
 */
@OptIn(ExperimentalUuidApi::class)
class PersonalLinkDesk(
    val game: Game,
    initialSpot: PersonalLinkSpot,
    private val links: LinksRepository,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    @Immutable
    data class Question(
        val id: String = Uuid.random().toString(),
        val kind: Kind,
        val title: String? = null,
    ) {
        enum class Kind { Create, Send }
    }

    @Immutable
    data class State(
        val spot: PersonalLinkSpot,
        val role: PersonalLinkPort.Role,
        val title: String? = null,
        val isPaused: Boolean = false,
        val count: Int = 0,
        val question: Question? = null,
        val madeAtMs: Long? = null,
        val isOutdated: Boolean = false,
    ) {
        val address: String? get() = spot.id?.let { PersonalLink.address(spot.game, it) }
    }

    private val current =
        MutableStateFlow(
            State(
                spot = initialSpot,
                role = if (initialSpot.id == null) PersonalLinkPort.Role.Setup else PersonalLinkPort.Role.Participate,
            ),
        )
    val state: StateFlow<State> = current.asStateFlow()

    val spot: PersonalLinkSpot get() = current.value.spot
    val role: PersonalLinkPort.Role get() = current.value.role
    val title: String? get() = current.value.title
    val address: String? get() = current.value.address

    private var questions = 0
    private var isWriting = false
    private var waiting: CompletableDeferred<Boolean>? = null
    private var retryPayload: String? = null
    private var retryId: String? = null
    private var preparedView: RawJSON? = null
    private var preparedAtMs: Long = 0L

    /** Notifies the running session whenever the player's role changes (e.g. after creating a link). */
    var onRole: (PersonalLinkPort.Role) -> Unit = {}

    /** Reads whose link this is before the page starts, so the page gets its role on first view. */
    suspend fun prepare() {
        val s = current.value.spot
        if (s.id == null) return
        val raw = run { links.read(s) }
        preparedView = take(raw)
        preparedAtMs = nowMs()
    }

    val port: PersonalLinkPort
        get() =
            PersonalLinkPort(role = role) { action, input, gesture ->
                answer(action, input, gesture)
            }

    fun decide(yes: Boolean) {
        current.update { it.copy(question = null) }
        waiting?.complete(yes)
        waiting = null
    }

    fun shared() {
        current.update { it.copy(madeAtMs = null) }
    }

    fun sawOutdated() {
        current.update { it.copy(isOutdated = false) }
    }

    fun cancel() {
        decide(false)
    }

    private suspend fun ask(
        kind: Question.Kind,
        title: String? = null,
    ): Boolean {
        waiting?.complete(false)
        val deferred = CompletableDeferred<Boolean>()
        waiting = deferred
        current.update { it.copy(question = Question(kind = kind, title = title)) }
        return try {
            deferred.await()
        } finally {
            if (waiting === deferred) {
                waiting = null
                current.update { it.copy(question = null) }
            }
        }
    }

    private suspend fun answer(
        action: String,
        input: RawJSON?,
        gesture: Boolean,
    ): RawJSON? =
        when (action) {
            "read" -> {
                val s = current.value.spot
                if (s.id == null) return RawJSON.Null
                val cached = preparedView
                if (cached != null) {
                    preparedView = null
                    if (nowMs() - preparedAtMs < 15_000L) return cached
                }
                val before = role
                val view = take(run { links.read(s) })
                if (role != before) {
                    onRole(role)
                    throw PlayError("session_changed")
                }
                view
            }
            "results" -> {
                if (role != PersonalLinkPort.Role.Manage) throw PlayError("forbidden")
                var before: Int? = null
                if (input != null && input != RawJSON.Null) {
                    val elem = parseElement(input.text) ?: throw PlayError("invalid_cursor")
                    val number = (elem as? JsonPrimitive)?.intOrNull ?: throw PlayError("invalid_cursor")
                    if (number < 1) throw PlayError("invalid_cursor")
                    before = number
                }
                RawJSON.trusted(run { links.results(current.value.spot, before) })
            }
            "create" -> {
                if (role != PersonalLinkPort.Role.Setup) throw PlayError("forbidden")
                write(creating = true, input = input, gesture = gesture)
            }
            "submit" -> {
                if (role != PersonalLinkPort.Role.Participate) throw PlayError("forbidden")
                write(creating = false, input = input, gesture = gesture)
            }
            else -> throw PlayError("forbidden")
        }

    private suspend fun write(
        creating: Boolean,
        input: RawJSON?,
        gesture: Boolean,
    ): RawJSON {
        if (!gesture) throw PlayError("gesture_required")
        if (isWriting) throw PlayError("busy")
        if (!creating && current.value.isPaused) throw PlayError("paused")
        val obj = input?.let { parseElement(it.text) as? JsonObject } ?: throw PlayError("validation_failed")
        val answersElem = obj[if (creating) "answerKey" else "answers"]?.takeUnless { it is JsonNull }
        if (answersElem != null) {
            val list = answersElem as? JsonArray ?: throw PlayError("validation_failed")
            if (list.size !in 1..32) throw PlayError("validation_failed")
            val validItems =
                list.all { item ->
                    val prim = item as? JsonPrimitive
                    prim != null && prim.isString && prim.content.length <= 80
                }
            if (!validItems) throw PlayError("validation_failed")
            if (!creating && list.size != questions) throw PlayError("validation_failed")
        } else if (!creating && questions > 0) {
            throw PlayError("validation_failed")
        }
        val document = obj[if (creating) "config" else "data"] ?: throw PlayError("validation_failed")
        val docBytes = document.toString().encodeToByteArray().size
        if (docBytes > (if (creating) 16_384 else 4_096)) throw PlayError("validation_failed")
        var title: String? = null
        if (creating) {
            val rawTitle = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (rawTitle.isNullOrEmpty() || rawTitle.length > 72) throw PlayError("validation_failed")
            title = rawTitle
        }
        isWriting = true
        try {
            if (!ask(if (creating) Question.Kind.Create else Question.Kind.Send, title = title)) {
                throw PlayError("cancelled")
            }
            val payload = input.text
            if (retryPayload != payload) {
                retryPayload = payload
                retryId = Uuid.random().toString().lowercase()
            }
            val body =
                buildJsonObject {
                    put("version", game.version)
                    put("request_id", retryId.orEmpty())
                    if (title != null) put("title", title)
                    put(if (creating) "config" else "data", document)
                    if (answersElem != null) put(if (creating) "answer_key" else "answers", answersElem)
                }.toString()
            if (creating) {
                val made = run { links.create(game.id, body) }
                val madeObj = parseElement(made) as? JsonObject ?: throw PlayError("unavailable")
                val id = (madeObj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (id == null || !PersonalLink.isId(id)) throw PlayError("unavailable")
                retryPayload = null
                retryId = null
                current.update { it.copy(spot = it.spot.copy(id = id)) }
                val view = take(made)
                onRole(role)
                current.update { it.copy(madeAtMs = nowMs()) }
                return view
            }
            val receipt = run { links.submit(current.value.spot, body) }
            retryPayload = null
            retryId = null
            current.update { it.copy(count = it.count + 1) }
            return RawJSON.trusted(receipt)
        } finally {
            isWriting = false
        }
    }

    private fun take(raw: String): RawJSON {
        val obj = parseElement(raw) as? JsonObject ?: throw PlayError("unavailable")
        val roleWire = (obj["role"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val part = roleWire?.let(PersonalLinkPort.Role::fromWire) ?: throw PlayError("unavailable")
        if (part == PersonalLinkPort.Role.Setup) throw PlayError("unavailable")
        val title = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val paused = (obj["paused"] as? JsonPrimitive)?.booleanOrNull ?: false
        val count = (obj["count"] as? JsonPrimitive)?.intOrNull ?: 0
        questions = (obj["questions"] as? JsonPrimitive)?.intOrNull ?: 0
        current.update { it.copy(role = part, title = title, isPaused = paused, count = count) }
        val view =
            buildJsonObject {
                put("role", part.wire)
                obj["title"]?.let { put("title", it) }
                obj["config"]?.let { put("config", it) }
                obj["count"]?.let { put("count", it) }
                obj["paused"]?.let { put("paused", it) }
                obj["questions"]?.let { put("questions", it) }
            }
        return RawJSON.trusted(view.toString())
    }

    private suspend fun run(work: suspend () -> AppResult<String, AppError>): String =
        when (val result = work()) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> throw mapError(result.error)
        }

    private fun mapError(error: AppError): PlayError {
        if (error.isOffline) return PlayError("offline")
        val msg = error.refusal?.message
        return when (error.status) {
            401 -> PlayError("account_required")
            403 -> PlayError("forbidden")
            404 -> PlayError("not_found")
            409 -> {
                if (msg == "Reload the game") current.update { it.copy(isOutdated = true) }
                PlayError(if (msg == "Responses paused") "paused" else "conflict")
            }
            422, 400 -> PlayError("validation_failed")
            429 -> PlayError("rate_limited")
            else -> PlayError("unavailable")
        }
    }

    private fun parseElement(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()
}
