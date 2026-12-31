package me.onvo.feature.stories.row

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryMutes
import me.onvo.domain.stories.StoryPlaces
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.StoryTray
import me.onvo.feature.stories.viewer.StoryViewerViewModel.Companion.PLUS_PLACES
import me.onvo.mvi.MviViewModel

class StoryRowViewModel(
    private val stories: StoriesRepository,
    private val session: SessionStore,
    private val follows: FollowsRepository,
    private val mutes: StoryMutes,
    private val preferences: PreferencesRepository? = null,
    private val calendar: Clock = Clock.System,
) : MviViewModel<StoryRowState, StoryRowIntent, StoryRowEffect>(StoryRowState()) {
    private var nextEnd: Job? = null

    init {
        viewModelScope.launch {
            combine(stories.tray, session.state, follows.relationships, mutes.people, stories.publishing) { _, _, _, _, _ -> }
                .collect { show() }
        }
        preferences?.let { prefs ->
            viewModelScope.launch {
                prefs.preferences
                    .map { it.shown?.ring }
                    .distinctUntilChanged()
                    .collect { show() }
            }
        }
        viewModelScope.launch {
            // Following brings stories, blocking takes them away, and another account has its own.
            combine(follows.relationships, session.state) { people, now -> Triple(people.follows, people.blocks, now.member?.id) }
                .distinctUntilChanged()
                .drop(1)
                .collect { stories.refresh(StoriesRepository.Reason.Changed) }
        }
        viewModelScope.launch {
            stories.tray
                .map { it.stories }
                .distinctUntilChanged()
                .collect { keepUp(it) }
        }
    }

    override fun onIntent(intent: StoryRowIntent) {
        when (intent) {
            StoryRowIntent.Appear -> {
                show()
                viewModelScope.launch { stories.refresh() }
            }
            StoryRowIntent.Retry -> viewModelScope.launch { stories.refresh(StoriesRepository.Reason.Changed) }
            is StoryRowIntent.Mute -> {
                mutes.set(intent.person.id, intent.isMuted)
                if (intent.isMuted) send(StoryRowEffect.Muted(intent.person))
            }
            is StoryRowIntent.AskToDelete -> update { copy(deleting = intent.story) }
            StoryRowIntent.Delete -> delete()
        }
    }

    private fun show() {
        val tray: StoryTray = stories.tray.value
        val member = session.state.value.member
        val rings = tray.rings(member?.id, follows.relationships.value.blocked, calendar.now())
        val quiet = mutes.people.value
        val live = rings.own?.stories?.size ?: 0
        val isPlus = member?.permissions?.isPlus == true
        val limit = if (isPlus) PLUS_PLACES else 1
        update {
            copy(
                me = member?.author,
                isPlus = isPlus,
                ownRingStyle = preferences?.preferences?.value?.shown?.ring,
                own = rings.own,
                others = rings.others.filter { it.id !in quiet }.toImmutableList(),
                muted = rings.others.filter { it.id in quiet }.toImmutableList(),
                isLoaded = tray.isLoaded,
                hasFailed = !tray.isLoaded && tray.error != null,
                isRetrying = tray.isLoading,
                publishing = stories.publishing.value,
                canAdd = live > 0 && stories.publishing.value == StoryPublishing.Idle && !StoryPlaces(live, limit).isFull,
            )
        }
    }

    /** A story leaves the row the moment its time is over. */
    private fun keepUp(running: List<Story>) {
        nextEnd?.cancel()
        nextEnd =
            viewModelScope.launch {
                while (true) {
                    val now = calendar.now()
                    val end = running.mapNotNull { it.expiresAt }.filter { it > now }.minOrNull() ?: return@launch
                    delay(end - now + 100.milliseconds)
                    show()
                }
            }
    }

    private fun delete() {
        val story = state.value.deleting ?: return
        update { copy(deleting = null) }
        viewModelScope.launch {
            val answer = stories.delete(story.id)
            if (answer is AppResult.Failure && !answer.error.isNotFound) send(StoryRowEffect.DeleteFailed)
        }
    }
}
