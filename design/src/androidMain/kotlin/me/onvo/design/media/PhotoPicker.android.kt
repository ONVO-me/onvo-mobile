package me.onvo.design.media

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import me.onvo.design.controls.LocalToasts
import me.onvo.design.text.tr
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia

@Composable
actual fun rememberPhotoPicker(
    max: Int,
    types: PickTypes,
    onPicked: (List<PickedMedia>) -> Unit,
): PhotoPicker {
    val receive = rememberMediaReceiver(onPicked)
    val limit = remember(max) { max.coerceAtMost(systemLimit()) }
    val one = rememberLauncherForActivityResult(PickVisualMedia()) { receive(listOfNotNull(it)) }
    // The contract refuses a limit of one, and the number of launchers must not change.
    val many =
        rememberLauncherForActivityResult(remember(limit) { PickMultipleVisualMedia(limit.coerceAtLeast(2)) }) { uris ->
            // The picker of old systems ignores the limit.
            receive(uris.take(limit))
        }
    return remember(one, many, limit, types) {
        object : PhotoPicker {
            override fun pick() {
                val request =
                    PickVisualMediaRequest(
                        when (types) {
                            PickTypes.Images -> PickVisualMedia.ImageOnly
                            PickTypes.Videos -> PickVisualMedia.VideoOnly
                            PickTypes.ImagesAndVideos -> PickVisualMedia.ImageAndVideo
                        },
                    )
                if (limit <= 1) one.launch(request) else many.launch(request)
            }
        }
    }
}

@Composable
actual fun rememberCamera(onTaken: (PickedMedia) -> Unit): PhotoCamera {
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val denied = tr("media.cameraDenied")
    val missing = tr("media.cameraMissing")
    val receive = rememberMediaReceiver { onTaken(it.first()) }
    // The system may end this app while the camera is open.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val camera =
        rememberLauncherForActivityResult(TakePicture()) { isTaken ->
            if (isTaken) target?.let { receive(listOf(Uri.parse(it))) }
            target = null
        }

    fun open() {
        val file = PlatformMedia.files.newCameraFile()
        if (file == null) {
            toasts.error(missing)
            return
        }
        target = file.uri
        try {
            camera.launch(Uri.parse(file.uri))
        } catch (_: ActivityNotFoundException) {
            target = null
            toasts.error(missing)
        }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { if (it) open() else toasts.error(denied) }
    val hasCamera = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val start by rememberUpdatedState {
        if (context.mustAskForCamera()) permission.launch(Manifest.permission.CAMERA) else open()
    }
    return remember(hasCamera) {
        object : PhotoCamera {
            override val isAvailable = hasCamera

            override fun takePhoto() = start()
        }
    }
}

/** Reads size and type of the chosen files, and says so when one cannot be read. */
@Composable
private fun rememberMediaReceiver(onMedia: (List<PickedMedia>) -> Unit): (List<Uri>) -> Unit {
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val failed = tr("media.pickFailed")
    val latest by rememberUpdatedState(onMedia)
    return { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val media = uris.mapNotNull { PlatformMedia.files.describe(it.toString()) }
                if (media.size < uris.size) toasts.error(failed)
                if (media.isNotEmpty()) latest(media)
            }
        }
    }
}

/** The camera app needs no permission of ours, unless the manifest names it. Then the person must have given it. */
private fun Context.mustAskForCamera(): Boolean {
    val declared = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    return Manifest.permission.CAMERA in declared &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
}

private fun systemLimit(): Int {
    val hasPicker =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)
    return if (hasPicker) MediaStore.getPickImagesMaxLimit() else Int.MAX_VALUE
}
