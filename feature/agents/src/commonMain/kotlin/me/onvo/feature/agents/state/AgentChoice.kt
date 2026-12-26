package me.onvo.feature.agents.state

import androidx.compose.runtime.Immutable
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentPermissions

/** The short choice of what an agent may do. */
@Immutable
data class AgentChoice(
    /** Null while nobody chose, for an app that asks by itself. */
    val kind: Kind? = Kind.Full,
    /** For [Kind.Game]. */
    val game: String? = null,
    /** For [Kind.Custom], as the editor left it. */
    val limits: AgentLimits? = null,
    val life: AgentLife = AgentLife.None,
) {
    enum class Kind { Full, Game, Read, Custom }

    /** Null while something is missing: the choice, the game, the limits or the list of permissions. */
    fun consent(catalog: AgentPermissions?): AgentConsent? = when (kind) {
        null -> null
        Kind.Full -> AgentConsent.Full(life.seconds)
        Kind.Game -> {
            val scopes = catalog?.building.orEmpty()
            if (game == null || scopes.isEmpty()) null else AgentConsent.Custom(scopes, game, life.seconds)
        }
        Kind.Read -> catalog?.reading?.takeIf { it.isNotEmpty() }?.let { AgentConsent.Custom(it, null, life.seconds) }
        Kind.Custom -> if (catalog != null && limits?.problem(catalog) == null) limits?.consent(catalog) else null
    }
}
