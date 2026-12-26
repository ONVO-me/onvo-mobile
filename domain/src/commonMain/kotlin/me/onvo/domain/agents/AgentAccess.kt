package me.onvo.domain.agents

import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

object AgentRules {
    const val LABEL_LIMIT = 80
    const val MAX_CONNECTIONS = 20

    /** What the server takes, in seconds. */
    val lifetime = 60..604_800
}

/** The chat app chosen by the account holder for a one-time link. */
enum class AgentType(
    val wire: String,
) {
    ChatGPT("chatgpt"),
    Claude("claude"),
    Gemini("gemini"),
    Codex("codex"),
    Other("other"),
}

/** One connection of an AI agent to this account. */
data class AgentAccess(
    val id: String,
    val label: String,
    /** The only project it may touch. Null without that limit. */
    val gameId: String? = null,
    val scopes: List<String> = emptyList(),
    val createdAt: Instant? = null,
    /** Null for access without an end. */
    val expiresAt: Instant? = null,
    /** Null for a token of the older kind. */
    val channel: Channel? = null,
    /** May do everything, now and with permissions added later. */
    val accountWide: Boolean = false,
    val pendingUntil: Instant? = null,
    /** The newest build of its project. */
    val latestVersion: Int? = null,
    val lastUsedAt: Instant? = null,
    /** The login it came from is over, so it stopped working. */
    val sessionEnded: Boolean = false,
    val agentType: AgentType? = null,
) {
    /** How the agent got in. A [Pair] link is waiting for its agent. */
    enum class Channel(
        val wire: String,
    ) {
        Key("key"),
        OAuth("oauth"),
        Pair("pair"),
        ;

        companion object {
            fun of(wire: String?): Channel? = entries.firstOrNull { it.wire == wire }
        }
    }

    fun isConnected(now: Instant): Boolean = !sessionEnded && channel != Channel.Pair && (expiresAt == null || expiresAt > now)

    /** Its link can still be used, once. */
    fun isPending(now: Instant): Boolean = !sessionEnded && channel == Channel.Pair && pendingUntil != null && pendingUntil > now

    /** The same access for a new link. Never more than the old one had. */
    fun renewedConsent(now: Instant): AgentConsent {
        val left =
            expiresAt?.let {
                (it - now).inWholeSeconds.coerceIn(AgentRules.lifetime.first.toLong(), AgentRules.lifetime.last.toLong()).toInt()
            }
        return if (accountWide) AgentConsent.Full(left) else AgentConsent.Custom(scopes, gameId, left)
    }
}

/** What a person allows an agent. Without [expiresIn] the access lasts until it is removed. */
sealed interface AgentConsent {
    /** In seconds. */
    val expiresIn: Int?

    data class Full(
        override val expiresIn: Int? = null,
    ) : AgentConsent

    /** Permissions bound to a game need [game]. */
    data class Custom(
        val scopes: List<String>,
        val game: String? = null,
        override val expiresIn: Int? = null,
    ) : AgentConsent
}

/** How long an agent keeps its access. */
enum class AgentLife(
    val seconds: Int?,
) {
    None(null),
    Hour(3_600),
    Day(86_400),
    Week(604_800),
}

/**
 * A link that connects one agent, once. The ticket is as good as a password, so it lives in memory
 * only and does not describe itself in a log.
 */
class AgentLink(
    val id: String,
    /** The address to hand to the agent, with the ticket behind the #. A browser does not send that part. */
    val url: String,
    val pendingUntil: Instant?,
) {
    override fun toString(): String = "AgentLink"
}

/** An app that waits for approval. */
data class AgentRequest(
    val name: String,
    /** The host that receives the answer. */
    val destination: String,
    /** The app runs on the person's own computer. */
    val isLocal: Boolean,
)

/** Where the answer to a waiting app may lead. The address comes from outside. */
object AgentReturn {
    private val hosts = setOf("claude.ai", "chatgpt.com")

    fun isKnown(host: String): Boolean = host.lowercase() in hosts

    fun canOpen(url: String): Boolean {
        val rest = url.trim().takeIf { it.startsWith("https://", ignoreCase = true) }?.substring("https://".length) ?: return false
        // Anything unusual in front of the path, such as a user or a port, is a trick.
        return isKnown(rest.substringBefore('/').substringBefore('?').substringBefore('#')) && '\\' !in rest
    }
}

/**
 * The text a person hands to an agent. It holds the ticket, so it lives in memory only and does
 * not describe itself.
 */
class AgentMessage(
    val linkId: String,
    val text: String,
    val until: Instant,
) {
    override fun toString(): String = "AgentMessage"

    companion object {
        /** The server's word counts. Ten minutes is what it gives a link. */
        fun of(
            link: AgentLink,
            now: Instant,
        ): AgentMessage = AgentMessage(
            linkId = link.id,
            text = listOf(AgentWords.CONNECT, link.url, AgentWords.RULES).joinToString("\n\n"),
            until = link.pendingUntil ?: (now + 600.seconds),
        )
    }
}

/** What agents read. Always English, whatever the language of the app, and the same as on the web. */
object AgentWords {
    const val CONNECT =
        "Connect to my ONVO account using the one-time code after #. Follow the setup instructions at the link. " +
            "Store the key privately. Never show the link or key in chat or logs."
    const val RULES = "Read https://onvo.me/llms.txt before acting. Use only the access I granted and do only what I request."

    /** For an agent that is connected already. The idea stays in the language of the person. */
    fun start(idea: String): String = "Use your ONVO connection. $RULES\n\n$idea"
}
