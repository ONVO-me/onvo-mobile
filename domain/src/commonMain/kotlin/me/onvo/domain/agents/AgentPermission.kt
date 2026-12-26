package me.onvo.domain.agents

data class LocalizedText(
    val en: String,
    val ar: String,
) {
    fun text(language: String): String = if (language == "ar") ar else en
}

/** One thing an agent can be allowed to do. */
data class AgentPermission(
    /** `scope` in the API, such as `games:read`. */
    val id: String,
    val category: String,
    /** Null for a rule this version of the app does not know. Do not offer the permission then. */
    val binding: Binding?,
    val readOnly: Boolean,
    val sensitive: Boolean,
    /** Also makes sense for a game of another creator. */
    val player: Boolean,
    val title: LocalizedText,
    val description: LocalizedText,
    val actions: List<Action> = emptyList(),
) {
    enum class Binding(
        val wire: String,
    ) {
        /** Only for one chosen game. */
        Game("game"),

        /** Always for the account. */
        Account("account"),

        /** With or without a chosen game. */
        Optional("optional"),
        ;

        companion object {
            fun of(wire: String?): Binding? = entries.firstOrNull { it.wire == wire }
        }
    }

    data class Action(
        val name: String,
        val description: String,
        val destructive: Boolean,
    )
}

/** Everything this server can delegate, with ready-made selections such as `build`. */
data class AgentPermissions(
    val permissions: List<AgentPermission>,
    val templates: Map<String, List<String>>,
) {
    fun inTemplate(name: String): List<AgentPermission> {
        val wanted = templates[name].orEmpty().toSet()
        return permissions.filter { it.id in wanted }
    }

    /** Everything to edit one existing game and upload private builds of it. */
    val building: List<String>
        get() =
            inTemplate("build")
                .filter {
                    it.id != "games:register" && !it.sensitive && it.binding != null && it.binding != AgentPermission.Binding.Account
                }.map { it.id }

    val reading: List<String>
        get() =
            inTemplate("account")
                .filter {
                    it.readOnly && !it.sensitive && it.binding != null && it.binding != AgentPermission.Binding.Game
                }.map { it.id }
}
