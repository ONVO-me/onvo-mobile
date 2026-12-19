package me.onvo.presentation.feature.home.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Effect
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Intent
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.State

/**
 * Presentation logic for the full thread detail screen, porting iOS `ThreadDetailModel`
 * (`ThreadDetailView.swift`) onto the shared [PostInteractionStore].
 *
 * Handles:
 * - Monotonic revision + session-version stale-response guarding on load/refresh.
 * - Buffering locally confirmed replies during an in-flight load so a lagging refresh never drops them.
 * - HTTP 404/403 mapping into [ThreadLoadState.Gone].
 * - Fire-and-forget `"open"` feed engagement event after successful load.
 * - Optimistic like/bookmark/repost via [PostInteractionStore] with error surfacing on rollback.
 * - Optimistic [PendingReply] rows with inline Retry and Cancel, plus reply-added event emission
 *   when a direct reply to the root answer confirms.
 */
class ThreadDetailViewModel(
    private val feedRepository: FeedRepository,
    private val messagingRepository: MessagingRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
    private val viewerIdentity: StateFlow<ThreadViewerIdentity> = MutableStateFlow(ThreadViewerIdentity()),
    private val onRecordOpenEvent: (suspend (answerId: String) -> Unit)? = null,
    private val onReplyAdded: ((postId: String) -> Unit)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(State(viewer = viewerIdentity.value))
    val state: StateFlow<State> = _state.asStateFlow()

    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    private var revision: Int = 0
    private var currentPostId: String? = null
    private var currentSession: Long = interactions.sessionVersion
    private var pendingCounter: Long = 0L
    private var receivedDuringLoad: MutableList<Post>? = null

    init {
        observeInteractions()
        observeViewerIdentity()
    }

    fun onIntent(intent: Intent) {
        when (intent) {
            is Intent.Load -> load(intent.postId, intent.focusMessageId, intent.force)
            Intent.Refresh -> {
                val activePostId = currentPostId ?: _state.value.postId
                if (activePostId.isNotBlank()) {
                    load(activePostId, _state.value.focusMessageId, force = true)
                }
            }
            Intent.ToggleLike -> toggleEngagement { interactions.toggleLike(it) }
            Intent.ToggleBookmark -> toggleEngagement { interactions.toggleBookmark(it) }
            Intent.ToggleRepost -> toggleEngagement { interactions.toggleRepost(it) }
            is Intent.SetReplyingTo -> {
                _state.update { it.copy(replyingTo = intent.post) }
                if (intent.post != null) {
                    viewModelScope.launch { _effect.send(Effect.FocusComposer) }
                }
            }
            is Intent.SetAnonymousReply -> {
                _state.update { it.copy(isAnonymousReply = intent.anonymous) }
            }
            is Intent.SendReply -> sendReply(intent.body)
            is Intent.RetryPending -> retryPending(intent.pendingId)
            is Intent.CancelPending -> cancelPending(intent.pendingId)
            is Intent.ApplyUpdatedPost -> applyUpdatedPost(intent.post)
        }
    }

    private fun observeInteractions() {
        viewModelScope.launch {
            interactions.posts.collect { cache ->
                if (resetForChangedSession()) return@collect
                _state.update { s ->
                    val thread = s.thread ?: return@update s
                    val overlaid = thread.overlay(cache)
                    s.copy(
                        thread = overlaid,
                        replyEntries = buildReplyEntries(overlaid, s.pending),
                    )
                }
            }
        }
    }

    private fun observeViewerIdentity() {
        viewModelScope.launch {
            viewerIdentity.collect { identity ->
                _state.update { it.copy(viewer = identity) }
            }
        }
    }

    private fun resetForChangedSession(): Boolean {
        if (currentSession == interactions.sessionVersion) return false
        currentSession = interactions.sessionVersion
        revision++
        currentPostId = null
        receivedDuringLoad = null
        _state.value = State(
            loadState = ThreadLoadState.Loading,
            viewer = viewerIdentity.value,
        )
        return true
    }

    private fun load(
        postId: String,
        focusMessageId: String?,
        force: Boolean,
    ) {
        if (postId.isBlank()) return
        resetForChangedSession()

        val samePost = currentPostId == postId
        if (!force && samePost && _state.value.thread != null) {
            if (_state.value.focusMessageId != focusMessageId) {
                _state.update { it.copy(focusMessageId = focusMessageId) }
            }
            return
        }

        currentPostId = postId
        val token = ++revision
        val session = interactions.sessionVersion
        currentSession = session
        val inFlightBuffer = mutableListOf<Post>()
        receivedDuringLoad = inFlightBuffer

        _state.update { s ->
            val keepExisting = samePost && s.thread != null
            s.copy(
                postId = postId,
                loadState = if (keepExisting) s.loadState else ThreadLoadState.Loading,
                isRefreshing = keepExisting,
                thread = if (keepExisting) s.thread else null,
                focusMessageId = focusMessageId,
                sentMessageId = if (samePost) s.sentMessageId else null,
                pending = if (samePost) s.pending else persistentListOf(),
                replyEntries = if (keepExisting) s.replyEntries else persistentListOf(),
                replyingTo = if (samePost) s.replyingTo else null,
                isAnonymousReply = if (samePost) s.isAnonymousReply else false,
            )
        }

        viewModelScope.launch {
            try {
                val fetchRootId = focusMessageId?.takeIf { it.isNotBlank() } ?: postId
                val result = withContext(dispatchers.io) {
                    feedRepository.fetchThread(rootId = fetchRootId, threadId = postId)
                }
                if (token != revision || session != interactions.sessionVersion) return@launch

                when (result) {
                    is AppResult.Success -> {
                        var loaded = result.value
                        val buffered = inFlightBuffer.toList()
                        receivedDuringLoad = null
                        for (reply in buffered) {
                            loaded = loaded.insertConfirmedReply(reply, canonicalPostId = postId)
                        }
                        val allNodes = buildList {
                            add(loaded.root)
                            loaded.root.question?.let(::add)
                            addAll(loaded.replies)
                            addAll(loaded.previous)
                        }
                        interactions.seed(allNodes, session)
                        val overlaid = loaded.overlay(interactions.posts.value)
                        _state.update { s ->
                            s.copy(
                                postId = postId,
                                loadState = ThreadLoadState.Loaded,
                                isRefreshing = false,
                                thread = overlaid,
                                replyEntries = buildReplyEntries(overlaid, s.pending),
                            )
                        }
                        recordOpenEvent(overlaid.root.id)
                    }
                    is AppResult.Failure -> {
                        receivedDuringLoad = null
                        val statusCode = (result.error as? AppError.Network.ClientError)?.statusCode
                        if (statusCode == 404 || statusCode == 403) {
                            _state.update { s ->
                                s.copy(
                                    postId = postId,
                                    loadState = ThreadLoadState.Gone,
                                    isRefreshing = false,
                                    thread = null,
                                    pending = persistentListOf(),
                                    replyEntries = persistentListOf(),
                                    replyingTo = null,
                                    sentMessageId = null,
                                )
                            }
                        } else {
                            val errorText = result.error.toThreadErrorUiText()
                            if (_state.value.thread != null) {
                                _state.update { it.copy(isRefreshing = false) }
                                _effect.send(Effect.ShowError(errorText))
                            } else {
                                _state.update { s ->
                                    s.copy(
                                        postId = postId,
                                        loadState = ThreadLoadState.Failed(errorText),
                                        isRefreshing = false,
                                    )
                                }
                            }
                        }
                    }
                }
            } finally {
                if (token == revision) {
                    receivedDuringLoad = null
                }
            }
        }
    }

    private fun recordOpenEvent(answerId: String) {
        val recorder = onRecordOpenEvent ?: return
        if (answerId.isBlank()) return
        viewModelScope.launch {
            runCatching {
                withContext(dispatchers.io) {
                    recorder(answerId)
                }
            }
        }
    }

    private fun toggleEngagement(action: suspend (postId: String) -> AppResult<Unit, AppError>) {
        val answerId = _state.value.thread?.root?.id ?: return
        viewModelScope.launch {
            val result = action(answerId)
            if (result is AppResult.Failure) {
                _effect.send(Effect.ShowError(result.error.toThreadErrorUiText()))
            }
        }
    }

    private fun sendReply(rawBody: String) {
        val body = rawBody.trim()
        val current = _state.value
        if (body.isEmpty() || current.isSending || current.thread == null) return

        val parentId = current.replyingTo?.id
        val anonymous = current.isAnonymousReply
        val pendingReply = PendingReply(
            id = "pending-${++pendingCounter}",
            body = body,
            parentMessageId = parentId,
            isAnonymous = anonymous,
            failed = false,
        )

        _state.update { s ->
            val updatedPending = (s.pending + pendingReply).toPersistentList()
            val thread = s.thread
            s.copy(
                pending = updatedPending,
                replyEntries = if (thread != null) buildReplyEntries(thread, updatedPending) else s.replyEntries,
                replyingTo = null,
                isSending = true,
            )
        }

        viewModelScope.launch {
            deliverPending(pendingReply.id, clearSendingFlag = true)
        }
    }

    private fun retryPending(pendingId: String) {
        if (_state.value.pending.none { it.id == pendingId }) return
        viewModelScope.launch {
            deliverPending(pendingId, clearSendingFlag = false)
        }
    }

    private fun cancelPending(pendingId: String) {
        _state.update { s ->
            val updatedPending = s.pending.filterNot { it.id == pendingId }.toPersistentList()
            val thread = s.thread
            s.copy(
                pending = updatedPending,
                replyEntries = if (thread != null) buildReplyEntries(thread, updatedPending) else persistentListOf(),
            )
        }
    }

    private suspend fun deliverPending(
        pendingId: String,
        clearSendingFlag: Boolean,
    ) {
        try {
            val target = _state.value.pending.firstOrNull { it.id == pendingId } ?: return
            val activeThread = _state.value.thread ?: return
            val session = interactions.sessionVersion
            val canonicalPostId = _state.value.postId
                .ifBlank { activeThread.root.threadId ?: activeThread.root.id }

            _state.update { s ->
                val updatedPending = s.pending.map { item ->
                    if (item.id == pendingId) item.copy(failed = false) else item
                }.toPersistentList()
                val thread = s.thread
                s.copy(
                    pending = updatedPending,
                    replyEntries = if (thread != null) buildReplyEntries(thread, updatedPending) else s.replyEntries,
                )
            }

            val result = withContext(dispatchers.io) {
                messagingRepository.createComment(
                    postId = canonicalPostId,
                    parentMessageId = target.parentMessageId,
                    content = PostContent.Text(target.body),
                    anonymous = target.isAnonymous,
                )
            }

            if (session != interactions.sessionVersion) return

            when (result) {
                is AppResult.Success -> {
                    val rootId = _state.value.thread?.root?.id ?: activeThread.root.id
                    val normalized = result.value.copy(
                        isRoot = false,
                        threadId = result.value.threadId ?: canonicalPostId,
                        replyToId = result.value.replyToId ?: target.parentMessageId ?: rootId,
                    )
                    receivedDuringLoad?.add(normalized)
                    interactions.publish(normalized, session)

                    _state.update { s ->
                        val updatedPending = s.pending.filterNot { it.id == pendingId }.toPersistentList()
                        val curThread = s.thread
                        if (curThread == null) {
                            s.copy(pending = updatedPending)
                        } else {
                            val withReply = curThread
                                .appendConfirmedReplyWithoutCounting(normalized, canonicalPostId)
                                .overlay(interactions.posts.value)
                            s.copy(
                                thread = withReply,
                                sentMessageId = normalized.id,
                                pending = updatedPending,
                                replyEntries = buildReplyEntries(withReply, updatedPending),
                            )
                        }
                    }

                    if (normalized.replyToId == rootId) {
                        onReplyAdded?.invoke(canonicalPostId)
                    }
                }
                is AppResult.Failure -> {
                    _state.update { s ->
                        val updatedPending = s.pending.map { item ->
                            if (item.id == pendingId) item.copy(failed = true) else item
                        }.toPersistentList()
                        val thread = s.thread
                        s.copy(
                            pending = updatedPending,
                            replyEntries = if (thread != null) buildReplyEntries(thread, updatedPending) else s.replyEntries,
                        )
                    }
                }
            }
        } finally {
            if (clearSendingFlag) {
                _state.update { it.copy(isSending = false) }
            }
        }
    }

    private fun applyUpdatedPost(updated: Post) {
        interactions.seed(listOf(updated), currentSession)
        _state.update { s ->
            val thread = s.thread ?: return@update s
            val nextThread = thread.copy(
                root = if (thread.root.id == updated.id) updated else thread.root,
                replies = thread.replies.map { if (it.id == updated.id) updated else it }.toPersistentList(),
            ).overlay(interactions.posts.value)
            s.copy(
                thread = nextThread,
                replyEntries = buildReplyEntries(nextThread, s.pending),
            )
        }
    }
}

