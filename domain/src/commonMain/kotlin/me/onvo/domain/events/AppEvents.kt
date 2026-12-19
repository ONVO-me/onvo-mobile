package me.onvo.domain.events

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * App-wide domain events replacing iOS `NotificationCenter.default` (`.onvoReplyAdded`)
 * and `AppModel.relationshipRevision`.
 */
sealed interface AppEvent {
    data class ReplyAdded(
        val postId: String,
    ) : AppEvent

    data object RelationshipChanged : AppEvent

    data object SignedOut : AppEvent

    data object BadgesChanged : AppEvent

    data class PostDeleted(
        val postId: String,
    ) : AppEvent

    data class MessageEdited(
        val messageId: String,
    ) : AppEvent

    data object PlusStatusChanged : AppEvent
}

interface AppEvents {
    val events: SharedFlow<AppEvent>

    /** Non-suspending best-effort publish safe for UI callbacks and stores. */
    fun emit(event: AppEvent): Boolean

    /** Suspending publish guaranteeing delivery to active collectors. */
    suspend fun send(event: AppEvent)
}

class DefaultAppEvents(
    extraBufferCapacity: Int = DEFAULT_BUFFER_CAPACITY,
) : AppEvents {
    private val _events =
        MutableSharedFlow<AppEvent>(
            replay = 0,
            extraBufferCapacity = extraBufferCapacity,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    override val events: SharedFlow<AppEvent> = _events.asSharedFlow()

    override fun emit(event: AppEvent): Boolean = _events.tryEmit(event)

    override suspend fun send(event: AppEvent) {
        _events.emit(event)
    }

    companion object {
        const val DEFAULT_BUFFER_CAPACITY: Int = 64
    }
}
