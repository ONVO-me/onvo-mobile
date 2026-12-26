package me.onvo.feature.games.replies

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.RatingsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

class GameRepliesViewModel(
    private val game: String,
    /** The comment a link or a notification is about. */
    private val comment: String?,
    private val games: GamesRepository,
    comments: GameCommentsRepository,
    ratings: RatingsRepository,
    session: SessionStore,
    network: NetworkStatus,
) : MviViewModel<GameRepliesState, GameRepliesIntent, RepliesNotice>(GameRepliesState(game)) {
    private val replies = RepliesModel(game, viewModelScope, comments, games, ratings, session, ::send)
    private var hasLooked = false

    init {
        viewModelScope.launch { replies.state.collect { update { copy(replies = it) } } }
        viewModelScope.launch {
            games.observe(game).collect { card -> update { copy(title = card?.title, replyCount = card?.replyCount ?: 0) } }
        }
        viewModelScope.launch { network.isOnline.collect { update { copy(isOnline = it) } } }
        viewModelScope.launch {
            // Loads again for another person, and when the connection is back.
            combine(session.state.map { it.member?.id }.distinctUntilChanged(), network.isOnline) { me, isOnline -> me to isOnline }
                .distinctUntilChanged()
                .collect { load() }
        }
    }

    private suspend fun load() {
        if (games.peek(game) == null) games.load(game)
        val isLoaded = replies.refresh()
        if (comment != null && !hasLooked && isLoaded) {
            hasLooked = true
            if (replies.find(comment) != null) update { copy(target = comment) }
        }
    }

    override fun onIntent(intent: GameRepliesIntent) {
        when (intent) {
            is GameRepliesIntent.Replies -> replies.onIntent(intent.intent)
            GameRepliesIntent.Refresh -> refresh()
            GameRepliesIntent.Arrived -> highlight()
        }
    }

    private fun refresh() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                replies.refresh()
            } finally {
                update { copy(isRefreshing = false) }
            }
        }
    }

    private fun highlight() {
        val target = state.value.target ?: return
        update { copy(target = null, highlighted = target) }
        viewModelScope.launch {
            delay(HIGHLIGHT)
            update { copy(highlighted = null) }
        }
    }

    private companion object {
        val HIGHLIGHT = 2.5.seconds
    }
}
