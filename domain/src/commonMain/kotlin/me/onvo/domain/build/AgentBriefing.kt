package me.onvo.domain.build

import kotlin.time.Instant
import me.onvo.domain.agents.AgentAccess

/**
 * What an AI agent is told about one game. Never contains a key or a one-use link: those only go
 * into the message that connects it.
 */
data class AgentBriefing(
    /** The project, or the ID that is meant for it. */
    val game: String,
    /** It exists on the server. Until then the agent has to register it. */
    val isRegistered: Boolean,
    /** What to build, as the person wrote it. */
    val text: String = "",
    /** The ID of a Store game to start from. */
    val reference: String? = null,
) {
    /** A line with an empty key is the person's own text, in `text`. */
    data class Line(
        val key: String,
        val values: Map<String, String> = emptyMap(),
    )

    /**
     * One game and nothing else of the account: read and edit it, and send private builds. Sharing
     * and publishing stay with the person.
     *
     * @param template `AgentPermissions.building`, empty when it could not be read.
     */
    fun scopes(template: List<String>): List<String> {
        val all = template.ifEmpty { listOf("games:read", REGISTER, "games:edit", "games:images", STAGE) }
        return if (isRegistered) all.filter { it != REGISTER } else (all + REGISTER).distinct()
    }

    /** A connected agent that can send builds of this game. */
    fun canBuild(
        access: AgentAccess,
        now: Instant,
    ): Boolean = access.isConnected(now) &&
        (access.accountWide || access.gameId == game && STAGE in access.scopes && (isRegistered || REGISTER in access.scopes))

    /** The instructions for an agent with this access, part by part. */
    fun lines(
        scopes: Set<String>,
        isAccountWide: Boolean,
        web: String,
    ): List<Line> {
        fun may(scope: String) = isAccountWide || scope in scopes
        val site = web.trimEnd('/')
        return buildList {
            add(Line("agents.guide.use"))
            add(Line("agents.guide.read", mapOf("url" to "$site/docs/llms.txt")))
            add(Line("agents.guide.only", mapOf("id" to game)))
            add(if (text.isBlank()) Line("agents.guide.ask") else Line("", mapOf("text" to text.trim())))
            if (reference != null) add(Line("agents.guide.reference", mapOf("url" to "$site/games/$reference")))
            if (!isRegistered && may(REGISTER)) add(Line("agents.guide.register"))
            if (isRegistered && may("games:read") && may("games:edit")) add(Line("agents.guide.draft"))
            if (isRegistered && may("games:edit") && may("games:images")) add(Line("agents.guide.cover"))
            if (may(STAGE)) add(Line("agents.guide.stage"))
            add(Line("agents.guide.private"))
        }
    }

    private companion object {
        const val REGISTER = "games:register"
        const val STAGE = "games:stage"
    }
}
