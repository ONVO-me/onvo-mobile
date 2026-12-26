@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.platform.media.PickTypes
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.writeToFile
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject

/**
 * System PHPickerViewController (no photo-library read permission required, matching ONVO 4.0
 * commit dcbe8cf9: "use only the system's photo picker").
 */
@Composable
actual fun rememberPhotoPicker(
    max: Int,
    types: PickTypes,
    onPicked: (List<PickedMedia>) -> Unit,
): PhotoPicker {
    val latestOnPicked = rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    val holder = remember { PickerDelegateHolder() }
    return remember(max, types) {
        object : PhotoPicker {
            override fun pick() {
                val presenter = activeTopViewController() ?: return
                val config =
                    PHPickerConfiguration().apply {
                        selectionLimit = max.coerceAtLeast(1).toLong()
                        filter =
                            when (types) {
                                PickTypes.Images -> PHPickerFilter.imagesFilter
                                PickTypes.Videos -> PHPickerFilter.videosFilter
                                PickTypes.ImagesAndVideos ->
                                    PHPickerFilter.anyFilterMatchingSubfilters(
                                        listOf(PHPickerFilter.imagesFilter, PHPickerFilter.videosFilter),
                                    )
                            }
                    }
                val picker = PHPickerViewController(configuration = config)
                val delegate =
                    OnvoPhotoPickerDelegate { results ->
                        holder.active = null
                        if (results.isEmpty()) return@OnvoPhotoPickerDelegate
                        val collected = mutableListOf<PickedMedia>()
                        var remaining = results.size
                        for (res in results) {
                            val provider = res.itemProvider
                            val utType =
                                when {
                                    provider.hasItemConformingToTypeIdentifier(UTTypeMovie.identifier) -> UTTypeMovie.identifier
                                    else -> UTTypeImage.identifier
                                }
                            provider.loadFileRepresentationForTypeIdentifier(utType) { url, _ ->
                                val copiedPath = url?.let { copyTempPick(it) }
                                scope.launch {
                                    if (copiedPath != null) {
                                        PlatformMedia.files.describe(copiedPath)?.let { collected.add(it) }
                                    }
                                    remaining -= 1
                                    if (remaining == 0 && collected.isNotEmpty()) {
                                        withContext(Dispatchers.Main) { latestOnPicked.value(collected.toList()) }
                                    }
                                }
                            }
                        }
                    }
                holder.active = delegate
                picker.delegate = delegate
                presenter.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

@Composable
actual fun rememberCamera(onTaken: (PickedMedia) -> Unit): PhotoCamera {
    val latestOnTaken = rememberUpdatedState(onTaken)
    val scope = rememberCoroutineScope()
    val holder = remember { CameraDelegateHolder() }
    val available = remember {
        UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)
    }
    return remember(available) {
        object : PhotoCamera {
            override val isAvailable: Boolean = available

            override fun takePhoto() {
                if (!available) return
                val presenter = activeTopViewController() ?: return
                val picker =
                    UIImagePickerController().apply {
                        sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                    }
                val delegate =
                    OnvoCameraDelegate { image ->
                        holder.active = null
                        if (image == null) return@OnvoCameraDelegate
                        scope.launch(Dispatchers.Default) {
                            val data = UIImageJPEGRepresentation(image, 0.9) ?: return@launch
                            val path = "${NSTemporaryDirectory().trimEnd('/')}/onvo-cam-${NSUUID().UUIDString}.jpg"
                            data.writeToFile(path, atomically = true)
                            val media = PlatformMedia.files.describe(NSURL.fileURLWithPath(path).absoluteString ?: path)
                            if (media != null) {
                                withContext(Dispatchers.Main) { latestOnTaken.value(media) }
                            }
                        }
                    }
                holder.active = delegate
                picker.delegate = delegate
                presenter.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

private class PickerDelegateHolder {
    var active: OnvoPhotoPickerDelegate? = null
}

private class CameraDelegateHolder {
    var active: OnvoCameraDelegate? = null
}

private class OnvoPhotoPickerDelegate(
    private val onFinish: (List<PHPickerResult>) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(
        picker: PHPickerViewController,
        didFinishPicking: List<*>,
    ) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onFinish(didFinishPicking.filterIsInstance<PHPickerResult>())
    }
}

private class OnvoCameraDelegate(
    private val onImage: (UIImage?) -> Unit,
) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(
        picker: UIImagePickerController,
        didFinishPickingMediaWithInfo: Map<Any?, *>,
    ) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onImage(didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onImage(null)
    }
}

private fun copyTempPick(sourceUrl: NSURL): String? {
    val srcPath = sourceUrl.path ?: return null
    val ext = sourceUrl.pathExtension?.takeIf(String::isNotBlank) ?: "jpg"
    val dstPath = "${NSTemporaryDirectory().trimEnd('/')}/onvo-pick-${NSUUID().UUIDString}.$ext"
    val ok = NSFileManager.defaultManager.copyItemAtPath(srcPath, toPath = dstPath, error = null)
    return if (ok) NSURL.fileURLWithPath(dstPath).absoluteString ?: dstPath else null
}

private fun activeTopViewController(): UIViewController? {
    val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
    val active = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive } ?: scenes.firstOrNull()
    val window =
        active?.windows?.filterIsInstance<UIWindow>()?.firstOrNull { it.isKeyWindow() }
            ?: active?.windows?.filterIsInstance<UIWindow>()?.firstOrNull()
            ?: return null
    var top = window.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}
