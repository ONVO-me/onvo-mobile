package me.onvo.feature.agents.state

import androidx.compose.runtime.Immutable
import kotlin.random.Random
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentPermission
import me.onvo.domain.agents.AgentPermission.Binding
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameID

/** Access put together by hand. */
@Immutable
data class AgentLimits(
    val target: Target,
    val scopes: Set<String>,
    /** Off again after every change, so nobody confirms what they have not seen. */
    val isConfirmed: Boolean = false,
    val life: AgentLife = AgentLife.None,
) {
    /** What the permissions are for. */
    sealed interface Target {
        val game: String?

        data object Account : Target {
            override val game: String? get() = null
        }

        data class Mine(
            override val game: String? = null,
        ) : Target

        data class New(
            override val game: String,
        ) : Target

        /** A game of somebody else in the Store. Null until it is found. */
        data class Published(
            override val game: String? = null,
            val isOnline: Boolean = false,
        ) : Target
    }

    enum class Problem { Id, IdExists, NoGame, NoScope, Unconfirmed }

    enum class Preset(
        val template: String,
    ) {
        People("account"),
        Community("community"),
        Build("build"),
        Review("review"),
        Release("release"),
    }

    data class Group(
        val category: String,
        val permissions: List<AgentPermission>,
    )

    fun aim(
        next: Target,
        catalog: AgentPermissions,
    ): AgentLimits {
        val moved = copy(target = next, isConfirmed = false)
        if (next::class != target::class) return moved.apply(presets(next).first(), catalog)
        val offered = moved.offered(catalog).mapTo(HashSet()) { it.id }
        return moved.copy(scopes = scopes.intersect(offered))
    }

    // Permissions

    fun offered(catalog: AgentPermissions): List<AgentPermission> = catalog.permissions.filter { permission ->
        // A rule this version does not know is not for it to give away.
        val binding = permission.binding ?: return@filter false
        when (target) {
            Target.Account -> binding == Binding.Account || (binding == Binding.Optional && permission.category == "library")
            is Target.Mine -> binding != Binding.Account && permission.id != REGISTER
            is Target.New -> binding != Binding.Account
            is Target.Published ->
                binding != Binding.Account && permission.player && (target.isOnline || permission.category != "rooms")
        }
    }

    fun groups(
        catalog: AgentPermissions,
        query: String,
        language: String,
    ): List<Group> {
        val words = query.trim()
        return offered(catalog)
            .filter { permission ->
                words.isEmpty() ||
                    permission.id.contains(words, ignoreCase = true) ||
                    permission.title.text(language).contains(words, ignoreCase = true) ||
                    permission.description.text(language).contains(words, ignoreCase = true) ||
                    permission.actions.any { it.name.contains(words, ignoreCase = true) }
            }.groupBy { it.category }
            .map { Group(it.key, it.value) }
    }

    fun toggle(scope: String): AgentLimits = copy(scopes = if (scope in scopes) scopes - scope else scopes + scope, isConfirmed = false)

    // Presets

    val presets: List<Preset> get() = presets(target)

    fun apply(
        preset: Preset,
        catalog: AgentPermissions,
    ): AgentLimits = copy(scopes = scopes(preset, catalog), isConfirmed = false)

    /** Null once something was changed by hand. */
    fun preset(catalog: AgentPermissions): Preset? = presets.firstOrNull { scopes.isNotEmpty() && scopes(it, catalog) == scopes }

    private fun scopes(
        preset: Preset,
        catalog: AgentPermissions,
    ): Set<String> = catalog.templates[preset.template]
        .orEmpty()
        .toSet()
        .intersect(offered(catalog).mapTo(HashSet()) { it.id })

    // The result

    fun isSensitive(catalog: AgentPermissions): Boolean = catalog.permissions.any { it.id in scopes && it.sensitive }

    /** The new project has to exist before the key can do anything. */
    val needsRegistration: Boolean get() = target is Target.New && REGISTER !in scopes

    /** [mine] are the projects that exist already. */
    fun problem(
        catalog: AgentPermissions,
        mine: Set<String> = emptySet(),
    ): Problem? {
        val aim =
            when (target) {
                Target.Account -> null
                is Target.Mine, is Target.Published -> if (target.game == null) Problem.NoGame else null
                is Target.New ->
                    when {
                        target.game in mine -> Problem.IdExists
                        !GameID.isValid(target.game) || target.game in RESERVED -> Problem.Id
                        else -> null
                    }
            }
        return when {
            aim != null -> aim
            scopes.isEmpty() -> Problem.NoScope
            isSensitive(catalog) && !isConfirmed -> Problem.Unconfirmed
            else -> null
        }
    }

    fun consent(catalog: AgentPermissions): AgentConsent =
        AgentConsent.Custom(catalog.permissions.map { it.id }.filter { it in scopes }, target.game, life.seconds)

    companion object {
        private const val REGISTER = "games:register"
        private val RESERVED = setOf("mine", "library")

        fun of(
            target: Target,
            catalog: AgentPermissions,
        ): AgentLimits = AgentLimits(target, emptySet()).apply(presets(target).first(), catalog)

        private fun presets(target: Target): List<Preset> = when (target) {
            Target.Account -> listOf(Preset.People, Preset.Community)
            is Target.Mine, is Target.New -> listOf(Preset.Build, Preset.Review, Preset.Release)
            is Target.Published -> listOf(Preset.Review)
        }

        /** A fresh project gets an ID that nobody else has. */
        fun newId(number: Int = Random.nextInt()): String = "game-" + number.toUInt().toString(16).padStart(8, '0')

        /** An ID, or the address of a game page (`/games/<id>`, `/game/<id>`, `/g/<id>`). */
        fun gameIn(
            text: String,
            site: String = GameAddress.SITE,
        ): String? {
            val typed = text.trim()
            val id =
                if (GameID.isValid(typed)) {
                    typed
                } else {
                    val address = if ("://" in typed) typed else "https://$typed"
                    when (val parsed = GameAddress.parse(address, site)) {
                        is GameAddress.Page -> parsed.game
                        is GameAddress.Play -> parsed.game
                        else -> null
                    }
                }
            return id?.takeIf { it !in RESERVED && !GameID.isLink(it) }
        }
    }
}
