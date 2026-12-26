package me.onvo.testkit.fakes

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.media.Upload
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository

/** Takes every picture and numbers the files, or fails with [failure]. */
class FakeUploads : UploadsRepository {
    var failure: AppError? = null
    val kinds = mutableListOf<UploadKind>()

    override suspend fun upload(
        picture: ByteArray,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        kinds += kind
        onProgress(0.5f)
        failure?.let { return AppResult.failure(it) }
        onProgress(1f)
        val number = kinds.size
        return AppResult.success(UploadedFile("file-$number", "https://cdn.example/$number.webp", "image/webp"))
    }

    override fun start(
        picture: ByteArray,
        kind: UploadKind,
    ): Upload = error("Not used here")
}
