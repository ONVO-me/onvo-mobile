package me.onvo.presentation.feature.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.QuestionActions
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.dms.DirectMessagesUnreadStore

/**
 * Anonymous Q&A Inbox ViewModel mirroring iOS `InboxView.swift`, with fixes:
 * - 3 independent tabs (`Inbox`, `Archive`, `Sent`) + single-question `focusMessageId` mode.
 * - `markSeen` batches up to 5 AND flushes remaining 1..4 IDs on dispose / stop / tab switch /
 *   clear (fixes iOS bug #10 where <5 viewed questions were never marked seen).
 * - Only confirmed `POST messages/seen` responses mark rows seen in memory.
 * - DM unread count is observed from [DirectMessagesUnreadStore] (`GET dms/unread/count`),
 *   completely decoupled from answering inbox questions.
 * - Transparently serves offline-cached pages from `core-data`'s `ResponseCache` on network errors
 *   while preserving existing rows on page-2 failure.
 */
class InboxViewModel(
    private val messagingRepository: MessagingRepository,
    private val questionActions: QuestionActions,
    private val blockingRepository: BlockingRepository,
    private val statusRepository: StatusRepository,
    private val dmUnreadStore: DirectMessagesUnreadStore,
    private val dispatchers: DispatcherProvider,
    private val seenFlushScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.io),
) : ViewModel() {
    data class SharePostPayload(
        val postId: String,
        val answer: String,
        val question: String?,
    )

    data class State(
        val focusMessageId: String? = null,
        val activeTab: InboxTab = InboxTab.Inbox,
        val items: ImmutableList<Conversation> = persistentListOf(),
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = true,
        val loadedOnce: Boolean = false,
        val failedMessage: UiText? = null,
        val sentItems: ImmutableList<Conversation> = persistentListOf(),
        val sentLoading: Boolean = false,
        val sentRefreshing: Boolean = false,
        val sentLoadingMore: Boolean = false,
        val sentHasMore: Boolean = true,
        val sentLoadedOnce: Boolean = false,
        val sentFailedMessage: UiText? = null,
        val revealedFlagged: Set<String> = emptySet(),
        val muteOverride: Map<String, Boolean> = emptyMap(),
        val plusActive: Boolean = false,
        val currentUsername: String = "",
        val currentDisplayName: String = "",
        val currentAvatarUrl: String? = null,
        val currentIsVerified: Boolean = false,
        val guestAvatarUrl: String? = null,
        val pendingInboxCount: Int = 0,
        val archivedCount: Int = 0,
        val sentCount: Int = 0,
        val dmUnreadCount: Int = 0,
    ) {
        val isArchivedMode: Boolean
            get() = if (focusMessageId == null) {
                activeTab == InboxTab.Archive
            } else {
                items.firstOrNull()?.isArchived == true
            }

        val showCenteredLoading: Boolean
            get() = when (activeTab) {
                InboxTab.Sent -> sentItems.isEmpty() && sentLoading
                InboxTab.Inbox, InboxTab.Archive -> items.isEmpty() && isLoading
            }
    }

    sealed interface Effect {
        data class ShowError(val message: UiText) : Effect
        data class ShowSuccess(val message: UiText) : Effect
        data class StageSharePost(val payload: SharePostPayload) : Effect
        data object PlusActivated : Effect
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    private var receivedCursor: PageCursor? = null
    private var sentCursor: PageCursor? = null
    private var receivedJob: Job? = null
    private var sentJob: Job? = null
    private var pageRequest = 0
    private var sentRequest = 0
    private var initialized = false
    private var previousPlusActive: Boolean? = null

    private val pendingSeen = linkedSetOf<String>()
    private val inFlightSeen = mutableSetOf<String>()
    private val flushedSeen = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            statusRepository.status.collect { status ->
                val active = status?.user?.plusActive == true
                val justActivated = previousPlusActive == false && active
                previousPlusActive = active
                _state.update { current ->
                    current.copy(
                        plusActive = active,
                        currentUsername = status?.user?.username.orEmpty(),
                        currentDisplayName = status?.user?.displayName
                            ?.takeIf { it.isNotBlank() }
                            ?: status?.user?.username.orEmpty(),
                        currentAvatarUrl = status?.user?.avatarUrl,
                        currentIsVerified = status?.user?.isVerified == true,
                        guestAvatarUrl = status?.guestAvatarUrl,
                        pendingInboxCount = status?.counts?.pendingInbox ?: status?.counts?.unreadMessages ?: 0,
                        archivedCount = status?.counts?.archived ?: 0,
                        sentCount = status?.counts?.sent ?: 0,
                    )
                }
                if (justActivated && initialized) {
                    _effect.trySend(Effect.PlusActivated)
                    reload()
                }
            }
        }
        viewModelScope.launch {
            dmUnreadStore.unreadCount.collect { count ->
                _state.update { it.copy(dmUnreadCount = count) }
            }
        }
    }

    fun open(focusMessageId: String? = null) {
        if (initialized && _state.value.focusMessageId == focusMessageId) return
        initialized = true
        _state.update { it.copy(focusMessageId = focusMessageId) }
        loadReceived(reset = true, refreshing = false)
        if (focusMessageId == null) {
            viewModelScope.launch { dmUnreadStore.refresh() }
        }
    }

    fun selectTab(tab: InboxTab) {
        if (_state.value.focusMessageId != null || _state.value.activeTab == tab) return
        flushPendingSeen()
        _state.update { it.copy(activeTab = tab) }
        when (tab) {
            InboxTab.Sent -> {
                if (!_state.value.sentLoadedOnce) {
                    loadSent(reset = true, refreshing = false)
                }
            }
            InboxTab.Inbox, InboxTab.Archive -> {
                // Inbox and Archive share `items`; clear so rows from the previous tab do not linger.
                receivedCursor = null
                _state.update {
                    it.copy(
                        items = persistentListOf(),
                        loadedOnce = false,
                        hasMore = true,
                        failedMessage = null,
                    )
                }
                loadReceived(reset = true, refreshing = false)
            }
        }
    }

    fun reload() {
        flushPendingSeen()
        if (_state.value.focusMessageId == null) {
            viewModelScope.launch { dmUnreadStore.refresh() }
        }
        when (_state.value.activeTab) {
            InboxTab.Sent -> loadSent(reset = true, refreshing = _state.value.sentItems.isNotEmpty())
            InboxTab.Inbox, InboxTab.Archive ->
                loadReceived(reset = true, refreshing = _state.value.items.isNotEmpty())
        }
    }

    fun loadMoreReceived() {
        val current = _state.value
        if (current.focusMessageId != null) return
        if (!current.hasMore || current.isLoading || current.isRefreshing || current.isLoadingMore) return
        if (receivedCursor == null) return
        loadReceived(reset = false, refreshing = false)
    }

    fun loadMoreSent() {
        val current = _state.value
        if (!current.sentHasMore || current.sentLoading || current.sentRefreshing || current.sentLoadingMore) return
        if (sentCursor == null) return
        loadSent(reset = false, refreshing = false)
    }

    fun revealFlagged(messageId: String) {
        _state.update { it.copy(revealedFlagged = it.revealedFlagged + messageId) }
    }

    fun isBlocked(conv: Conversation): Boolean {
        val target = blockTarget(conv)
        if (target != null) {
            _state.value.muteOverride[target.key]?.let { return it }
        }
        return conv.isMuted
    }

    fun canBlock(conv: Conversation): Boolean = blockTarget(conv) != null

    fun toggleBlock(conv: Conversation) {
        val target = blockTarget(conv) ?: return
        val nowBlocked = !isBlocked(conv)
        _state.update { it.copy(muteOverride = it.muteOverride + (target.key to nowBlocked)) }
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) {
                    if (target.userId != null) {
                        if (nowBlocked) blockingRepository.block(target.userId)
                        else blockingRepository.unblock(target.userId)
                    } else {
                        questionActions.muteGuest(requireNotNull(target.vuse), nowBlocked)
                    }
                }
                if (result is AppResult.Failure) {
                    _state.update { it.copy(muteOverride = it.muteOverride + (target.key to !nowBlocked)) }
                    _effect.trySend(Effect.ShowError(result.error.toUiText()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(muteOverride = it.muteOverride + (target.key to !nowBlocked)) }
                _effect.trySend(Effect.ShowError(UiText.Resource("toast.networkError")))
            }
        }
    }

    fun archive(conv: Conversation) = mutateReceived(conv) { messagingRepository.archive(conv.id) }

    fun unarchive(conv: Conversation) = mutateReceived(conv) { messagingRepository.unarchive(conv.id) }

    fun delete(conv: Conversation) = mutateReceived(conv) { messagingRepository.deleteConversation(conv.id) }

    fun unsend(conv: Conversation) {
        val list = _state.value.sentItems
        val idx = list.indexOfFirst { it.id == conv.id }
        if (idx < 0) return
        _state.update { s -> s.copy(sentItems = s.sentItems.filterNot { it.id == conv.id }.toPersistentList()) }
        viewModelScope.launch {
            try {
                when (val result = withContext(dispatchers.io) { questionActions.unsend(conv.id) }) {
                    is AppResult.Success -> _effect.trySend(Effect.ShowSuccess(UiText.Resource("sent.unsent")))
                    is AppResult.Failure -> {
                        restoreSentItem(conv, idx)
                        _effect.trySend(Effect.ShowError(result.error.toUiText()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                restoreSentItem(conv, idx)
                _effect.trySend(Effect.ShowError(UiText.Resource("toast.networkError")))
            }
        }
    }

    fun onQuestionAnswered(
        question: Conversation,
        postId: String,
        answer: String,
    ) {
        _state.update { s -> s.copy(items = s.items.filterNot { it.id == question.id }.toPersistentList()) }
        statusRepository.markInboxAnswered()
        _effect.trySend(
            Effect.StageSharePost(
                SharePostPayload(
                    postId = postId,
                    answer = answer,
                    question = question.lastMessage?.text,
                ),
            ),
        )
    }

    /**
     * Queues an inbound unread question for `POST messages/seen`.
     * Flushes immediately once [SEEN_BATCH_SIZE] (5) items accumulate; any remainder (<5)
     * is flushed via [flushPendingSeen] on tab switch, stop, dispose, or ViewModel clear.
     */
    fun markSeen(question: Conversation) {
        if (_state.value.isArchivedMode) return
        if (question.unreadCount <= 0) return
        val id = question.id
        if (id in flushedSeen || id in inFlightSeen || id in pendingSeen) return
        pendingSeen.add(id)
        if (pendingSeen.size >= SEEN_BATCH_SIZE) {
            flushPendingSeen()
        }
    }

    /**
     * Flushes any queued seen IDs (including 1–4 items) on an independent scope so the POST
     * completes even when the screen is being disposed or navigated away from.
     */
    fun flushPendingSeen() {
        if (pendingSeen.isEmpty()) return
        val batch = pendingSeen.toList()
        pendingSeen.clear()
        inFlightSeen.addAll(batch)
        seenFlushScope.launch {
            try {
                val result = messagingRepository.markSeen(batch)
                inFlightSeen.removeAll(batch.toSet())
                when (result) {
                    is AppResult.Success -> {
                        flushedSeen.addAll(batch)
                        val batchSet = batch.toSet()
                        _state.update { s ->
                            s.copy(
                                items = s.items.map { item ->
                                    if (item.id in batchSet) item.copy(unreadCount = 0) else item
                                }.toPersistentList(),
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        // Return unacknowledged IDs so they can retry on the next flush.
                        batch.filterNotTo(pendingSeen) { it in flushedSeen }
                    }
                }
            } catch (cancelled: CancellationException) {
                inFlightSeen.removeAll(batch.toSet())
                batch.filterNotTo(pendingSeen) { it in flushedSeen }
                throw cancelled
            } catch (_: Exception) {
                inFlightSeen.removeAll(batch.toSet())
                batch.filterNotTo(pendingSeen) { it in flushedSeen }
            }
        }
    }

    override fun onCleared() {
        flushPendingSeen()
        super.onCleared()
    }

    private fun loadReceived(
        reset: Boolean,
        refreshing: Boolean,
    ) {
        val current = _state.value
        val focusId = current.focusMessageId
        val tab = if (current.activeTab == InboxTab.Archive) InboxTab.Archive else InboxTab.Inbox
        val requestCursor = if (reset) PageCursor.FirstPage else (receivedCursor ?: return)
        if (reset) {
            receivedJob?.cancel()
            receivedCursor = null
        }
        val token = ++pageRequest
        _state.update { s ->
            s.copy(
                isLoading = reset && !refreshing && s.items.isEmpty(),
                isRefreshing = reset && refreshing,
                isLoadingMore = !reset,
                failedMessage = if (reset) null else s.failedMessage,
            )
        }
        receivedJob = viewModelScope.launch {
            try {
                if (focusId != null) {
                    when (val result = withContext(dispatchers.io) { messagingRepository.fetchInboxMessage(focusId) }) {
                        is AppResult.Success -> {
                            if (token != pageRequest) return@launch
                            val list = listOfNotNull(result.value).toPersistentList()
                            _state.update { s ->
                                s.copy(
                                    items = list,
                                    isLoading = false,
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                    hasMore = false,
                                    loadedOnce = true,
                                    failedMessage = null,
                                )
                            }
                        }
                        is AppResult.Failure -> {
                            if (token != pageRequest) return@launch
                            _state.update { s ->
                                s.copy(
                                    isLoading = false,
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                    hasMore = false,
                                    loadedOnce = true,
                                    failedMessage = if (s.items.isEmpty()) result.error.toUiText() else null,
                                )
                            }
                        }
                    }
                    return@launch
                }

                when (val result = withContext(dispatchers.io) { messagingRepository.fetchInbox(tab, requestCursor) }) {
                    is AppResult.Success -> {
                        if (token != pageRequest) return@launch
                        val bucket = result.value
                        val next = bucket.nextCursor?.takeIf { bucket.hasMore && it != requestCursor }
                        receivedCursor = next
                        _state.update { s ->
                            val incoming = bucket.conversations.map { item ->
                                if (item.id in flushedSeen) item.copy(unreadCount = 0) else item
                            }
                            val merged = if (reset) incoming else (s.items + incoming)
                            s.copy(
                                items = merged.distinctBy { it.id }.toPersistentList(),
                                isLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                hasMore = next != null,
                                loadedOnce = true,
                                failedMessage = null,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        if (token != pageRequest) return@launch
                        _state.update { s ->
                            s.copy(
                                isLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                loadedOnce = true,
                                // Preserve existing rows on page-2 failure; only blank-error when empty.
                                failedMessage = if (s.items.isEmpty()) result.error.toUiText() else null,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token != pageRequest) return@launch
                _state.update { s ->
                    s.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        loadedOnce = true,
                        failedMessage = if (s.items.isEmpty()) UiText.Resource("toast.networkError") else null,
                    )
                }
            }
        }
    }

    private fun loadSent(
        reset: Boolean,
        refreshing: Boolean,
    ) {
        val requestCursor = if (reset) PageCursor.FirstPage else (sentCursor ?: return)
        if (reset) {
            sentJob?.cancel()
            sentCursor = null
        }
        val token = ++sentRequest
        _state.update { s ->
            s.copy(
                sentLoading = reset && !refreshing && s.sentItems.isEmpty(),
                sentRefreshing = reset && refreshing,
                sentLoadingMore = !reset,
                sentFailedMessage = if (reset) null else s.sentFailedMessage,
            )
        }
        sentJob = viewModelScope.launch {
            try {
                when (val result = withContext(dispatchers.io) {
                    messagingRepository.fetchInbox(InboxTab.Sent, requestCursor)
                }) {
                    is AppResult.Success -> {
                        if (token != sentRequest) return@launch
                        val bucket = result.value
                        val next = bucket.nextCursor?.takeIf { bucket.hasMore && it != requestCursor }
                        sentCursor = next
                        _state.update { s ->
                            val merged = if (reset) bucket.conversations else (s.sentItems + bucket.conversations)
                            s.copy(
                                sentItems = merged.distinctBy { it.id }.toPersistentList(),
                                sentLoading = false,
                                sentRefreshing = false,
                                sentLoadingMore = false,
                                sentHasMore = next != null,
                                sentLoadedOnce = true,
                                sentFailedMessage = null,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        if (token != sentRequest) return@launch
                        _state.update { s ->
                            s.copy(
                                sentLoading = false,
                                sentRefreshing = false,
                                sentLoadingMore = false,
                                sentLoadedOnce = true,
                                sentFailedMessage = if (s.sentItems.isEmpty()) result.error.toUiText() else null,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token != sentRequest) return@launch
                _state.update { s ->
                    s.copy(
                        sentLoading = false,
                        sentRefreshing = false,
                        sentLoadingMore = false,
                        sentLoadedOnce = true,
                        sentFailedMessage = if (s.sentItems.isEmpty()) UiText.Resource("toast.networkError") else null,
                    )
                }
            }
        }
    }

    private fun mutateReceived(
        conv: Conversation,
        action: suspend () -> AppResult<Unit, AppError>,
    ) {
        val list = _state.value.items
        val idx = list.indexOfFirst { it.id == conv.id }
        if (idx < 0) return
        _state.update { s -> s.copy(items = s.items.filterNot { it.id == conv.id }.toPersistentList()) }
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) { action() }
                if (result is AppResult.Failure) {
                    restoreReceivedItem(conv, idx)
                    _effect.trySend(Effect.ShowError(result.error.toUiText()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                restoreReceivedItem(conv, idx)
                _effect.trySend(Effect.ShowError(UiText.Resource("toast.networkError")))
            }
        }
    }

    private fun restoreReceivedItem(
        conv: Conversation,
        index: Int,
    ) {
        _state.update { s ->
            if (s.items.any { it.id == conv.id }) return@update s
            val mutable = s.items.toMutableList()
            mutable.add(index.coerceIn(0, mutable.size), conv)
            s.copy(items = mutable.toPersistentList())
        }
    }

    private fun restoreSentItem(
        conv: Conversation,
        index: Int,
    ) {
        _state.update { s ->
            if (s.sentItems.any { it.id == conv.id }) return@update s
            val mutable = s.sentItems.toMutableList()
            mutable.add(index.coerceIn(0, mutable.size), conv)
            s.copy(sentItems = mutable.toPersistentList())
        }
    }

    private data class BlockTarget(
        val key: String,
        val userId: String?,
        val vuse: String?,
    )

    private fun blockTarget(conv: Conversation): BlockTarget? {
        if (!conv.isAnonymous && conv.otherUserId.isNotBlank() && conv.otherUserId != "guest") {
            return BlockTarget(key = "u:${conv.otherUserId}", userId = conv.otherUserId, vuse = null)
        }
        val alias = conv.moderationTarget?.takeIf { it.isNotBlank() }
        if (alias != null) {
            return BlockTarget(key = "v:$alias", userId = null, vuse = alias)
        }
        return null
    }

    private fun AppError.toUiText(): UiText = when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        else -> UiText.Resource("toast.networkError")
    }

    companion object {
        const val SEEN_BATCH_SIZE: Int = 5
    }
}
