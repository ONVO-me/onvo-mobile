package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PreparedPhoto

/** Opens the photo picker of the system. The app sees only what the person chooses, and needs no permission. */
@Stable
interface PhotoPicker {
    fun pick()
}

/** Opens the camera app. */
@Stable
interface PhotoCamera {
    /** False on devices without a camera. Leave the button out then. */
    val isAvailable: Boolean

    fun takePhoto()
}

/**
 * @param max how many can be chosen at once.
 * @param onPicked gets at least one item, in the order they were chosen. It is not called when the
 *   person changes their mind. Files that cannot be read are left out with a message.
 */
@Composable
expect fun rememberPhotoPicker(
    max: Int = 1,
    types: PickTypes = PickTypes.Images,
    onPicked: (List<PickedMedia>) -> Unit,
): PhotoPicker

/** @param onTaken is not called when the person goes back without a photo. */
@Composable
expect fun rememberCamera(onTaken: (PickedMedia) -> Unit): PhotoCamera

/** Picks or takes one photo, lets the person crop it, and hands over the file for the upload. */
@Stable
class CroppedPhotoInput internal constructor(
    private val picker: PhotoPicker,
    private val camera: PhotoCamera,
) {
    val hasCamera: Boolean get() = camera.isAvailable

    fun pick() = picker.pick()

    fun takePhoto() = camera.takePhoto()
}

@Composable
fun rememberCroppedPhotoInput(
    shapes: List<CropShape>,
    spec: PhotoSpec,
    onPhoto: (PreparedPhoto) -> Unit,
): CroppedPhotoInput {
    var candidate by remember { mutableStateOf<PickedMedia?>(null) }
    val latest by rememberUpdatedState(onPhoto)
    val picker = rememberPhotoPicker { candidate = it.first() }
    val camera = rememberCamera { candidate = it }
    candidate?.let { media ->
        ImageCropper(
            media = media,
            shapes = shapes,
            spec = spec,
            onDone = {
                candidate = null
                latest(it)
            },
            onCancel = { candidate = null },
        )
    }
    return remember(picker, camera) { CroppedPhotoInput(picker, camera) }
}

/** A photo that was picked but not sent yet. */
@Composable
fun PickedImage(
    media: PickedMedia,
    label: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) = LocalImage(media.uri, label, modifier, contentScale)
