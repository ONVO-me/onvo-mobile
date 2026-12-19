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
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostMedia
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.MediaRepository

interface ComposeContract {
    data class State(
        val body: String = "",
        val category: PostCategory? = null,
        val visibility: PostVisibility = PostVisibility.Public,
        val imageBytes: ByteArray? = null,
        val catalog: CatalogItem? = null,
        val isPosting: Boolean = false,
        val charLimit: Int = ComposerLimits.POST_MAX,
    ) {
        val isOverLimit: Boolean
            get() = ComposerLimits.isOverLimit(body, charLimit)

        val showCharCounter: Boolean
            get() = ComposerLimits.shouldShowCounter(body.length, charLimit)

        val remainingChars: Int
            get() = ComposerLimits.remaining(body, charLimit)

        val canPost: Boolean
            get() = !isPosting && !isOverLimit && (body.isNotBlank() || imageBytes != null || catalog != null)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is State) return false
            return body == other.body &&
                category == other.category &&
                visibility == other.visibility &&
                imageBytes.contentEquals(other.imageBytes) &&
                catalog == other.catalog &&
                isPosting == other.isPosting &&
                charLimit == other.charLimit
        }

        override fun hashCode(): Int {
            var result = body.hashCode()
            result = 31 * result + (category?.hashCode() ?: 0)
            result = 31 * result + visibility.hashCode()
            result = 31 * result + (imageBytes?.contentHashCode() ?: 0)
            result = 31 * result + (catalog?.hashCode() ?: 0)
            result = 31 * result + isPosting.hashCode()
            result = 31 * result + charLimit
            return result
        }
    }

    sealed interface Intent {
        data class BodyChanged(val value: String) : Intent
        data class CategoryChanged(val category: PostCategory?) : Intent
        data class VisibilityChanged(val visibility: PostVisibility) : Intent
        data class ImageSelected(val bytes: ByteArray) : Intent {
            override fun equals(other: Any?): Boolean = this === other || (other is ImageSelected && bytes.contentEquals(other.bytes))
            override fun hashCode(): Int = bytes.contentHashCode()
        }
        data object ImageCleared : Intent
        data class CatalogSelected(val item: CatalogItem) : Intent
        data object CatalogCleared : Intent
        data object Submit : Intent
        data object Reset : Intent
    }

    sealed interface Effect {
        data class Posted(val post: Post) : Effect
        data class Error(val message: UiText) : Effect
    }
}

class ComposeViewModel(
    private val feedRepository: FeedRepository,
    private val mediaRepository: MediaRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(ComposeContract.State())
    val state: StateFlow<ComposeContract.State> = _state.asStateFlow()

    private val _effect = Channel<ComposeContract.Effect>(Channel.BUFFERED)
    val effect: Flow<ComposeContract.Effect> = _effect.receiveAsFlow()

    private var cachedUpload: UploadedMedia? = null

    fun onIntent(intent: ComposeContract.Intent) {
        if (intent is ComposeContract.Intent.Reset) {
            cachedUpload = null
            _state.value = ComposeContract.State()
            return
        }
        if (_state.value.isPosting) return
        when (intent) {
            ComposeContract.Intent.Reset -> Unit
            is ComposeContract.Intent.BodyChanged -> _state.update { it.copy(body = intent.value) }
            is ComposeContract.Intent.CategoryChanged -> _state.update { it.copy(category = intent.category) }
            is ComposeContract.Intent.VisibilityChanged -> _state.update { it.copy(visibility = intent.visibility) }
            is ComposeContract.Intent.ImageSelected -> {
                if (intent.bytes.isEmpty() || intent.bytes.size > ComposerLimits.MAX_IMAGE_BYTES) return
                cachedUpload = null
                // 4:5 image XOR catalog: selecting an image clears any catalog item.
                _state.update { it.copy(imageBytes = intent.bytes, catalog = null) }
            }
            ComposeContract.Intent.ImageCleared -> {
                cachedUpload = null
                _state.update { it.copy(imageBytes = null) }
            }
            is ComposeContract.Intent.CatalogSelected -> {
                cachedUpload = null
                // 4:5 image XOR catalog: selecting a catalog item clears any attached image.
                _state.update { it.copy(catalog = intent.item, imageBytes = null) }
            }
            ComposeContract.Intent.CatalogCleared -> _state.update { it.copy(catalog = null) }
            ComposeContract.Intent.Submit -> submit()
        }
    }

    private fun submit() {
        val draft = _state.value
        if (!draft.canPost) return
        val session = interactions.sessionVersion
        _state.update { it.copy(isPosting = true) }
        viewModelScope.launch {
            try {
                if (cachedUpload == null && draft.imageBytes != null && draft.catalog == null) {
                    val uploadResult = withContext(dispatchers.io) {
                        mediaRepository.uploadImage(draft.imageBytes, UploadPurpose.Message, forReply = false)
                    }
                    if (session != interactions.sessionVersion) return@launch
                    when (uploadResult) {
                        is AppResult.Success -> cachedUpload = uploadResult.value
                        is AppResult.Failure -> {
                            _effect.send(ComposeContract.Effect.Error(uploadResult.error.toComposerUiText()))
                            return@launch
                        }
                    }
                }
                val attachment = cachedUpload
                val content: PostContent = if (attachment != null) {
                    PostContent.Media(
                        text = draft.body.ifBlank { null },
                        media = persistentListOf(PostMedia(attachment.mediaUrl, MediaKind.Image, null, null)),
                    )
                } else {
                    PostContent.Text(draft.body)
                }
                val result = withContext(dispatchers.io) {
                    feedRepository.createPost(
                        content = content,
                        visibility = draft.visibility,
                        attachment = attachment,
                        category = draft.category,
                        catalog = draft.catalog,
                    )
                }
                if (session != interactions.sessionVersion) return@launch
                when (result) {
                    is AppResult.Success -> {
                        interactions.publish(result.value, session)
                        cachedUpload = null
                        _state.value = ComposeContract.State()
                        _effect.send(ComposeContract.Effect.Posted(result.value))
                    }
                    is AppResult.Failure -> {
                        _effect.send(ComposeContract.Effect.Error(result.error.toComposerUiText()))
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
