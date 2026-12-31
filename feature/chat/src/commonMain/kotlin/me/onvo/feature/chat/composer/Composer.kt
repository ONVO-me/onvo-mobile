package me.onvo.feature.chat.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.text.cutTo
import me.onvo.core.text.trimmedTo
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.QueuedPicture
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.PastedGame

/** What stands around the text of the field. The text itself lives in [Composer.field]. */
data class ComposerState(
    val reply: ChatQuote? = null,
    val game: GameRef? = null,
    val pictures: List<QueuedPicture> = emptyList(),
    val loadingPictures: Boolean = false,
    val editing: ChatLine? = null,
    val hasText: Boolean = false,
    /** Characters left, once it gets close. */
    val left: Int? = null,
    /** Counts the moments when the keyboard should come up. */
    val focusRequests: Int = 0,
) {
    val isEditing: Boolean get() = editing != null
    val canSend: Boolean get() = hasText || (!isEditing && (game != null || pictures.isNotEmpty()))
}

/**
 * What is being written in one chat. The outbox keeps it, so it is still there tomorrow.
 *
 * The field is a [TextFieldState], because a keyboard loses its place when its text comes back
 * later than the next key. Call [changed] after every change of the field.
 *
 * @param card turns the address of a game or a room into the card the server would accept, or null.
 */
