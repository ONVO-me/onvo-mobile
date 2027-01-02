package me.onvo.feature.stories.viewer

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.text.fits
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryOpening
import me.onvo.domain.stories.StoryPlaces
import me.onvo.domain.stories.StoryPublishing
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.Sheet

/**
 * Finds a story and plays it with everything that belongs to it. The rules of playing are in
 * [StoryPlayback]; this class owns the clock, reads the stories and talks to the server.
 *
 * @param clock milliseconds of a clock that only moves forward.
 */
class StoryViewerViewModel(
    private val target: Sheet.Story,
    private val stories: StoriesRepository,
    private val session: SessionStore,
    private val follows: FollowsRepository,
    private val desk: StoryDesk,
    private val drafts: StoryDrafts,
    val clock: () -> Long = monotonicClock(),
    private val calendar: Clock = Clock.System,
) : MviViewModel<StoryViewerState, StoryViewerIntent, StoryViewerEffect>(StoryViewerState()) {
    private val viewer = "viewer-${target.id}-${hashCode()}"
    private var loading: Job? = null
    private var timer: Job? = null
    private var visit: Job? = null
    private var ending: Job? = null
    private var isPanelDue = target.panel != null
    private val watched = mutableMapOf<String, Job>()

    /** The server said that these are gone. */
    private val gone = mutableSetOf<String>()

    private val rules =
        object : StoryPlayback.Rules {
            override fun skips(id: String): Boolean {
                val story = stories.peek(id) ?: return true
                return isOver(story) || follows.relationships.value.isBlocked(story.user.id)
            }

            override fun isSeen(id: String): Boolean = stories.peek(id)?.seen == true

            override fun lengthOf(id: String): Long =
                (state.value.stories[id] ?: stories.peek(id))?.video?.playTimeMs ?: StoryPlayback.LENGTH
        }

    init {
        stories.startWatching(viewer)
        viewModelScope.launch {
            session.state.map { it.member }.distinctUntilChanged().collect { member ->
                val me = member?.author
                val kept = me?.let { drafts.of(it.id) }.orEmpty().toPersistentMap()
                update { copy(me = me, drafts = kept) }
                countPlaces()
            }
        }
        viewModelScope.launch { stories.tray.collect { countPlaces() } }
        viewModelScope.launch { stories.publishing.collect { countPlaces() } }
        viewModelScope.launch {
            stories.failures.collect { tell(if (it is AppError.Network.RateLimited) StoryNews.TooFast else StoryNews.LikeFailed) }
        }
        viewModelScope.launch {
            follows.relationships.map { it.blocked }.distinctUntilChanged().collect { blocked ->
                if (state.value.playback?.person in blocked) play { nextPerson(clock(), rules) }
            }
        }
        load()
    }

    override fun onCleared() = stories.stopWatching(viewer)

    override fun onIntent(intent: StoryViewerIntent) {
        when (intent) {
            StoryViewerIntent.Load -> load()
            is StoryViewerIntent.Ready -> play { ready(intent.id, clock()) }
            StoryViewerIntent.Reload -> play { waiting(clock()) }
            is StoryViewerIntent.Pause -> play { set(intent.reason, intent.isOn, clock()) }
            StoryViewerIntent.Next -> play { next(clock(), rules) }
            StoryViewerIntent.Back -> play { back(clock(), rules) }
            StoryViewerIntent.NextPerson -> play { nextPerson(clock(), rules) }
            StoryViewerIntent.PreviousPerson -> play { previousPerson(clock(), rules) }
            StoryViewerIntent.ToggleLike -> toggleLike()
            is StoryViewerIntent.Write -> write(intent.text)
            StoryViewerIntent.SendReply -> state.value.story?.let { send(it, state.value.draft.trim(), isDraft = true) }
            is StoryViewerIntent.React -> state.value.story?.let { send(it, intent.sign, isDraft = false) }
            is StoryViewerIntent.Show -> show(intent.panel)
            StoryViewerIntent.OpenBelow -> openBelow()
            is StoryViewerIntent.Ask -> ask(intent.question)
            StoryViewerIntent.Delete -> delete()
            StoryViewerIntent.SavePicture -> save()
        }
    }

    // Finding the story

    private fun load() {
        if (state.value.playback != null || loading?.isActive == true) return
        update { copy(absence = null) }
        loading =
            viewModelScope.launch {
                when (val answer = stories.open(target.id, target.order)) {
                    is AppResult.Success -> if (canBeSeen(answer.value.story)) start(answer.value) else fail(StoryAbsence.Unavailable)
                    is AppResult.Failure ->
                        fail(
                            when {
                                answer.error.isNotFound || answer.error.isForbidden -> StoryAbsence.Unavailable
                                desk.isOnline -> StoryAbsence.Failed
                                else -> StoryAbsence.Offline
                            },
                        )
                }
            }
    }

    private fun fail(absence: StoryAbsence) = update { copy(absence = absence) }

    /** The address may name somebody else, and the time of the story may be over. Authors can still look at theirs. */
    private fun canBeSeen(story: Story): Boolean = isOwner(target.owner, story) &&
        (!isOver(story) || story.user.id == me?.id) &&
        !follows.relationships.value.isBlocked(story.user.id)

    /** Alerts carry the own name, also for an answer below the story of somebody else. */
    private fun isOwner(
        owner: String?,
        story: Story,
    ): Boolean {
        val people = listOfNotNull(story.user, me)
        return owner == null || people.any { owner == it.id || owner.equals(it.username, ignoreCase = true) }
    }

    private fun start(opening: StoryOpening) {
        val stops = opening.order.map { id -> StoryStop(id, (stories.peek(id) ?: opening.story.takeIf { it.id == id })?.user?.id ?: id) }
        val alone = listOf(StoryStop(opening.story.id, opening.story.user.id))
        val order = if (stops.any { it.id == opening.story.id }) stops else alone
        update {
            copy(
                playback = StoryPlayback.of(order, opening.story.id, opening.story.video?.playTimeMs ?: StoryPlayback.LENGTH),
                stories = this.stories.put(opening.story.id, opening.story),
                over = if (isOver(opening.story)) over.add(opening.story.id) else over,
            )
        }
        arrive()
        if (isPanelDue) openPanel()
    }

    /** What the link asked for. The viewer stands still first, so that nobody loses the thread. */
    private fun openPanel() {
        isPanelDue = false
        viewModelScope.launch {
            delay(PANEL_DELAY)
            val now = state.value
            val story = now.story ?: return@launch
            if (now.panel != null || (!now.isOwn(story) && now.isOver(story.id))) return@launch
            when (target.panel) {
                AppLink.StoryPanel.Comments -> show(StoryPanel.Comments)
                AppLink.StoryPanel.Viewers -> if (now.isOwn(story)) show(StoryPanel.Activity(showsLikes = false))
                AppLink.StoryPanel.Likes -> if (now.isOwn(story)) show(StoryPanel.Activity(showsLikes = true))
                null -> Unit
            }
        }
    }

    // Playing

    private fun play(step: StoryPlayback.() -> StoryPlayback) {
        val old = state.value.playback ?: return
        val stepped = old.step()
        if (stepped == old) return
        val moves = stepped.current != old.current
        // What lay over the last story went with it.
        val new = if (moves) stepped.set(StoryPause.Sheet, false, clock()).set(StoryPause.Question, false, clock()) else stepped
        update { copy(playback = new) }
        if (moves) {
            update { copy(replyProblem = null, panel = null, question = null) }
            arrive()
        }
        if (new.run != old.run) runDown(new)
        if (new.isReady && (!old.isReady || moves)) glance(new.current)
        if (new.isOver && !old.isOver) send(StoryViewerEffect.Close)
    }

    private fun runDown(playback: StoryPlayback) {
        timer?.cancel()
        if (!playback.isRunning) return
        timer =
            viewModelScope.launch {
                delay(playback.remaining(clock()))
                play { next(clock(), rules) }
            }
    }

    /** A look while stepping through does not count as seen. */
    private fun glance(id: String) {
        visit?.cancel()
        visit =
            viewModelScope.launch {
                delay(GLANCE)
                val now = state.value
                val story = now.story?.takeIf { it.id == id } ?: return@launch
                if (!now.isOwn(story) && !now.isOver(id)) stories.saw(id, tells = now.isMember)
            }
    }

    /** Another story is on screen: follow it and the ones around it. */
    private fun arrive() {
        val playback = state.value.playback ?: return
        val before = playback.peekPreviousPerson(rules)
        val after = playback.peekNextPerson(rules)
        update { copy(before = before, after = after) }
        val near =
            buildSet {
                add(playback.current)
                addAll(playback.upcoming(rules))
                listOfNotNull(playback.previous(rules), before?.id, after?.id).forEach(::add)
            }
        (watched.keys - near).forEach { watched.remove(it)?.cancel() }
        near.filterNot(watched::containsKey).forEach { id -> watched[id] = viewModelScope.launch { follow(id) } }
        waitForEnd(playback.current)
    }

    private suspend fun follow(id: String) {
        stories.observe(id).collect { story ->
            if (story == null) {
                // The last picture of it stays, with the words that it is over.
                if (id in state.value.stories) update { copy(over = over.add(id)) }
                return@collect
            }
            update { copy(stories = this.stories.put(id, story), over = if (isOver(story)) over.add(id) else over) }
            if (id == state.value.playback?.current) {
                val targetMs = story.video?.playTimeMs ?: StoryPlayback.LENGTH
                if (state.value.playback?.durationMs != targetMs) {
                    play { withDuration(targetMs) }
                }
                waitForEnd(id)
            }
            if (story.imageUrl == null && story.game != null && id !in state.value.art) {
                desk.art(story)?.let { address -> update { copy(art = art.put(id, address)) } }
            }
        }
    }

    private fun waitForEnd(id: String) {
        ending?.cancel()
        val end = state.value.stories[id]?.expiresAt ?: return
        ending =
            viewModelScope.launch {
                val left = end - calendar.now()
                if (left.isPositive()) delay(left + 100.milliseconds)
                update { copy(over = over.add(id)) }
            }
    }

    private fun isOver(story: Story): Boolean = story.id in gone || story.hasEnded(calendar.now())

    // What people do

    private val me get() =
        session.state.value.member
            ?.author

    private fun toggleLike() {
        val story = state.value.story ?: return
        if (!state.value.isMember || state.value.isOver(story.id)) return
        if (!desk.isOnline) return tell(StoryNews.Offline)
        stories.setLiked(story.id, !story.liked)
    }

    private fun write(text: String) {
        val story = state.value.story ?: return
        val me = me ?: return
        drafts.keep(me.id, story.id, text)
        update {
            copy(
                drafts = if (text.isEmpty()) drafts.remove(story.id) else drafts.put(story.id, text),
                replyProblem = if (text.isEmpty()) replyProblem else null,
            )
        }
    }

    private fun send(
        story: Story,
        text: String,
        isDraft: Boolean,
    ) {
        val me = me ?: return
        if (state.value.isSending || state.value.isOwn(story) || text.isBlank() || !text.fits(REPLY_LIMIT)) return
        if (!desk.isOnline) return update { copy(replyProblem = ReplyProblem.Offline) }
        update { copy(replyProblem = null) }
        play { set(StoryPause.Sending, true, clock()) }
        viewModelScope.launch {
            val answer = desk.reply(story, text)
            when (answer) {
                is AppResult.Success -> {
                    if (isDraft) {
                        drafts.keep(me.id, story.id, "")
                        update { copy(drafts = drafts.remove(story.id)) }
                    }
                    send(StoryViewerEffect.ReplySent(story.user))
                }
                is AppResult.Failure -> refuse(story, answer.error)
            }
            play { set(StoryPause.Sending, false, clock()) }
        }
    }

    private fun refuse(
        story: Story,
        error: AppError,
    ) {
        when {
            error.isNotFound -> {
                gone += story.id
                update { copy(over = over.add(story.id)) }
                tell(StoryNews.EndedBeforeReply)
            }
            error.isForbidden || error.status == 422 -> update { copy(replyProblem = ReplyProblem.NotAccepted) }
            else -> update { copy(replyProblem = ReplyProblem.Failed) }
        }
    }

    private fun show(panel: StoryPanel?) {
        val managed = state.value.panel == StoryPanel.Manage && panel == null
        update { copy(panel = panel) }
        play { set(StoryPause.Sheet, panel != null, clock()) }
        // An invitation that was ended or got a room is another story now.
        if (managed) viewModelScope.launch { stories.refresh(StoriesRepository.Reason.Changed) }
    }

    /** The author can still look at what came of a story that has ended. */
    private fun openBelow() {
        val story = state.value.story ?: return
        when {
            state.value.isOwn(story) -> show(StoryPanel.Activity(showsLikes = false))
            !state.value.isOver(story.id) -> show(StoryPanel.Comments)
        }
    }

    private fun ask(question: StoryQuestion?) {
        update { copy(panel = null, question = question) }
        // First the question holds the story, then the sheet lets go of it.
        play { set(StoryPause.Question, question != null, clock()).set(StoryPause.Sheet, false, clock()) }
    }

    private fun delete() {
        val story = state.value.story ?: return
        if (!state.value.isOwn(story) || state.value.isSending) return
        update { copy(question = null) }
        play { set(StoryPause.Sending, true, clock()).set(StoryPause.Question, false, clock()) }
        viewModelScope.launch {
            val answer = stories.delete(story.id)
            play { set(StoryPause.Sending, false, clock()) }
            when {
                answer is AppResult.Success || (answer as? AppResult.Failure)?.error?.isNotFound == true -> {
                    gone += story.id
                    play { if (current == story.id) next(clock(), rules) else this }
                }
                else -> tell(StoryNews.DeleteFailed)
            }
        }
    }

    private fun save() {
        val story = state.value.story ?: return
        val address = story.imageUrl ?: state.value.art[story.id] ?: return
        if (!state.value.isOwn(story) || state.value.isSaving) return
        update { copy(isSaving = true, panel = null) }
        play { set(StoryPause.Sheet, false, clock()) }
        viewModelScope.launch {
            val result = desk.save(address, "onvo-story-${story.id}")
            update { copy(isSaving = false) }
            tell(
                when (result) {
                    PictureSaving.Done -> StoryNews.PictureSaved
                    PictureSaving.NotAllowed -> StoryNews.PictureNotAllowed
                    PictureSaving.Failed -> StoryNews.PictureNotSaved
                },
            )
        }
    }

    private fun countPlaces() {
        val member = session.state.value.member
        val live =
            stories.tray.value
                .rings(member?.id)
                .own
                ?.stories
                ?.size ?: 0
        val limit = if (member?.permissions?.isPlus == true) PLUS_PLACES else 1
        val canAdd = member != null && stories.publishing.value == StoryPublishing.Idle && !StoryPlaces(live, limit).isFull
        update { copy(canAdd = canAdd) }
    }

    private fun tell(news: StoryNews) = send(StoryViewerEffect.Tell(news))

    companion object {
        const val REPLY_LIMIT = 1000
        const val PLUS_PLACES = 20
        private const val PANEL_DELAY = 450L
        private const val GLANCE = 400L

        private fun monotonicClock(): () -> Long {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().inWholeMilliseconds }
        }
    }
}

/** An invitation or a room that its author can steer from here. */
internal val Story.canBeManaged: Boolean get() = game?.let { it.kind != GameShareKind.Game } == true
