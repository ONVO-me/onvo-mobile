package me.onvo.domain.agents

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState

/** AI agents that work for this account. */
interface AgentsRepository {
    /** Also the links that wait for their agent, and access that ended with its login. */
    val connections: StateFlow<LoadState<List<AgentAccess>>>

    suspend fun load(): AppResult<List<AgentAccess>, AppError>

    /** The connections that can touch one project. They are not kept in [connections]. */
    suspend fun connections(game: String): AppResult<List<AgentAccess>, AppError>

    /** Everything that can be allowed. Read once per login. */
    suspend fun permissions(): AppResult<AgentPermissions, AppError>

    /**
     * Makes a link for one agent. [replacing] is an unused link that it takes the place of, with
     * exactly the same access: see [AgentAccess.renewedConsent].
     */
    suspend fun createLink(
        consent: AgentConsent,
        replacing: String? = null,
        agentType: AgentType? = null,
    ): AppResult<AgentLink, AppError>

    /** [onlyPending] leaves the access alone when an agent used the link in the meantime. */
    suspend fun revoke(
        id: String,
        onlyPending: Boolean = false,
    ): EmptyResult<AppError>

    // An app that asks

    suspend fun request(id: String): AppResult<AgentRequest, AppError>

    /**
     * Null refuses. Returns the address that brings the person back to the app. Check it with
     * [AgentReturn.canOpen] before opening it.
     */
    suspend fun answer(
        id: String,
        consent: AgentConsent?,
    ): AppResult<String, AppError>

    /** The address that an app with MCP support connects to. */
    val mcpUrl: String
}

/** Why something with agents did not work. [textKey] says it to the person. */
enum class AgentProblem(
    val textKey: String,
) {
    Offline("agents.offline"),
    Network("agents.error.network"),
    Unavailable("agents.error.unavailable"),
    Denied("agents.error.denied"),
    Limited("agents.error.limited"),

    /** All connections are in use, links that wait included. */
    Full("agents.error.full"),

    /** The link that was to be replaced has been used, or allows something else. */
    Changed("agents.connect.changed"),
    ;

    companion object {
        fun of(
            error: AppError,
            replacing: Boolean = false,
        ): AgentProblem = when (error.status) {
            404, 503 -> Unavailable
            401, 403 -> Denied
            409 -> if (replacing) Changed else Full
            429 -> Limited
            null -> if (error.isOffline) Offline else Network
            else -> Network
        }
    }
}
