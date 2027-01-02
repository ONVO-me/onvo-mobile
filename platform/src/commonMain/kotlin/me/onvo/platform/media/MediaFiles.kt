package me.onvo.platform.media

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/**
 * Reads what people pick and makes it ready to send. Every call leaves the main thread by itself.
 */
interface MediaFiles {
    /** Size and type of a picked file. Null when it cannot be read or is neither picture nor video. */
    suspend fun describe(uri: String): PickedMedia?

    /** The file as it is, in pieces. The array is used again for the next piece. */
    suspend fun read(
        media: PickedMedia,
        onChunk: suspend (bytes: ByteArray, count: Int) -> Unit,
    ): AppResult<Unit, AppError>

    /**
     * Crops, turns upright, scales down and encodes a picture as JPEG. Nothing of the original file
     * is copied, so the place where it was taken stays private. Reads HEIC, AVIF and WebP as well.
     */
    suspend fun preparePhoto(
        media: PickedMedia,
        spec: PhotoSpec,
        crop: PhotoCrop = PhotoCrop.Whole,
    ): AppResult<PreparedPhoto, AppError>

    /** Keeps bytes that the app made itself, such as a drawing, as a picked picture. */
    suspend fun keep(
        bytes: ByteArray,
        mimeType: String,
    ): PickedMedia?

    /** An empty file for the camera app to write into. */
    fun newCameraFile(): CameraFile?

    /** Copies a picked video URI into an app-owned temp file path for stable playback, trimming and upload. */
    suspend fun copyVideoToTemp(uri: String): String? = null

    /** Deletes a temporary file created by [copyVideoToTemp] or video export. */
    suspend fun deleteFile(path: String) = Unit

    /** Deletes files of earlier picks. Call it at the start of the app. */
    suspend fun clean()
}

/** @property uri the address the camera app gets. It may write there and nowhere else. */
data class CameraFile(
    val uri: String,
)

/** What became of a picture that should go to the gallery. */
enum class SaveResult { Saved, Denied, Failed }

/** Hands files to the gallery and to other apps. */
interface MediaExporter {
    /** Adds a picture or video to the gallery, in the folder of the app. */
    suspend fun saveToGallery(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): SaveResult

    /**
     * Opens the share sheet with a file. The other app can read this one file only.
     *
     * @param text goes along, for apps that take a caption.
     * @return false when no app could be opened.
     */
    suspend fun share(
        bytes: ByteArray,
        name: String,
        mimeType: String,
        text: String? = null,
    ): Boolean

    /** Opens the page of the app in the system settings, for a permission that was refused for good. */
    fun openAppSettings()
}

/** The media bridges of this device. They hold no state of an account. */
object PlatformMedia {
    val files: MediaFiles by lazy { createMediaFiles() }
    val exporter: MediaExporter by lazy { createMediaExporter() }
    val video: VideoTools by lazy { createVideoTools() }
}

internal expect fun createMediaFiles(): MediaFiles

internal expect fun createMediaExporter(): MediaExporter

internal expect fun createVideoTools(): VideoTools

/** A file name without anything that could leave its folder, with the ending that fits its type. */
internal fun safeFileName(
    name: String,
    mimeType: String,
): String {
    val ending =
        when (mimeType) {
            "image/jpeg" -> "jpg"
            "image/svg+xml" -> "svg"
            else -> mimeType.substringAfter('/').filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
        }
    val base =
        name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")
            .trim(' ', '.')
    val stem = if (base.endsWith(".$ending", ignoreCase = true)) base.dropLast(ending.length + 1) else base
    return stem.take(80).ifEmpty { "ONVO" } + "." + ending
}
