package me.onvo.feature.compose.post

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.media.Gif
import me.onvo.domain.media.GifRepository
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.feature.compose.logic.PastedCard
import me.onvo.feature.compose.logic.PostLength
import me.onvo.feature.compose.logic.PostSpace
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.logic.SavedGame
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.logic.SavedQuote
import me.onvo.feature.compose.outbox.PostOutbox
import me.onvo.feature.compose.outbox.problem
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.store.isDraft
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.Handover
import me.onvo.navigation.ShareKind

/**
 * A new post or a quote while it is written: its words, its audience, one attachment and the
 * draft on this device. Sending it is up to the [outbox], which goes on after the composer closed.
 *
 * @param reopened the ID of an entry that did not go out and is written on.
 * @param afterwards outlives the composer, for the last write of a draft.
 */
class ComposeViewModel(
    private val shelf: Shelf<SavedPost>,
    private val outbox: PostOutbox,
    private val posts: PostsRepository,
    private val games: GamesRepository,
    private val gifs: GifRepository,
    private val session: SessionStore,
    private val reopened: Handover<String>,
    private val afterwards: CoroutineScope,
    private val saved: SavedStateHandle = SavedStateHandle(),
) : MviViewModel<ComposeState, ComposeIntent, ComposeEffect>(ComposeState()) {
    private var id = Shelf.newId()
    private var card: SavedCard? = null
    private var quote: SavedQuote? = null
    private var quotedPost: String? = null

    private var hasStarted = false

    /** The post is out or thrown away. Nothing may write the draft again. */
    private var isOver = false

    /** What the composer was opened with. Untouched it is no draft. */
    private var given = SavedPost()

    /** The draft as it came back. Without a change there is nothing to ask about. */
    private var kept: SavedPost? = null

    /** Addresses without a game. They stay text. */
    private val deadAddresses = mutableSetOf<String>()

    private var saving: Job? = null
    private var preparing: Job? = null
    private var filling: Job? = null
    private var quoting: Job? = null

    init {
        viewModelScope.launch {
            session.state.collect { now -> now.member?.let { update { copy(me = it.author).checked() } } }
        }
        viewModelScope.launch { shelf.entries.collect { showDrafts() } }
    }

    override fun onIntent(intent: ComposeIntent) {
        when (intent) {
            is ComposeIntent.Open -> open(intent.draft)
            is ComposeIntent.Write -> write(intent.text)
            is ComposeIntent.Insert -> {
                setText(joined(state.value.text.trimEnd(), intent.block) + "\n")
                changed()
            }
            is ComposeIntent.ChooseAudience -> change { copy(audience = intent.audience) }
            is ComposeIntent.ChooseTopic -> change { copy(topic = intent.topic) }
            is ComposeIntent.AttachPicture -> attach(intent)
            is ComposeIntent.AttachGif -> attach(intent.gif)
            is ComposeIntent.AttachGame -> {
                filling?.cancel()
                attach(SavedCard.Game(SavedGame(intent.ref)))
            }
            is ComposeIntent.AttachCatalog -> attach(SavedCard.Catalog(intent.pick))
            ComposeIntent.RemoveAttachment -> attach(null)
            ComposeIntent.StartOver -> startOver()
            is ComposeIntent.OpenDraft -> openOther(intent.id)
            is ComposeIntent.DeleteDraft -> viewModelScope.launch { shelf.remove(intent.id) }
            ComposeIntent.RetryQuote -> if (quoting?.isActive != true) quotedPost?.let(::loadQuote)
            ComposeIntent.Post -> post()
            ComposeIntent.Leave -> leave()
            ComposeIntent.SaveAndLeave -> {
                update { copy(asksAboutLeaving = false) }
                finish()
            }
            ComposeIntent.DiscardAndLeave -> discard()
            ComposeIntent.KeepWriting -> update { copy(asksAboutLeaving = false) }
            ComposeIntent.Pause -> saveNow()
        }
    }

    // Start

    private fun open(draft: ComposeDraft) {
        if (hasStarted) return
        hasStarted = true
        quotedPost = draft.quotePostId
        viewModelScope.launch {
            shelf.open(session.me?.id)
            val entry = entryFor(draft)
            // The person may have typed already.
            val typed = state.value.text
            if (entry != null) {
                show(entry)
                if (typed.isNotEmpty()) setText(joined(entry.content.text, typed))
            } else {
                begin(draft, typed)
            }
            saved[ENTRY] = id
            update { copy(isLoading = false).checked() }
            draft.quotePostId?.let(::loadQuote)
            showDrafts()
        }
    }

    /** The entry to go on with, if the composer was not opened for something new. */
    private fun entryFor(draft: ComposeDraft): Saved<SavedPost>? {
        reopened.take()?.let { wanted -> shelf[wanted]?.let { return it } }
        // The system ended the app in the middle of it.
        saved.get<String>(ENTRY)?.let { last ->
            id = last
            return shelf[last]
        }
        val drafts = shelf.entries.value.filter { it.isDraft }
        if (draft.quotePostId != null) return drafts.firstOrNull { it.content.quote?.post == draft.quotePostId }
        if (draft.brings) return null
        return drafts.firstOrNull { it.content.quote == null }
    }

    private suspend fun begin(
        draft: ComposeDraft,
        typed: String,
    ) {
        draft.gameId?.let { game ->
            val kind = if (draft.room != null) GameShareKind.Room else draft.kind.toDomain()
            val ref = games.peek(game)?.let { GameRef.of(it, kind, draft.room?.id) } ?: GameRef(game, kind, room = draft.room?.id)
            card = SavedCard.Game(SavedGame(ref))
            if (ref.title == null) fill(ref, address = null)
        }
        update { copy(attachment = card.shown()) }
        setText(draft.text)
        given = content
        if (typed.isNotEmpty()) setText(joined(draft.text, typed))
        changed()
    }

    private fun show(entry: Saved<SavedPost>) {
        id = entry.id
        val content = entry.content
        val problem = entry.problem
        card = content.card.takeUnless { problem?.losesCard == true }
        quote = content.quote
        given = SavedPost(quote = content.quote)
        kept = content.copy(card = card)
        update {
            copy(
                audience = content.audience,
                topic = content.topic,
                attachment = card.shown(),
                quote = content.quote?.let { QuotedCard(body = it.body, isLoading = true) },
                isRestored = problem == null,
                problem = problem,
            )
        }
        setText(content.text)
        // It is written on, so it no longer waits to be sent.
        if (!entry.isDraft) viewModelScope.launch { shelf.put(entry.copy(status = Status.Draft, content = this@ComposeViewModel.content)) }
    }

    private fun openOther(other: String) {
        if (other == id) return
        val entry = shelf[other] ?: return
        saveNow()
        preparing?.cancel()
        filling?.cancel()
        show(entry)
        saved[ENTRY] = id
        update { copy(isLoading = false).checked() }
        quotedPost = entry.content.quote?.post
        quotedPost?.let(::loadQuote)
        showDrafts()
    }

    // The words

    private fun write(text: String) {
        val old = state.value.text
        if (text == old) return
        update { copy(text = text, space = PostLength.space(text)) }
        changed()
        if (state.value.isQuote || state.value.isLoading) return
        PastedCard.find(old, text)?.let(::take)
    }

    /** Changes the words on behalf of the person. */
    private fun setText(text: String) =
        update { copy(text = text, textEdition = textEdition + 1, space = PostLength.space(text)).checked() }

    /** Turns a pasted game address into its card. A photo or a film stays, because a post carries one thing only. */
    private fun take(pasted: PastedCard) {
        val now = state.value.attachment
        if (pasted.address in deadAddresses || (now != Attachment.None && now !is Attachment.Game)) return
        setText(pasted.caption)
        attach(SavedCard.Game(SavedGame(pasted.ref)))
        fill(pasted.ref, pasted.address)
    }

    /**
     * An address holds an ID only. The name and the art come from the Store.
     *
     * @param address goes back into the text when there is no such game.
     */
    private fun fill(
        ref: GameRef,
        address: String?,
    ) {
        filling?.cancel()
        filling =
            viewModelScope.launch {
                val answer = games.load(ref.id)
                if ((card as? SavedCard.Game)?.game != SavedGame(ref)) return@launch
                when (answer) {
                    is AppResult.Success -> {
                        card = SavedCard.Game(SavedGame(GameRef.of(answer.value, ref.kind, ref.room, ref.shot)))
                        val isUntouched = given.card is SavedCard.Game && address == null
                        if (isUntouched) given = given.copy(card = card)
                        update { copy(attachment = card.shown()) }
                        changed()
                    }

                    is AppResult.Failure -> {
                        // The card can still be posted without a name. The server fills in the rest.
                        if (address == null || !answer.error.isNotFound) return@launch
                        deadAddresses += address
                        attach(null)
                        setText(joined(state.value.text, address, " "))
                    }
                }
            }
    }

    // Attachments

    private fun attach(next: SavedCard?) {
        preparing?.cancel()
        card = next
        change { copy(attachment = next.shown(), problem = problem?.takeUnless { it.losesCard }) }
    }

    private fun attach(picture: ComposeIntent.AttachPicture) = prepare {
        val name = shelf.addFile(picture.bytes, picture.look.extension)
        name?.let { SavedCard.Picture(it, picture.look, ratio(picture.width, picture.height)) }
    }

    private fun attach(gif: Gif) = prepare {
        when (val file = gifs.download(gif)) {
            is AppResult.Success ->
                shelf.addFile(file.value, SavedCard.Picture.Look.Gif.extension)?.let {
                    SavedCard.Picture(it, SavedCard.Picture.Look.Gif, ratio(gif.width, gif.height))
                }
            is AppResult.Failure -> null
        }
    }

    private fun prepare(work: suspend () -> SavedCard.Picture?) {
        preparing?.cancel()
        val before = card
        card = null
        update { copy(attachment = Attachment.Loading, problem = null).checked() }
        preparing =
            viewModelScope.launch {
                val picture = work()
                if (picture == null) send(ComposeEffect.Say("compose.problem.picture"))
                card = picture ?: before
                change { copy(attachment = card.shown()) }
            }
    }

    private fun SavedCard?.shown(): Attachment = when (this) {
        null -> Attachment.None
        is SavedCard.Picture -> Attachment.Picture(shelf.path(file), look, ratio)
        is SavedCard.Game -> Attachment.Game(game.ref)
        is SavedCard.Catalog -> Attachment.Catalog(pick)
    }

    // The quoted post

    private fun loadQuote(post: String) {
        quoting?.cancel()
        posts.peek(post)?.let(::showQuote)
        if (state.value.quote?.author != null) return
        update { copy(quote = (quote ?: QuotedCard()).copy(isLoading = true, isGone = false)).checked() }
        quoting =
            viewModelScope.launch {
                when (val answer = posts.load(post)) {
                    is AppResult.Success -> showQuote(answer.value)
                    is AppResult.Failure -> {
                        val isGone = answer.error.isNotFound
                        update { copy(quote = quote?.copy(isLoading = false, isGone = isGone)).checked() }
                    }
                }
            }
    }

    private fun showQuote(post: Post) {
        val saved = SavedQuote(post.id, post.postId ?: post.id, post.writer.username, post.body)
        quote = saved
        given = given.copy(quote = saved)
        kept = kept?.copy(quote = saved)
        update { copy(quote = QuotedCard(post.writer, post.body, isGone = !post.isPublic)).checked() }
    }

    // The draft

    private val content: SavedPost get() = state.value.run { SavedPost(text, audience, topic, card, this@ComposeViewModel.quote) }

    /** Leaving would lose something the person made. A card that came along and was never touched is not worth a question. */
    private val asksBeforeLeaving: Boolean get() = content.let { !it.isEmpty && it != given && it != kept }

    private fun change(make: ComposeState.() -> ComposeState) {
        update { make().checked() }
        changed()
    }

    private fun changed() {
        update { checked() }
        if (state.value.isLoading || isOver) return
        saving?.cancel()
        saving =
            viewModelScope.launch {
                delay(SAVE_PAUSE)
                save(id, content, given)
            }
    }

    /** Writes the draft now, on the way to the background and when the composer goes away. */
    private fun saveNow() {
        if (state.value.isLoading || isOver) return
        saving?.cancel()
        val id = id
        val content = content
        val given = given
        afterwards.launch { save(id, content, given) }
    }

    /** @param given as it was for this draft: another one can be open by the time this runs. */
    private suspend fun save(
        id: String,
        content: SavedPost,
        given: SavedPost,
    ) {
        // A text that was emptied must not come back, and an untouched card is no draft.
        if (content.isEmpty ||
            content == given
        ) {
            shelf.remove(id, forGood = false)
        } else {
            shelf.put(Saved(id, session.me?.id, content = content))
        }
    }

    private fun showDrafts() {
        val rows =
            shelf.entries.value
                .filter { it.id != id && (it.isDraft || it.problem != null) }
                .map { DraftRow(it.id, it.content.text.trim(), it.savedAt, it.content.card.shown(), it.content.quote != null, it.problem) }
        update { copy(drafts = rows.toImmutableList()) }
    }

    private fun startOver() {
        val old = id
        preparing?.cancel()
        filling?.cancel()
        saving?.cancel()
        id = Shelf.newId()
        saved[ENTRY] = id
        card = null
        kept = null
        given = SavedPost(quote = quote)
        update { copy(audience = PostAudience.Public, topic = null, attachment = Attachment.None, isRestored = false, problem = null) }
        setText("")
        viewModelScope.launch { shelf.remove(old) }
    }

    // The end

    private fun post() {
        if (!state.value.canPost) return
        if (!state.value.isQuote && card !is SavedCard.Picture && card !is SavedCard.Catalog) {
            PastedCard.find(state.value.text)?.takeIf { it.address !in deadAddresses }?.let {
                // The words go out without it, so the field does not have to change any more.
                update { copy(text = it.caption) }
                if ((card as? SavedCard.Game)?.game?.id != it.ref.id) card = SavedCard.Game(SavedGame(it.ref))
            }
        }
        isOver = true
        saving?.cancel()
        update { copy(canPost = false) }
        val entry = Saved(id, session.me?.id, content = content)
        afterwards.launch { outbox.send(entry) }
        send(ComposeEffect.Sent)
    }

    private fun leave() {
        when {
            state.value.asksAboutLeaving -> update { copy(asksAboutLeaving = false) }
            asksBeforeLeaving -> update { copy(asksAboutLeaving = true) }
            else -> finish()
        }
    }

    private fun finish() {
        saveNow()
        isOver = true
        send(ComposeEffect.Close)
    }

    private fun discard() {
        isOver = true
        saving?.cancel()
        update { copy(asksAboutLeaving = false) }
        val id = id
        afterwards.launch { shelf.remove(id) }
        send(ComposeEffect.Close)
    }

    /** A link or a push can close the composer without asking. */
    override fun onCleared() {
        saveNow()
    }

    private fun ComposeState.checked(): ComposeState {
        val hasWords = text.isNotBlank()
        val hasContent = if (isQuote) hasWords else hasWords || attachment != Attachment.None
        val quoteIsReady = quote == null || (this@ComposeViewModel.quote != null && !quote.isGone)
        return copy(
            canPost =
                !isLoading &&
                    !isOver &&
                    me != null &&
                    hasContent &&
                    quoteIsReady &&
                    attachment != Attachment.Loading &&
                    space !is PostSpace.Over,
        )
    }

    private companion object {
        const val ENTRY = "entry"
        val SAVE_PAUSE = 500.milliseconds

        /** The composer was opened for something of its own, not to go on with the last draft. */
        val ComposeDraft.brings: Boolean get() = text.isNotBlank() || gameId != null || media.isNotEmpty()

        val SavedCard.Picture.Look.extension: String
            get() =
                when (this) {
                    SavedCard.Picture.Look.Photo -> "jpg"
                    SavedCard.Picture.Look.Drawing -> "png"
                    SavedCard.Picture.Look.Gif -> "webp"
                }

        fun ratio(
            width: Int,
            height: Int,
        ): Float = if (width > 0 && height > 0) width.toFloat() / height else 1f

        fun joined(
            first: String,
            second: String,
            by: String = "\n",
        ): String = listOf(first, second).filter { it.isNotEmpty() }.joinToString(by)

        fun ShareKind.toDomain(): GameShareKind = when (this) {
            ShareKind.Game -> GameShareKind.Game
            ShareKind.Invite -> GameShareKind.Invite
            ShareKind.Room -> GameShareKind.Room
        }
    }
}
