package me.onvo.shared.tools.compose

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameRef
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.posts.PostAttachment

/** The one thing a question or an answer carries besides its text, while it is written. */
@Immutable
sealed interface ComposerAttachment {
    /**
     * A picture that is not uploaded yet. Two pictures are equal only when they are the same one,
     * so that comparing states never reads megabytes.
     */
    class Picture(
        val file: ByteArray,
        val kind: Kind = Kind.Photo,
    ) : ComposerAttachment

    data class Game(
        val ref: GameRef,
    ) : ComposerAttachment

    /** A film, a series or a song. */
    data class Catalog(
        val pick: CatalogPick,
    ) : ComposerAttachment

    enum class Kind { Photo, Drawing, Gif }
}

/**
 * Turns what somebody attached into what a publish request takes. A second attempt uses the
 * finished upload of the first one.
 */
class AttachmentUpload(
    private val uploads: UploadsRepository,
    private val kind: UploadKind,
) {
    private var finished: Pair<ComposerAttachment.Picture, PostAttachment.Photo>? = null

    /** [onProgress] is only called for a picture, from 0 to 1. */
    suspend fun prepare(
        attachment: ComposerAttachment?,
        onProgress: (Float) -> Unit = {},
    ): AppResult<PostAttachment?, AppError> = when (attachment) {
        null -> AppResult.success(null)
        is ComposerAttachment.Game -> AppResult.success(PostAttachment.Game(attachment.ref.share))
        is ComposerAttachment.Catalog -> AppResult.success(PostAttachment.Catalog(attachment.pick.reference))
        is ComposerAttachment.Picture -> upload(attachment, onProgress)
    }

    private suspend fun upload(
        picture: ComposerAttachment.Picture,
        onProgress: (Float) -> Unit,
    ): AppResult<PostAttachment?, AppError> {
        finished?.takeIf { it.first === picture }?.let { return AppResult.success(it.second) }
        onProgress(0f)
        return when (val answer = uploads.upload(picture.file, kind, onProgress)) {
            is AppResult.Failure -> answer
            is AppResult.Success -> {
                val photo = PostAttachment.Photo(answer.value, isDrawing = picture.kind == ComposerAttachment.Kind.Drawing)
                finished = picture to photo
                AppResult.success(photo)
            }
        }
    }

    /** The server lost the file, so the next attempt sends it again. */
    fun forget() {
        finished = null
    }
}
