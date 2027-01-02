package me.onvo.feature.compose.picture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import me.onvo.core.result.AppResult
import me.onvo.design.media.PhotoCamera
import me.onvo.design.media.PhotoPicker
import me.onvo.design.media.rememberCamera
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia

/** The photo library and the camera for a composer. */
@Stable
internal class PictureSource(
    private val picker: PhotoPicker,
    private val camera: PhotoCamera,
) {
    val hasCamera: Boolean get() = camera.isAvailable

    fun openLibrary() = picker.pick()

    fun openCamera() = camera.takePhoto()
}

/** @param most how many photos can be chosen at once. */
@Composable
internal fun rememberPictureSource(
    most: Int = 1,
    types: PickTypes = PickTypes.Images,
    onPicked: (List<PickedMedia>) -> Unit,
): PictureSource {
    val latest by rememberUpdatedState(onPicked)
    val picker = rememberPhotoPicker(max = most.coerceAtLeast(1), types = types) { latest(it) }
    val camera = rememberCamera { latest(listOf(it)) }
    return remember(picker, camera) { PictureSource(picker, camera) }
}

/** Larger than a finished story, so that a photo can be enlarged on the table. */
private val ForTheTable = PhotoSpec(maxPixels = 2560, maxBytes = 12 shl 20, quality = 92)

/** Upright, without what the camera wrote about the place. Null when it can not be read. */
internal suspend fun storyBytes(media: PickedMedia): ByteArray? =
    (PlatformMedia.files.preparePhoto(media, ForTheTable) as? AppResult.Success)?.value?.bytes
