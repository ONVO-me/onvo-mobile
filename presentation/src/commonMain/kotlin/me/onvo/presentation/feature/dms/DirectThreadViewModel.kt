package me.onvo.presentation.feature.dms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.repository.DirectMessagesRepository

/**
 * 1:1 DM thread ViewModel mirroring iOS `DMThreadView.swift` plus fixes:
 * - Chronological ascending order (oldest at index 0, newest at tail) with manual earlier paging.
 * - 5,000 UTF-16 character cap validated on send (matching iOS `utf16.count <= 5000`).
 * - Marks conversation read on initial/reset load and refreshes [DirectMessagesUnreadStore]
 *   via `GET dms/unread/count` rather than inbox status counts.
 * - Preserves full [PostContent] on incoming messages so media DMs render cleanly.
 */
class DirectThreadViewModel(
    private val repository: DirectMessagesRepository,
    private val unreadStore: DirectMessagesUnreadStore,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    data class State(
        val peerUserId: String = "",
        val peerUsername: String = "",
        val messages: ImmutableList<Message> = persistentListOf(),
        val isLoading: Boolean = false,
        val isLoadingEarlier: Boolean = false,
        val hasMore: Boolean = true,
        val loaded: Boolean = false,
        val failed: Boolean = false,
        val draft: String = "",
        val sending: Boolean = false,
        val sentSequence: Int = 0,
    ) {
        val canSend: Boolean
            get() = draft.trim().isNotEmpty() && loaded && !isLoading && !sending
    }

    sealed interface Effect {
        data class ShowError(val message: UiText) : Effect
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    private var nextCursor: PageCursor? = null
    private var loadJob: Job? = null
    private var generation: Int = 0
    private val locallySent = mutableListOf<Message>()

    fun open(
        userId: String,
        username: String? = null,
    ) {
        val normalizedUsername = username?.trim().orEmpty()
        if (_state.value.peerUserId != userId) {
            loadJob?.cancel()
            generation++
            nextCursor = null
            locallySent.clear()
            _state.value = State(
                peerUserId = userId,
                peerUsername = normalizedUsername,
            )
            load(reset = true)
        } else {
            if (normalizedUsername.isNotEmpty() && _state.value.peerUsername.isEmpty()) {
                _state.update { it.copy(peerUsername = normalizedUsername) }
            }
            if (!_state.value.loaded && !_state.value.isLoading) {
                load(reset = true)
            }
        }
    }

    fun refresh() = load(reset = true)

    fun loadEarlier() = load(reset = false)

    fun retry() = load(reset = !_state.value.loaded)

    fun editDraft(text: String) {
        if (_state.value.sending) return
        _state.update { it.copy(draft = text) }
    }

    fun send() {
        val current = _state.value
        val peerId = current.peerUserId
        val body = current.draft.trim()
        if (peerId.isBlank() || body.isEmpty() || current.sending || !current.loaded || current.isLoading) return
        if (body.length > MAX_DM_CHARACTERS) {
            _effect.trySend(Effect.ShowError(UiText.Resource("dm.long")))
            return
        }
        _state.update { it.copy(sending = true) }
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) { repository.sendPrivateMessage(peerId, body) }
                if (_state.value.peerUserId != peerId) return@launch
                when (result) {
                    is AppResult.Success -> {
                        val messageId = result.value
                        val created = Message(
                            id = messageId,
                            conversationId = peerId,
                            senderId = "",
                            senderUsername = "",
                            createdAt = clock.now(),
                            content = PostContent.Text(body),
                            isAnonymous = false,
                            isFromMe = true,
                            replyToMessageId = null,
                        )
                        if (locallySent.none { it.id == messageId }) {
                            locallySent.add(created)
                        }
                        _state.update { state ->
                            val appended = if (state.messages.any { it.id == messageId }) {
                                state.messages
                            } else {
                                (state.messages + created).toPersistentList()
                            }
                            state.copy(
                                messages = appended,
                                draft = "",
                                sending = false,
                                sentSequence = state.sentSequence + 1,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update { it.copy(sending = false) }
                        _effect.trySend(Effect.ShowError(result.error.toUiMessage()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (_state.value.peerUserId == peerId) {
                    _state.update { it.copy(sending = false) }
                    _effect.trySend(Effect.ShowError(UiText.Resource("toast.networkError")))
                }
            }
        }
    }

    private fun load(reset: Boolean) {
        val current = _state.value
        val peerId = current.peerUserId
        if (peerId.isBlank()) return
        if (reset) {
            if (current.isLoading) return
            loadJob?.cancel()
        } else {
            if (!current.hasMore || current.isLoading || current.isLoadingEarlier) return
        }
        val requestCursor = if (reset) PageCursor.FirstPage else (nextCursor ?: return)
        val token = ++generation
        _state.update { state ->
            state.copy(
                isLoading = reset,
                isLoadingEarlier = !reset,
                failed = false,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) { repository.fetchConversation(peerId, requestCursor) }
                if (token != generation || _state.value.peerUserId != peerId) return@launch
                when (result) {
                    is AppResult.Success -> {
                        val page = result.value
                        val resolvedNext = page.nextCursor?.takeIf { page.hasMore && it != requestCursor }
                        nextCursor = resolvedNext
                        _state.update { state ->
                            val existingIds = if (reset) mutableSetOf() else state.messages.mapTo(mutableSetOf()) { it.id }
                            // API returns newest-first; reverse into chronological ascending order matching iOS.
                            val older = page.items.asReversed().filter { existingIds.add(it.id) }
                            val merged = if (reset) {
                                // Preserve locally sent messages that the server page may not include yet.
                                val missingSent = locallySent.filter { existingIds.add(it.id) }
                                older + missingSent
                            } else {
                                older + state.messages
                            }
                            state.copy(
                                messages = merged.toPersistentList(),
                                isLoading = false,
                                isLoadingEarlier = false,
                                hasMore = resolvedNext != null,
                                loaded = true,
                                failed = false,
                            )
                        }
                        if (reset) {
                            launch {
                                runCatching { withContext(dispatchers.io) { repository.readConversation(peerId) } }
                                unreadStore.refresh()
                            }
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update { state ->
                            state.copy(
                                isLoading = false,
                                isLoadingEarlier = false,
                                failed = true,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token != generation || _state.value.peerUserId != peerId) return@launch
                _state.update { state ->
                    state.copy(
                        isLoading = false,
                        isLoadingEarlier = false,
                        failed = true,
                    )
                }
            }
        }
    }

    private fun AppError.toUiMessage(): UiText = when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        else -> UiText.Resource("toast.networkError")
    }

    companion object {
        const val MAX_DM_CHARACTERS: Int = 5000
    }
}
