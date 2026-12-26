package me.onvo.shared.people.mention

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository

/** Whom an @ can mean. The query is in lower case and empty right after the @. */
interface MentionSource {
    /** What is known without waiting. */
    fun known(query: String): List<Author>

    /** Whether [find] can add somebody. Without it there is nothing to wait for. */
    fun asks(query: String): Boolean = false

    /** Everybody who fits, after asking a server. Null when it did not answer. */
    suspend fun find(query: String): List<Author>? = null
}

/** The members of a chat or a room. Nobody else can be meant. */
class MentionMembers(
    private val people: List<Author>,
    private val me: String?,
) : MentionSource {
    override fun known(query: String): List<Author> = people.filter {
        it.id != me &&
            it.username.isNotEmpty() &&
            !it.isGuest &&
            !it.username.equals(query, ignoreCase = true) &&
            (it.username.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true))
    }
}

/** Everybody on ONVO, with the people of a conversation first. */
class MentionEverybody(
    private val repository: PeopleRepository,
    near: List<Author>,
    private val me: String?,
) : MentionSource {
    private val members = MentionMembers(near, me)

    override fun known(query: String): List<Author> = members.known(query)

    // The server searches from two letters on.
    override fun asks(query: String): Boolean = query.length >= 2

    override suspend fun find(query: String): List<Author>? {
        val found = (repository.search(query, SHOWN) as? AppResult.Success)?.value ?: return null
        return (members.known(query) + found).distinctBy { it.id }.filter { it.id != me && !it.isGuest }
    }

    private companion object {
        const val SHOWN = 12
    }
}

/**
 * Names for the letters after an @, for any text field:
 *
 * ```kotlin
 * val mentions = rememberMentionState(members, me)
 * val pick = { person: Author -> text = mentions.complete(text, person) }
 * MentionSuggestions(mentions, pick)
 * TextField(text, { text = it; mentions.onChange(it) }, Modifier.mentionKeys(mentions, pick))
 * ```
 */
@Stable
class MentionState(
    private val scope: CoroutineScope,
    source: MentionSource,
    private val pause: Duration = 200.milliseconds,
) {
    internal var source: MentionSource = source

    /** Whom the letters could mean. Empty means there is nothing to show. */
    var suggestions: ImmutableList<Author> by mutableStateOf(persistentListOf())
        private set

    /** The row that Enter takes on a hardware keyboard. */
    var selected: Int by mutableStateOf(0)
        private set

    val isOpen: Boolean get() = suggestions.isNotEmpty()

    private var query: String? = null
    private var search: Job? = null

    /** Call it for every change of the text and of the caret. */
    fun onChange(value: TextFieldValue) = ask(if (value.selection.collapsed) Mentions.query(value.text, value.selection.end) else null)

    /** For a field that knows no caret. The name is typed at the end then. */
    fun onChange(text: String) = ask(Mentions.query(text))

    fun complete(
        value: TextFieldValue,
        person: Author,
    ): TextFieldValue = Mentions.complete(value, person.username).also { close() }

    /** For a field that knows no caret. */
    fun complete(
        text: String,
        person: Author,
    ): String = Mentions.complete(text, person.username).also { close() }

    /** For a button that starts a name. The field needs the focus. */
    fun start(value: TextFieldValue): TextFieldValue = Mentions.start(value).also(::onChange)

    fun close() = ask(null)

    fun move(by: Int) {
        if (suggestions.isNotEmpty()) selected = (selected + by).mod(suggestions.size)
    }

    private fun ask(next: String?) {
        if (next == query) return
        query = next
        search?.cancel()
        selected = 0
        if (next == null) {
            suggestions = persistentListOf()
            return
        }
        val asked = source
        val known = asked.known(next).take(MOST).toImmutableList()
        val asks = asked.asks(next)
        // The names of a letter before stay until the answer comes, or the list would blink.
        if (known.isNotEmpty() || !asks) suggestions = known
        if (!asks) return
        search =
            scope.launch {
                delay(pause)
                val found = asked.find(next)
                if (query == next) {
                    suggestions = found?.take(MOST)?.toImmutableList() ?: known
                    selected = selected.coerceIn(0, (suggestions.size - 1).coerceAtLeast(0))
                }
            }
    }

    private companion object {
        const val MOST = 20
    }
}

@Composable
fun rememberMentionState(source: MentionSource): MentionState {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { MentionState(scope, source) }
    SideEffect { state.source = source }
    return state
}

/** For the members of a chat or a room. */
@Composable
fun rememberMentionState(
    people: ImmutableList<Author>,
    me: String?,
): MentionState = rememberMentionState(remember(people, me) { MentionMembers(people, me) })

/** Arrows, Enter, Tab and Escape of a hardware keyboard, while names are shown. */
fun Modifier.mentionKeys(
    state: MentionState,
    onPick: (Author) -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (!state.isOpen || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (event.key) {
        Key.DirectionDown -> state.move(1)
        Key.DirectionUp -> state.move(-1)
        Key.Escape -> state.close()
        Key.Enter, Key.NumPadEnter, Key.Tab -> {
            if (event.isShiftPressed) return@onPreviewKeyEvent false
            onPick(state.suggestions[state.selected])
        }
        else -> return@onPreviewKeyEvent false
    }
    true
}
