package me.onvo.ui.feature.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.platform.storage.LocalFileReader
import me.onvo.platform.system.ImagePicker
import me.onvo.ui.common.CropAspect
import me.onvo.ui.common.ImageCropper
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.encodeImageBitmapToJpeg
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.media.preparePostPhoto
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.koin.compose.koinInject

enum class PickedMediaFormat { Image, Video, Unknown }

/**
 * Validates picked gallery media so videos are NEVER silently dropped (iOS bug #2).
 * Uses both file-extension inspection and container magic bytes.
 */
object ComposerMediaValidation {
    private val videoExtensions = setOf(
        "mp4",
        "mov",
        "m4v",
        "webm",
        "mkv",
        "avi",
        "3gp",
        "3g2",
        "mpeg",
        "mpg",
        "ts",
        "wmv",
        "flv",
        "ogv",
    )

    private val isoBmffImageBrands = setOf(
        "heic",
        "heix",
        "hevc",
        "hevx",
        "heim",
        "heis",
        "mif1",
        "msf1",
        "avif",
        "avis",
        "avci",
    )

    private val isoBmffVideoBrands = setOf(
        "isom",
        "iso2",
        "iso3",
        "iso4",
        "iso5",
        "iso6",
        "mp41",
        "mp42",
        "qt  ",
        "M4V ",
        "M4VH",
        "M4VP",
        "3gp4",
        "3gp5",
        "3gp6",
        "3gp7",
        "3g2a",
        "3g2b",
        "avc1",
        "MSNV",
        "f4v ",
    )

    fun isVideoPath(path: String): Boolean {
        val clean = path.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        return ext.isNotEmpty() && ext in videoExtensions
    }

    fun detectFormat(bytes: ByteArray): PickedMediaFormat {
        if (bytes.size < 4) return PickedMediaFormat.Unknown

        // ISO BMFF box ("ftyp" at offset 4..7): distinguish video containers vs HEIC/AVIF images.
        if (bytes.size >= 12 &&
            bytes[4] == 'f'.code.toByte() &&
            bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() &&
            bytes[7] == 'p'.code.toByte()
        ) {
            val brand = buildString(4) {
                for (i in 8..11) append(bytes[i].toInt().toChar())
            }
            return when (brand) {
                in isoBmffImageBrands -> PickedMediaFormat.Image
                in isoBmffVideoBrands -> PickedMediaFormat.Video
                else -> PickedMediaFormat.Video
            }
        }

        // EBML (WebM / Matroska)
        if (bytes[0] == 0x1A.toByte() &&
            bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() &&
            bytes[3] == 0xA3.toByte()
        ) {
            return PickedMediaFormat.Video
        }

        // RIFF: distinguish WebP vs AVI
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            if (bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
            ) {
                return PickedMediaFormat.Image
            }
            if (bytes[8] == 'A'.code.toByte() &&
                bytes[9] == 'V'.code.toByte() &&
                bytes[10] == 'I'.code.toByte() &&
                bytes[11] == ' '.code.toByte()
            ) {
                return PickedMediaFormat.Video
            }
        }

        // FLV / Ogg / MPEG Program Stream
        if (bytes[0] == 'F'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'V'.code.toByte()) {
            return PickedMediaFormat.Video
        }
        if (bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()
        ) {
            return PickedMediaFormat.Video
        }
        if (bytes[0] == 0x00.toByte() &&
            bytes[1] == 0x00.toByte() &&
            bytes[2] == 0x01.toByte() &&
            (bytes[3] == 0xBA.toByte() || bytes[3] == 0xB3.toByte())
        ) {
            return PickedMediaFormat.Video
        }

        // JPEG
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return PickedMediaFormat.Image
        }

        // PNG
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return PickedMediaFormat.Image
        }

        // GIF87a / GIF89a
        if (bytes.size >= 6 &&
            bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
        ) {
            return PickedMediaFormat.Image
        }

        // BMP
        if (bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()) {
            return PickedMediaFormat.Image
        }

        return PickedMediaFormat.Unknown
    }
}

internal class ComposerImagePickerHandle(
    val isBusy: Boolean,
    val launch: () -> Unit,
)

/**
 * Picks a single photo from the gallery, rejects video selections with a clear localized toast
 * (never silently dropping them), opens the 4:5 [ImageCropper], and returns both the cropped
 * [ImageBitmap] preview and encoded JPEG bytes.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun rememberComposerImagePicker(
    enabled: Boolean,
    onCropped: (bitmap: ImageBitmap, jpegBytes: ByteArray) -> Unit,
    imagePicker: ImagePicker = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
): ComposerImagePickerHandle {
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var cropCandidate by remember { mutableStateOf<ImageBitmap?>(null) }

    cropCandidate?.let { bitmap ->
        Dialog(
            onDismissRequest = { cropCandidate = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
        ) {
            ImageCropper(
                image = bitmap,
                aspect = CropAspect.Portrait4x5,
                targetWidth = 1080,
                onCrop = { cropped ->
                    cropCandidate = null
                    scope.launch {
                        isBusy = true
                        try {
                            val bytes = withContext(dispatchers.default) {
                                encodeImageBitmapToJpeg(cropped, quality = 85)
                            }
                            if (bytes == null || bytes.isEmpty()) {
                                ToastCenter.error(trNow("compose.imageReadError"))
                            } else {
                                onCropped(cropped, bytes)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            ToastCenter.error(trNow("compose.imageReadError"))
                        } finally {
                            isBusy = false
                        }
                    }
                },
                onCancel = { cropCandidate = null },
            )
        }
    }

    val launch: () -> Unit = {
        if (enabled && !isBusy) {
            scope.launch {
                isBusy = true
                try {
                    val path = imagePicker.pickFromGallery() ?: return@launch
                    if (ComposerMediaValidation.isVideoPath(path)) {
                        ToastCenter.error(trNow("compose.videoUnsupported"))
                        return@launch
                    }
                    val rawBytes = withContext(dispatchers.io) { LocalFileReader().readBytes(path) }
                    if (rawBytes == null || rawBytes.isEmpty()) {
                        ToastCenter.error(trNow("compose.imageReadError"))
                        return@launch
                    }
                    when (ComposerMediaValidation.detectFormat(rawBytes)) {
                        PickedMediaFormat.Video -> {
                            ToastCenter.error(trNow("compose.videoUnsupported"))
                            return@launch
                        }
                        PickedMediaFormat.Image, PickedMediaFormat.Unknown -> {
                            val decoded = withContext(dispatchers.default) {
                                try {
                                    rawBytes.decodeToImageBitmap()
                                } catch (_: Throwable) {
                                    try {
                                        preparePostPhoto(path).decodeToImageBitmap()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                            }
                            if (decoded == null) {
                                ToastCenter.error(trNow("compose.imageReadError"))
                            } else {
                                cropCandidate = decoded
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    ToastCenter.error(trNow("compose.imageReadError"))
                } finally {
                    isBusy = false
                }
            }
        }
    }

    return ComposerImagePickerHandle(isBusy = isBusy, launch = launch)
}