@Stable
class Composer(
    private val chat: ChatID,
    private val outbox: ChatOutbox,
    private val scope: CoroutineScope,
    private val site: String,
    private val card: suspend (PastedGame) -> GameRef?,
) {
    val field = TextFieldState()

    private val current = MutableStateFlow(ComposerState())
    val state: StateFlow<ComposerState> = current.asStateFlow()

    /** The text that [changed] knows already. */
    private var known = ""

    /** The draft that waits until an edit is done. */
    private var aside: ChatDraft? = null
    private var saving: Job? = null
    private var lookup: Job? = null

    /** Before the last draft was read, an empty field must not replace it. */
    private var isRestored = false

    val text: String get() = this.field.text.toString()

    /** Takes up what was left unfinished. */
    suspend fun restore() {
        outbox.ready()
        isRestored = true
        val draft = outbox.state.value.drafts[chat]
        if (draft == null || text.isNotEmpty() || current.value.isEditing) return
        // Somebody may have been quicker and chosen a message to answer, or a game.
        val chosen = current.value
        use(
            draft.copy(
                reply = chosen.reply ?: draft.reply,
                game = chosen.game ?: draft.game,
                pictures = chosen.pictures.ifEmpty { draft.pictures },
            ),
        )
    }

    // Writing

    fun changed() {
        val next = text
        val added = next.length - known.length
        val isNew = next != known
        known = next
        publish()
        if (!isNew) return
        isRestored = true
        if (added > PASTE) attachAddress()
        save()
    }

    /** Puts words into the field, for an idea that somebody picked. They can still be changed. */
    fun write(words: String) {
        put(words)
        focus()
        save()
    }

    /** The text and the cursor after a name was put in. */
    fun set(value: TextFieldValue) {
        if (value.text.length > ChatMessage.MAX_LENGTH) return
        put(value.text, value.selection)
        save()
    }

    fun attach(game: GameRef?) {
        lookup?.cancel()
        current.update { it.copy(game = game, pictures = if (game != null) emptyList() else it.pictures) }
        save()
    }

    fun addPictures(items: List<QueuedPicture>) {
        if (items.isEmpty()) return
        current.update {
            val merged = (it.pictures + items).distinctBy(QueuedPicture::file).take(MAX_PICTURES)
            it.copy(pictures = merged, game = null, loadingPictures = false)
        }
        save()
    }

    fun removePicture(file: String) {
        current.update { it.copy(pictures = it.pictures.filterNot { pic -> pic.file == file }) }
        save()
    }

    fun setLoadingPictures(isLoading: Boolean) {
        current.update { it.copy(loadingPictures = isLoading) }
    }

    fun answer(quote: ChatQuote) {
        cancelEdit()
        current.update { it.copy(reply = quote) }
        focus()
        save()
    }

    fun dropReply() {
        current.update { it.copy(reply = null) }
        save()
    }

    // Editing

    /**
     * The draft waits until the edit is done.
     *
     * @param words an edit that did not get through, to go on with it.
     */
    fun edit(
        line: ChatLine,
        words: String? = null,
    ) {
        if (!current.value.isEditing) aside = draft()
        lookup?.cancel()
        use(ChatDraft(text = words ?: line.message.body.orEmpty()))
        current.update { it.copy(editing = line) }
        focus()
    }

    fun cancelEdit() {
        if (!current.value.isEditing) return
        current.update { it.copy(editing = null) }
        use(aside ?: ChatDraft())
        aside = null
    }

    /** Takes a message back that did not go out. What was in the field goes on below it. */
    fun takeBack(message: OutboxMessage) {
        cancelEdit()
        val before = draft()
        val rest = before.text.takeIf { it.isNotBlank() }
        val words = listOfNotNull(message.body, rest).joinToString("\n")
        use(
            ChatDraft(
                words.cutTo(ChatMessage.MAX_LENGTH),
                message.reply ?: before.reply,
                message.game ?: before.game,
                pictures = message.picture?.let(::listOf) ?: before.pictures,
            ),
        )
        focus()
        save()
    }

    /** A message was unsent. Nobody can edit or quote it any more. */
    fun removed(messageId: String) {
        if (current.value.editing
                ?.message
                ?.id == messageId
        ) {
            cancelEdit()
        }
        if (current.value.reply?.id == messageId) dropReply()
    }

    // Sending

    /** Empties the field and returns what was in it. */
    fun take(): ChatDraft? {
        val state = current.value
        if (!state.canSend || state.isEditing) return null
        lookup?.cancel()
        val taken = draft()
        use(ChatDraft())
        flush()
        return taken
    }

    class Edit(
        val line: ChatLine,
        val text: String,
    )

    /** Ends the edit. Null when there is nothing to save, and the field is as before the edit then too. */
    fun takeEdit(): Edit? {
        val line = current.value.editing ?: return null
        val next = text.trimmedTo(ChatMessage.MAX_LENGTH)
        if (next.isEmpty()) return null
        cancelEdit()
        return if (next == line.message.body) null else Edit(line, next)
    }

    // Keeping

    /** Writes now, because the screen or the app goes away. */
    fun flush() {
        saving?.cancel()
        val draft = aside ?: draft()
        if (isRestored || !draft.isEmpty) outbox.setDraft(chat, draft)
    }

    private fun save() {
        if (current.value.isEditing) return
        saving?.cancel()
        saving =
            scope.launch {
                delay(SAVE_AFTER)
                flush()
            }
    }

    private fun draft() = ChatDraft(text, current.value.reply, current.value.game, current.value.pictures)

    private fun use(draft: ChatDraft) {
        current.update { it.copy(reply = draft.reply, game = draft.game, pictures = draft.pictures) }
        put(draft.text)
    }

    private fun put(
        words: String,
        cursor: TextRange = TextRange(words.length),
    ) {
        field.edit {
            replace(0, length, words)
            selection = cursor
        }
        known = words
        publish()
    }

    private fun publish() {
        val left = ChatMessage.MAX_LENGTH - known.length
        current.update { it.copy(hasText = known.isNotBlank(), left = left.takeIf { rest -> rest <= WARNING }) }
    }

    private fun focus() = current.update { it.copy(focusRequests = it.focusRequests + 1) }

    /**
     * A pasted address of a game or a listed room becomes a card. Everything the server would
     * refuse as a card stays in the text: private rooms, and games that are shared by link.
     */
    private fun attachAddress() {
        if (current.value.isEditing) return
        val written = known
        val found = PastedGame.trailing(written, site)?.takeIf { it.game.share != null } ?: return
        lookup?.cancel()
        lookup =
            scope.launch {
                val card = card(found.game) ?: return@launch
                if (text != written || current.value.isEditing) return@launch
                current.update { it.copy(game = card) }
                put(found.caption)
                save()
            }
    }

    companion object {
        const val MAX_PICTURES = 10

        /** From here on the field says how much is left. */
        private const val WARNING = 200

        /** More new characters at once than somebody types. */
        private const val PASTE = 8
        private const val SAVE_AFTER = 500L
    }
}