private fun PostThread.overlay(cache: Map<String, Post>): PostThread = copy(
    root = cache[root.id] ?: root,
    replies = replies.map { cache[it.id] ?: it }.toPersistentList(),
    previous = previous.map { cache[it.id] ?: it }.toPersistentList(),
)

private fun PostThread.insertConfirmedReply(
    reply: Post,
    canonicalPostId: String,
): PostThread {
    val threadKey = root.threadId ?: canonicalPostId
    if (reply.threadId != null && reply.threadId != threadKey) return this
    if (reply.id == root.id || reply.id == root.question?.id) return this
    if (replies.any { it.id == reply.id }) return this

    val updatedRoot = if (reply.replyToId == null || reply.replyToId == root.id) {
        root.copy(engagement = root.engagement.copy(replyCount = root.engagement.replyCount + 1))
    } else {
        root
    }
    val updatedReplies = replies.map { existing ->
        if (existing.id == reply.replyToId) {
            existing.copy(engagement = existing.engagement.copy(replyCount = existing.engagement.replyCount + 1))
        } else {
            existing
        }
    } + reply
    return copy(root = updatedRoot, replies = updatedReplies.toPersistentList())
}

private fun PostThread.appendConfirmedReplyWithoutCounting(
    reply: Post,
    canonicalPostId: String,
): PostThread {
    val threadKey = root.threadId ?: canonicalPostId
    if (reply.threadId != null && reply.threadId != threadKey) return this
    if (reply.id == root.id || reply.id == root.question?.id) return this
    if (replies.any { it.id == reply.id }) return this
    return copy(replies = (replies + reply).toPersistentList())
}

private fun AppError.toThreadErrorUiText(): UiText = when (this) {
    is AppError.Network.ClientError -> body?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { UiText.DynamicString(it) }
        ?: UiText.Resource("toast.networkError")
    is AppError.Network.Conflict -> message?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { UiText.DynamicString(it) }
        ?: UiText.Resource("toast.networkError")
    else -> UiText.Resource("toast.networkError")
}
