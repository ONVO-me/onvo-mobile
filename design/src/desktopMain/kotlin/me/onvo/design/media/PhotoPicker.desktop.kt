package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import java.awt.FileDialog
import java.awt.Frame
import kotlinx.coroutines.launch
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia

@Composable
actual fun rememberPhotoPicker(
    max: Int,
    types: PickTypes,
    onPicked: (List<PickedMedia>) -> Unit,
): PhotoPicker {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onPicked)
    return remember(max) {
        object : PhotoPicker {
            override fun pick() {
                scope.launch {
                    val dialog =
                        FileDialog(null as Frame?).apply {
                            isMultipleMode = max > 1
                            isVisible = true
                        }
                    val media = dialog.files.take(max).mapNotNull { PlatformMedia.files.describe(it.toURI().toString()) }
                    if (media.isNotEmpty()) latest(media)
                }
            }
        }
    }
}

@Composable
actual fun rememberCamera(onTaken: (PickedMedia) -> Unit): PhotoCamera = remember {
    object : PhotoCamera {
        override val isAvailable = false

        override fun takePhoto() = Unit
    }
}
