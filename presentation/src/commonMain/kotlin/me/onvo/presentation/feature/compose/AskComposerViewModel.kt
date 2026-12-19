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
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostMedia
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.MessagingRepository

interface AskComposerContract {
    data class State(
        val text: String = "",
        val isAnonymous: Boolean = true,
        val imageBytes: ByteArray? = null,
        val isSending: Boolean = false,
        val sent: Boolean = false,
        val charLimit: Int = ComposerLimits.QUESTION_MAX,
    ) {
        val isOverLimit: Boolean
            get() = ComposerLimits.isOverLimit(text, charLimit)

        val showCharCounter: Boolean
            get() = ComposerLimits.shouldShowCounter(text.length, charLimit)

        val remainingChars: Int
            get() = ComposerLimits.remaining(text, charLimit)

        val canSend: Boolean
            get() = !isSending && !sent && !isOverLimit && (text.isNotBlank() || imageBytes != null)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is State) return false
            return text == other.text &&
                isAnonymous == other.isAnonymous &&
                imageBytes.contentEquals(other.imageBytes) &&
                isSending == other.isSending &&
                sent == other.sent &&
                charLimit == other.charLimit
        }

        override fun hashCode(): Int {
            var result = text.hashCode()
            result = 31 * result + isAnonymous.hashCode()
            result = 31 * result + (imageBytes?.contentHashCode() ?: 0)
            result = 31 * result + isSending.hashCode()
            result = 31 * result + sent.hashCode()
            result = 31 * result + charLimit
            return result
        }
    }

    sealed interface Intent {
        data class ConfigureRecipient(val recipientId: String) : Intent
        data class TextChanged(val value: String) : Intent
        data class AnonymousChanged(val isAnonymous: Boolean) : Intent
        data class ImageSelected(val bytes: ByteArray) : Intent {
            override fun equals(other: Any?): Boolean = this === other || (other is ImageSelected && bytes.contentEquals(other.bytes))
            override fun hashCode(): Int = bytes.contentHashCode()
        }
        data object ImageCleared : Intent
        data class Send(val recipientId: String) : Intent
        data object Reset : Intent
    }

    sealed interface Effect {
        data object Sent : Effect
        data class Error(val message: UiText) : Effect
    }
}

class AskComposerViewModel(
    private val messagingRepository: MessagingRepository,
    private val mediaRepository: MediaRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(AskComposerContract.State())
    val state: StateFlow<AskComposerContract.State> = _state.asStateFlow()

    private val _effect = Channel<AskComposerContract.Effect>(Channel.BUFFERED)
    val effect: Flow<AskComposerContract.Effect> = _effect.receiveAsFlow()

    private var cachedUpload: UploadedMedia? = null
    private var activeRecipientId: String? = null

    fun onIntent(intent: AskComposerContract.Intent) {
        if (intent is AskComposerContract.Intent.ConfigureRecipient) {
            if (activeRecipientId != null && activeRecipientId != intent.recipientId) {
                cachedUpload = null
                _state.value = AskComposerContract.State()
            }
            activeRecipientId = intent.recipientId
            return
        }
        if (intent is AskComposerContract.Intent.Reset) {
            cachedUpload = null
            activeRecipientId = null
            _state.value = AskComposerContract.State()
            return
        }
        if (_state.value.isSending) return
        when (intent) {
            is AskComposerContract.Intent.ConfigureRecipient -> Unit
            AskComposerContract.Intent.Reset -> Unit
            is AskComposerContract.Intent.TextChanged -> _state.update { it.copy(text = intent.value) }
            is AskComposerContract.Intent.AnonymousChanged -> _state.update { it.copy(isAnonymous = intent.isAnonymous) }
            is AskComposerContract.Intent.ImageSelected -> {
                if (intent.bytes.isEmpty() || intent.bytes.size > ComposerLimits.MAX_IMAGE_BYTES) return
                cachedUpload = null
                _state.update { it.copy(imageBytes = intent.bytes) }
            }
            AskComposerContract.Intent.ImageCleared -> {
                cachedUpload = null
                _state.update { it.copy(imageBytes = null) }
            }
            is AskComposerContract.Intent.Send -> send(intent.recipientId)
        }
    }

    private fun send(recipientId: String) {
        val draft = _state.value
        if (!draft.canSend || recipientId.isBlank()) return
        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            try {
                if (cachedUpload == null && draft.imageBytes != null) {
                    val uploadResult = withContext(dispatchers.io) {
                        mediaRepository.uploadImage(draft.imageBytes, UploadPurpose.Message, forReply = false)
                    }
                    when (uploadResult) {
                        is AppResult.Success -> cachedUpload = uploadResult.value
                        is AppResult.Failure -> {
                            _effect.send(AskComposerContract.Effect.Error(uploadResult.error.toComposerUiText()))
                            return@launch
                        }
                    }
                }
                val attachment = cachedUpload
                val content: PostContent = if (attachment != null) {
                    PostContent.Media(
                        text = draft.text.ifBlank { null },
                        media = persistentListOf(PostMedia(attachment.mediaUrl, MediaKind.Image, null, null)),
                    )
                } else {
                    PostContent.Text(draft.text)
                }
                val result = withContext(dispatchers.io) {
                    messagingRepository.sendQuestion(
                        recipient = recipientId,
                        content = content,
                        anonymous = draft.isAnonymous,
                        attachment = attachment,
                    )
                }
                when (result) {
                    is AppResult.Success -> {
                        cachedUpload = null
                        _state.update { it.copy(sent = true, isSending = false) }
                        _effect.send(AskComposerContract.Effect.Sent)
                    }
                    is AppResult.Failure -> {
                        _effect.send(AskComposerContract.Effect.Error(result.error.toComposerUiText()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                _state.update { it.copy(isSending = false) }
            }
        }
    }
}
