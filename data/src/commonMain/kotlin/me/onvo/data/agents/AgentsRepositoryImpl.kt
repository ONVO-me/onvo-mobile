package me.onvo.data.agents

import io.ktor.http.HttpMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.onSuccess
import me.onvo.core.state.LoadState
import me.onvo.data.account.LoginWork
import me.onvo.data.account.ServerList
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLink
import me.onvo.domain.agents.AgentPermission
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.agents.AgentRequest
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.agents.LocalizedText
import me.onvo.domain.session.SessionScopedCache

/** @param apiRoot the address of the API with its version. */
class AgentsRepositoryImpl(
    private val api: Api,
    scope: CoroutineScope,
    private val apiRoot: () -> String,
) : AgentsRepository,
    SessionScopedCache {
    private val list = ServerList(AgentAccess::id) { api.list("mcp/tokens") { it.agentAccess() } }
    private val offered = MutableStateFlow<AgentPermissions?>(null)
    private val work =
        LoginWork(scope) {
            list.clear()
            offered.value = null
        }

    override fun clearSession() = work.end()

    override val connections: StateFlow<LoadState<List<AgentAccess>>> get() = list.state

    override suspend fun load(): AppResult<List<AgentAccess>, AppError> = work.run { list.load() }

    override suspend fun connections(game: String): AppResult<List<AgentAccess>, AppError> =
        api.list("mcp/tokens", "game" to game) { it.agentAccess() }

    override suspend fun permissions(): AppResult<AgentPermissions, AppError> = work.turn {
        offered.value?.let { return@turn AppResult.success(it) }
        api.get("permissions", cached = true) { it.agentPermissions() }.onSuccess { offered.value = it }
    }

    override suspend fun createLink(
        consent: AgentConsent,
        replacing: String?,
        agentType: AgentType?,
    ): AppResult<AgentLink, AppError> = work.run {
        val path = "mcp/links"
        val request =
            ApiRequest(
                HttpMethod.Post,
                path,
                listOf("replace_pending" to replacing, "agent_type" to agentType?.wire),
                consent.body(),
            )
        api
            .load(request) { answer ->
                AgentLink(
                    id = answer.id("id") ?: answer.missing("id"),
                    url = mcpUrl + "/pair#" + (answer.text("ticket") ?: answer.missing("ticket")),
                    pendingUntil = answer.date("pending_until"),
                )
            }.onSuccess { list.load() }
    }

    override suspend fun revoke(
        id: String,
        onlyPending: Boolean,
    ): EmptyResult<AppError> = work.run {
        if (onlyPending) {
            // An agent may have used the link in the meantime, and then its row has to stay.
            api.delete("mcp/tokens/$id", null, "pending" to 1).also { list.load() }
        } else {
            list.remove(id) { api.delete("mcp/tokens/$id") }
        }
    }

    override suspend fun request(id: String): AppResult<AgentRequest, AppError> = api.get("mcp/requests/$id") {
        AgentRequest(
            name = it.text("name") ?: it.missing("name"),
            destination = it.text("destination") ?: it.missing("destination"),
            isLocal = it.flag("local", or = false),
        )
    }

    override suspend fun answer(
        id: String,
        consent: AgentConsent?,
    ): AppResult<String, AppError> = work.run {
        api
            .post("mcp/requests/$id", jsonBody("allow" to (consent != null), "consent" to consent?.body())) { it.text("redirect") }
            .onSuccess { if (consent != null) list.load() }
    }

    override val mcpUrl: String get() = apiRoot().trimEnd('/') + "/mcp"
}

private fun AgentConsent.body(): JsonObject = when (this) {
    is AgentConsent.Full -> jsonBody("access" to "full", "expires_in" to expiresIn)
    is AgentConsent.Custom -> jsonBody("access" to "custom", "scopes" to scopes, "game_id" to game, "expires_in" to expiresIn)
}

internal fun JsonRow.agentAccess() = AgentAccess(
    id = id("id") ?: missing("id"),
    label = string("label") ?: missing("label"),
    gameId = text("game_id"),
    scopes = texts("scopes"),
    createdAt = date("created_at"),
    expiresAt = date("expires_at"),
    channel = AgentAccess.Channel.of(text("channel")),
    accountWide = flag("account_wide", or = false),
    pendingUntil = date("pending_until"),
    latestVersion = int("latest_version"),
    lastUsedAt = date("last_used_at"),
    sessionEnded = flag("session_ended", or = false),
    agentType = text("agent_type")?.let { type -> AgentType.entries.firstOrNull { it.wire == type } },
)

internal fun JsonRow.agentPermissions() = AgentPermissions(
    permissions = list("permissions") { it.agentPermission() },
    templates = row("templates")?.let { templates -> templates.json.keys.associateWith(templates::texts) }.orEmpty(),
)

private fun JsonRow.agentPermission() = AgentPermission(
    id = text("scope") ?: missing("scope"),
    category = text("category").orEmpty(),
    binding = AgentPermission.Binding.of(text("binding")),
    readOnly = flag("read_only", or = false),
    // Without a word about it, better one question too many.
    sensitive = flag("sensitive", or = true),
    player = flag("player", or = false),
    title = row("title")?.localized() ?: missing("title"),
    description = row("description")?.localized() ?: LocalizedText("", ""),
    actions =
        list("actions") {
            AgentPermission.Action(
                it.text("name") ?: it.missing("name"),
                it.text("description").orEmpty(),
                it.flag("destructive", or = false),
            )
        },
)

private fun JsonRow.localized(): LocalizedText {
    val en = text("en") ?: missing("en")
    return LocalizedText(en, text("ar") ?: en)
}
