package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.launch
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.platform.media.PlatformMedia
import me.onvo.platform.media.SaveResult

/** Save and share for the picture that is open. */
@Composable
internal fun PictureActions(item: MediaItem) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    // A new picture starts without the last one's check mark.
    var isSaved by remember(item.id) { mutableStateOf(false) }
    var isWorking by remember(item.id) { mutableStateOf(false) }
    var isDenied by remember(item.id) { mutableStateOf(false) }
    val toasts = LocalToasts.current
    val saveFailed = tr("media.saveFailed")
    val shareFailed = tr("media.shareFailed")

    fun work(action: suspend () -> Unit) {
        if (isWorking) return
        isWorking = true
        scope.launch {
            try {
                action()
            } finally {
                isWorking = false
            }
        }
    }

    IconButton(
        icon = if (isSaved) OnvoIcon.Check else OnvoIcon.Download,
        label = tr(if (isSaved) "media.saved" else "media.save"),
        onClick = {
            if (!isSaved) {
                work {
                    val picture = loadPictureFile(context, item.url)
                    when (picture?.let { PlatformMedia.exporter.saveToGallery(it.bytes, PICTURE_NAME, it.mimeType) }) {
                        SaveResult.Saved -> isSaved = true
                        SaveResult.Denied -> isDenied = true
                        SaveResult.Failed, null -> toasts.error(saveFailed)
                    }
                }
            }
        },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        surface = IconButtonSurface.GlassClear,
        enabled = !isWorking,
    )
    IconButton(
        icon = OnvoIcon.Share,
        label = tr("media.share"),
        onClick = {
            work {
                val picture = loadPictureFile(context, item.url)
                val isShared = picture != null && PlatformMedia.exporter.share(picture.bytes, PICTURE_NAME, picture.mimeType)
                if (!isShared) toasts.error(shareFailed)
            }
        },
        surface = IconButtonSurface.GlassClear,
        enabled = !isWorking,
    )
    if (isDenied) DeniedDialog { isDenied = false }
}

private const val PICTURE_NAME = "ONVO"

/** The problem stays until it is answered: a message alone would not lead to the settings. */
@Composable
private fun DeniedDialog(onDismiss: () -> Unit) {
    ConfirmDialog(
        title = tr("media.photosDenied"),
        message = tr("media.photosDeniedHint"),
        confirmTitle = tr("media.openSettings"),
        onConfirm = PlatformMedia.exporter::openAppSettings,
        onDismiss = onDismiss,
    )
}
