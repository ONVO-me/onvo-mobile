package me.onvo.presentation.feature.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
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
import me.onvo.core.result.AppResult
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostMedia
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.MessagingRepository

interface AnswerComposerContract {
    data class State(
        val answer: String = "",
        val imageBytes: ByteArray? = null,
        val catalog: CatalogItem? = null,
        val isPosting: Boolean = false,
        val charLimit: Int = ComposerLimits.ANSWER_MAX,
    ) {
        val isOverLimit: Boolean
            get() = ComposerLimits.isOverLimit(answer, charLimit)

        val showCharCounter: Boolean
            get() = ComposerLimits.shouldShowCounter(answer.length, charLimit)

        val remainingChars: Int
            get() = ComposerLimits.remaining(answer, charLimit)

        /** Matches iOS AnswerComposer: requires non-blank answer text even if media/catalog is attached. */
        val canPublish: Boolean
            get() = !isPosting && !isOverLimit && answer.isNotBlank()

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is State) return false
            return answer == other.answer &&
                imageBytes.contentEquals(other.imageBytes) &&
                catalog == other.catalog &&
                isPosting == other.isPosting &&
                charLimit == other.charLimit
        }

        override fun hashCode(): Int {
            var result = answer.hashCode()
            result = 31 * result + (imageBytes?.contentHashCode() ?: 0)
            result = 31 * result + (catalog?.hashCode() ?: 0)
            result = 31 * result + isPosting.hashCode()
            result = 31 * result + charLimit
            return result
        }
    }

    sealed interface Intent {
        data class AnswerChanged(val value: String) : Intent
        data class ImageSelected(val bytes: ByteArray) : Intent {
            override fun equals(other: Any?): Boolean = this === other || (other is ImageSelected && bytes.contentEquals(other.bytes))
            override fun hashCode(): Int = bytes.contentHashCode()
        }
        data object ImageCleared : Intent
        data class CatalogSelected(val item: CatalogItem) : Intent
        data object CatalogCleared : Intent
        data class Publish(val questionId: String) : Intent
        data object Reset : Intent
    }

    sealed interface Effect {
        data class Published(val post: Post, val answerText: String) : Effect
        data class Error(val message: UiText) : Effect
    }
}

class AnswerComposerViewModel(
    private val messagingRepository: MessagingRepository,
    private val mediaRepository: MediaRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(AnswerComposerContract.State())
    val state: StateFlow<AnswerComposerContract.State> = _state.asStateFlow()

    private val _effect = Channel<AnswerComposerContract.Effect>(Channel.BUFFERED)
    val effect: Flow<AnswerComposerContract.Effect> = _effect.receiveAsFlow()

    private var cachedUpload: UploadedMedia? = null

    fun onIntent(intent: AnswerComposerContract.Intent) {
        if (intent is AnswerComposerContract.Intent.Reset) {
            cachedUpload = null
            _state.value = AnswerComposerContract.State()
            return
        }
        if (_state.value.isPosting) return
        when (intent) {
            AnswerComposerContract.Intent.Reset -> Unit
            is AnswerComposerContract.Intent.AnswerChanged -> _state.update { it.copy(answer = intent.value) }
            is AnswerComposerContract.Intent.ImageSelected -> {
                if (intent.bytes.isEmpty() || intent.bytes.size > ComposerLimits.MAX_IMAGE_BYTES) return
                cachedUpload = null
                _state.update { it.copy(imageBytes = intent.bytes, catalog = null) }
            }
            AnswerComposerContract.Intent.ImageCleared -> {
                cachedUpload = null
                _state.update { it.copy(imageBytes = null) }
            }
            is AnswerComposerContract.Intent.CatalogSelected -> {
                cachedUpload = null
                _state.update { it.copy(catalog = intent.item, imageBytes = null) }
            }
            AnswerComposerContract.Intent.CatalogCleared -> _state.update { it.copy(catalog = null) }
            is AnswerComposerContract.Intent.Publish -> publish(intent.questionId)
        }
    }

    private fun publish(questionId: String) {
        val draft = _state.value
        if (!draft.canPublish || questionId.isBlank()) return
        val session = interactions.sessionVersion
        _state.update { it.copy(isPosting = true) }
        viewModelScope.launch {
            try {
                if (cachedUpload == null && draft.imageBytes != null && draft.catalog == null) {
                    val uploadResult = withContext(dispatchers.io) {
                        mediaRepository.uploadImage(draft.imageBytes, UploadPurpose.Message, forReply = true)
                    }
                    if (session != interactions.sessionVersion) return@launch
                    when (uploadResult) {
                        is AppResult.Success -> cachedUpload = uploadResult.value
                        is AppResult.Failure -> {
                            _effect.send(AnswerComposerContract.Effect.Error(uploadResult.error.toComposerUiText()))
                            return@launch
                        }
                    }
                }
                val attachment = cachedUpload
                val content: PostContent = if (attachment != null) {
                    PostContent.Media(
                        text = draft.answer,
                        media = persistentListOf(PostMedia(attachment.mediaUrl, MediaKind.Image, null, null)),
                    )
                } else {
                    PostContent.Text(draft.answer)
                }
                val result = withContext(dispatchers.io) {
                    messagingRepository.answerQuestion(
                        messageId = questionId,
                        content = content,
                        attachment = attachment,
                        catalog = draft.catalog,
                    )
                }
                if (session != interactions.sessionVersion) return@launch
                when (result) {
                    is AppResult.Success -> {
                        interactions.publish(result.value, session)
                        cachedUpload = null
                        _state.value = AnswerComposerContract.State()
                        _effect.send(AnswerComposerContract.Effect.Published(result.value, draft.answer))
                    }
                    is AppResult.Failure -> {
                        _effect.send(AnswerComposerContract.Effect.Error(result.error.toComposerUiText()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (session == interactions.sessionVersion) {
                    _state.update { it.copy(isPosting = false) }
                }
            }
        }
    }
}
