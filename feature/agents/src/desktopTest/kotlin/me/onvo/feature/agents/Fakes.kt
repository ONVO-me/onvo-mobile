package me.onvo.feature.agents

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.finish
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLink
import me.onvo.domain.agents.AgentPermission
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.agents.AgentRequest
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.agents.LocalizedText
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.agents.state.AgentGame
import me.onvo.feature.agents.state.AgentGameSource
import me.onvo.feature.agents.state.OwnerCheck

val start: Instant = Instant.fromEpochSeconds(1_800_000_000)

class TestTime(
    var time: Instant = start,
) : Clock {
    override fun now(): Instant = time

    fun pass(seconds: Int) {
        time += seconds.seconds
    }
}

/** The list of a real server. */
val catalog: AgentPermissions by lazy {
    val text = checkNotNull(TestTime::class.java.getResource("/agent-permissions.json")).readText()
    val data = Json.parseToJsonElement(text).jsonObject.let { (it["data"] ?: it).jsonObject }

    fun words(json: JsonObject) = LocalizedText(json.getValue("en").jsonPrimitive.content, json.getValue("ar").jsonPrimitive.content)
    AgentPermissions(
        permissions =
            data.getValue("permissions").jsonArray.map { it.jsonObject }.map { row ->
                fun text(name: String) = row.getValue(name).jsonPrimitive.content

                fun flag(name: String) = row.getValue(name).jsonPrimitive.boolean
                AgentPermission(
                    id = text("scope"),
                    category = text("category"),
                    binding = AgentPermission.Binding.of(text("binding")),
                    readOnly = flag("read_only"),
                    sensitive = flag("sensitive"),
                    player = flag("player"),
                    title = words(row.getValue("title").jsonObject),
                    description = words(row.getValue("description").jsonObject),
                    actions =
                        (row["actions"] as? JsonArray).orEmpty().map { it.jsonObject }.map {
                            AgentPermission.Action(
                                it.getValue("name").jsonPrimitive.content,
                                it.getValue("description").jsonPrimitive.content,
                                it.getValue("destructive").jsonPrimitive.boolean,
                            )
                        },
                )
            },
        templates = data.getValue("templates").jsonObject.mapValues { (_, ids) -> ids.jsonArray.map { it.jsonPrimitive.content } },
    )
}

fun failure(status: Int): AppResult.Failure<AppError> = AppResult.Failure(
    when (status) {
        0 -> AppError.Network.NoConnection()
        409 -> AppError.Network.Conflict()
        429 -> AppError.Network.RateLimited()
        500 -> AppError.Network.ServerError(500)
        else -> AppError.Network.ClientError(status)
    },
)

fun key(id: String) = AgentAccess(id, "Agent key", channel = AgentAccess.Channel.Key, accountWide = true)

fun app(
    id: String,
    label: String = "Claude",
) = AgentAccess(id, label, channel = AgentAccess.Channel.OAuth, accountWide = true)

fun pair(id: String) = AgentAccess(
    id = id,
    label = "Agent key",
    gameId = "reef",
    scopes = listOf("games:read"),
    channel = AgentAccess.Channel.Pair,
    expiresAt = start + 7200.seconds,
    pendingUntil = start + 600.seconds,
)

class FakeAgents(
    vararg rows: AgentAccess,
) : AgentsRepository {
    var rows: List<AgentAccess> = rows.toList()
    var loadError: AppResult.Failure<AppError>? = null
    var linkError: AppResult.Failure<AppError>? = null
    var revokeError: AppResult.Failure<AppError>? = null
    var catalogError: AppResult.Failure<AppError>? = null
    var loads = 0
    val links = mutableListOf<Pair<AgentConsent, String?>>()
    var linkedType: AgentType? = null
    val revoked = mutableListOf<Pair<String, Boolean>>()
    var asked: AppResult<AgentRequest, AppError> = AppResult.Success(AgentRequest("Claude", "claude.ai", false))
    var answered: AppResult<String, AppError> = AppResult.Success("https://claude.ai/api/mcp/callback?code=1")
    val answers = mutableListOf<AgentConsent?>()

    override val connections = MutableStateFlow<LoadState<List<AgentAccess>>>(LoadState.Idle)

    override suspend fun load(): AppResult<List<AgentAccess>, AppError> {
        loads += 1
        loadError?.let {
            connections.value = connections.value.finish(it)
            return it
        }
        connections.value = LoadState.Loaded(rows)
        return AppResult.Success(rows)
    }

    override suspend fun connections(game: String) = AppResult.Success(rows.filter { it.gameId == game })

    override suspend fun permissions() = catalogError ?: AppResult.Success(catalog)

    override suspend fun createLink(
        consent: AgentConsent,
        replacing: String?,
        agentType: AgentType?,
    ): AppResult<AgentLink, AppError> {
        links += consent to replacing
        linkedType = agentType
        return linkError ?: AppResult.Success(AgentLink("l1", "https://api.example.com/mcp/pair#secret-ticket", start + 600.seconds))
    }

    override suspend fun revoke(
        id: String,
        onlyPending: Boolean,
    ): EmptyResult<AppError> {
        revoked += id to onlyPending
        revokeError?.let { return it }
        rows = rows.filter { it.id != id }
        connections.value = LoadState.Loaded(rows)
        return AppResult.Success(Unit)
    }

    override suspend fun request(id: String) = asked

    override suspend fun answer(
        id: String,
        consent: AgentConsent?,
    ): AppResult<String, AppError> {
        answers += consent
        return answered
    }

    override val mcpUrl = "https://api.example.com/v3/mcp"
}

class FakeGames(
    var projects: List<AgentGame> = emptyList(),
    var store: List<AgentGame> = emptyList(),
) : AgentGameSource {
    var error: AppResult.Failure<AppError>? = null
    val asked = mutableListOf<Set<String>>()

    override suspend fun projects() = error ?: AppResult.Success(projects)

    override suspend fun cards(ids: Set<String>): AppResult<List<AgentGame>, AppError> {
        asked += ids
        return error ?: AppResult.Success(store.filter { it.id in ids })
    }
}

class FakeSession(
    id: String? = "7",
) : SessionStore {
    override val state: MutableStateFlow<SessionState> =
        MutableStateFlow(if (id == null) SessionState.SignedOut else SessionState.Member(Author(id, "sam", "Sam Rivers")))
    override val ended = MutableStateFlow<LoginEnding?>(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow<ServerNotice?>(null)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)

    override fun lookAround() = Unit

    override fun acknowledgeEnding() = Unit

    override fun dismissNotice(id: String) = Unit

    override suspend fun refresh(): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun checkRegion(): EmptyResult<AppError> = AppResult.Success(Unit)
}

class FakeOwner(
    var answer: Boolean = true,
) : OwnerCheck {
    var asked = 0

    override suspend fun confirm(): Boolean {
        asked += 1
        return answer
    }
}
