package me.onvo.feature.studio.plan

import kotlin.random.Random
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.GameCategory

/** An idea to try, with the kind of game that fits it. */
enum class IdeaPreset(
    private val wire: String,
    val category: GameCategory,
    val players: Int,
) {
    Dragons("dragons", GameCategory.Adventure, 1),
    Quiz("quiz", GameCategory.Party, 4),
    Wave("wave", GameCategory.Racing, 4),
    Rally("rally", GameCategory.Racing, 2),
    Hide("hide", GameCategory.Party, 8),
    Skate("skate", GameCategory.Sports, 4),
    ;

    val titleKey: String get() = "agents.idea.$wire.title"
    val textKey: String get() = "agents.idea.$wire.text"
}

fun GamePlan.using(
    preset: IdeaPreset,
    text: String,
): GamePlan = copy(idea = text, category = preset.category, capacity = preset.players)

/** Never shows the same idea twice in a row, and shows each one before any comes again. */
class IdeaDice(
    private val random: Random = Random.Default,
) {
    private var rest = emptyList<IdeaPreset>()
    private var last: IdeaPreset? = null

    fun roll(): IdeaPreset {
        if (rest.isEmpty()) {
            rest = IdeaPreset.entries.shuffled(random)
            if (rest.first() == last) rest = rest.drop(1) + rest.first()
        }
        return rest.first().also(::picked)
    }

    /** Somebody chose this one by hand. */
    fun picked(idea: IdeaPreset) {
        last = idea
        rest = rest - idea
    }
}
