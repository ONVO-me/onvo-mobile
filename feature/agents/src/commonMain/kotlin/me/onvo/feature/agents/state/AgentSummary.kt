package me.onvo.feature.agents.state

import androidx.compose.runtime.Immutable
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentAccess.Channel
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.agents.AgentType

/** What a row says about one agent, before it is put into words. */
@Immutable
data class AgentSummary(
    val title: Title,
    val access: Access,
    val activity: Activity,
    val mark: Mark,
) {
    sealed interface Title {
        data object Agent : Title

        data object Waiting : Title

        data object Unused : Title

        data class Name(
            val name: String,
        ) : Title
    }

    sealed interface Access {
        data object Full : Access

        data class Game(
            val id: String,
        ) : Access

        data object Read : Access

        data object Limited : Access
    }

    sealed interface Activity {
        data class LinkExpires(
            val at: Instant,
        ) : Activity

        data object Disconnected : Activity

        data object JustNow : Activity

        data class LastUsed(
            val at: Instant,
        ) : Activity

        data class Created(
            val at: Instant,
        ) : Activity

        data object Connected : Activity
    }

    /** Whose sign stands in front. */
    enum class Mark {
        OpenAi,
        Claude,
        Gemini,
        Key,
        Plug,
        ;

        companion object {
            /** By the names these apps register with, so that no other name wears their sign. */
            fun of(label: String): Mark = when (label.trim().lowercase()) {
                "chatgpt", "codex", "openai codex" -> OpenAi
                "claude", "claude code" -> Claude
                "gemini", "gemini cli" -> Gemini
                else -> Plug
            }
        }
    }

    companion object {
        fun of(
            agent: AgentAccess,
            catalog: AgentPermissions?,
            now: Instant,
        ): AgentSummary {
            val isPending = agent.isPending(now)
            val game = agent.gameId
            val used = agent.lastUsedAt
            val created = agent.createdAt
            val until = agent.pendingUntil
            val isLink = agent.channel == Channel.Key || agent.channel == Channel.Pair
            val generic = isLink && (agent.agentType == null || agent.agentType == AgentType.Other)
            return AgentSummary(
                title =
                    when {
                        generic && agent.channel == Channel.Pair -> if (isPending) Title.Waiting else Title.Unused
                        generic || agent.label.isBlank() -> Title.Agent
                        else -> Title.Name(agent.label)
                    },
                access =
                    when {
                        agent.accountWide -> Access.Full
                        game != null -> Access.Game(game)
                        isReadOnly(agent, catalog) -> Access.Read
                        else -> Access.Limited
                    },
                activity =
                    when {
                        isPending && until != null -> Activity.LinkExpires(until)
                        !agent.isConnected(now) -> Activity.Disconnected
                        used != null -> if (now - used < 1.minutes) Activity.JustNow else Activity.LastUsed(used)
                        agent.channel == Channel.Key && created != null -> Activity.Created(created)
                        else -> Activity.Connected
                    },
                mark = if (generic) Mark.Key else Mark.of(agent.label),
            )
        }

        private fun isReadOnly(
            agent: AgentAccess,
            catalog: AgentPermissions?,
        ): Boolean {
            val wanted = agent.scopes.toSet()
            val known = catalog?.permissions.orEmpty().filter { it.id in wanted }
            return wanted.isNotEmpty() && known.size == wanted.size && known.all { it.readOnly }
        }
    }
}
