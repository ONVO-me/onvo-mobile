package me.onvo.shared.people.ask

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.random.Random
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** Ideas for questions, three at a time. Every idea comes up before one of them comes again. */
@Stable
class AskPromptDeck(
    private val seed: Int,
    page: Int = 0,
) {
    var page by mutableIntStateOf(page)
        private set

    private val order = (1..COUNT).shuffled(Random(seed))

    val shown: ImmutableList<String>
        get() = List(SHOWN) { "ask.prompt.${order[(page * SHOWN + it) % COUNT]}" }.toImmutableList()

    fun shuffle() {
        page += 1
    }

    companion object {
        private const val COUNT = 9
        const val SHOWN = 3
        internal val saver = Saver<AskPromptDeck, List<Int>>({ listOf(it.seed, it.page) }, { AskPromptDeck(it[0], it[1]) })
    }
}

@Composable
internal fun rememberPromptDeck(): AskPromptDeck = rememberSaveable(saver = AskPromptDeck.saver) { AskPromptDeck(Random.nextInt()) }
