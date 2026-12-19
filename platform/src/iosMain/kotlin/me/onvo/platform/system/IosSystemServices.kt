@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.system

import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.config.infoPlistString
import me.onvo.platform.config.providePlatformConfig
import platform.AppTrackingTransparency.ATTrackingManager
import platform.AppTrackingTransparency.ATTrackingManagerAuthorizationStatusAuthorized
import platform.AppTrackingTransparency.ATTrackingManagerAuthorizationStatusDenied
import platform.AppTrackingTransparency.ATTrackingManagerAuthorizationStatusNotDetermined
import platform.AppTrackingTransparency.ATTrackingManagerAuthorizationStatusRestricted
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.writeToFile
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAErrorAppCancel
import platform.LocalAuthentication.LAErrorBiometryNotAvailable
import platform.LocalAuthentication.LAErrorBiometryNotEnrolled
import platform.LocalAuthentication.LAErrorPasscodeNotSet
import platform.LocalAuthentication.LAErrorSystemCancel
import platform.LocalAuthentication.LAErrorUserCancel
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCompatible
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.SafariServices.SFSafariViewController
import platform.UIKit.UIActivityItemSourceProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UIPasteboard
import platform.UIKit.UIPasteboardOptionExpirationDate
import platform.UIKit.UIPasteboardOptionLocalOnly
import platform.UIKit.UIPresentationController
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UISelectionFeedbackGenerator
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.UIKit.presentationController
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private inline fun onMainThread(crossinline block: () -> Unit) {
    if (NSThread.isMainThread) {
        block()
    } else {
        dispatch_async(dispatch_get_main_queue()) { block() }
    }
}

private fun topMostViewController(): UIViewController? {
    val scenes =
        UIApplication.sharedApplication.connectedScenes
            .mapNotNull { it as? UIWindowScene }
    val activeScene =
        scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
            ?: scenes.firstOrNull()
    val windows = activeScene?.windows?.filterIsInstance<UIWindow>().orEmpty()
    val keyWindow = windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull()
    var top = keyWindow?.rootViewController ?: return null
    while (true) {
        val next = top.presentedViewController ?: break
        top = next
    }
    return top
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return memScoped {
        NSData.create(bytes = allocArrayOf(this@toNSData), length = size.toULong())
    }
}

class IosHaptics : Haptics {
    override fun light() = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)

    override fun medium() = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)

    override fun heavy() = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy)

    override fun selection() = onMainThread {
        val gen = UISelectionFeedbackGenerator()
        gen.prepare()
        gen.selectionChanged()
    }

    override fun success() = notify(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)

    override fun warning() = notify(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)

    override fun error() = notify(UINotificationFeedbackType.UINotificationFeedbackTypeError)

    private fun impact(style: UIImpactFeedbackStyle) = onMainThread {
        val gen = UIImpactFeedbackGenerator(style = style)
        gen.prepare()
        gen.impactOccurred()
    }

    private fun notify(type: UINotificationFeedbackType) = onMainThread {
        val gen = UINotificationFeedbackGenerator()
        gen.prepare()
        gen.notificationOccurred(type)
    }
}

class IosClipboard : Clipboard {
    override fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    override fun paste(): String? = UIPasteboard.generalPasteboard.string
}

class IosShareSheet : ShareSheet {
    override val supportsImageSharing: Boolean = true

    override val isInstagramStoriesAvailable: Boolean
        get() {
            // Instagram requires a real Meta App ID (`ONVO_FB_APP_ID` in Info.plist).
            if (providePlatformConfig().facebookAppId == null) return false
            val url = NSURL.URLWithString("instagram-stories://share") ?: return false
            return UIApplication.sharedApplication.canOpenURL(url)
        }

    override val isSnapchatAvailable: Boolean
        get() {
            val url = NSURL.URLWithString("snapchat://") ?: return false
            return UIApplication.sharedApplication.canOpenURL(url)
        }

    override suspend fun shareText(
        text: String,
        subject: String?,
    ): Boolean = presentActivityItems(listOf(text), subject)

    override suspend fun shareUrl(
        url: String,
        subject: String?,
    ): Boolean {
        val item: Any = NSURL.URLWithString(url) ?: url
        return presentActivityItems(listOf(item), subject)
    }

    override suspend fun shareImage(
        imagePath: String,
        mimeType: String,
    ): Boolean {
        val url =
            if (imagePath.startsWith("file://")) {
                NSURL.URLWithString(imagePath)
            } else {
                NSURL.fileURLWithPath(imagePath)
            } ?: return false
        val image = UIImage.imageWithContentsOfFile(url.path ?: imagePath)
        val item: Any = image ?: url
        return presentActivityItems(listOf(item), subject = null)
    }

    override suspend fun sharePngToInstagramStory(
        pngBytes: ByteArray,
        sourceApplication: String?,
    ): Boolean = withContext(Dispatchers.Main) {
        if (pngBytes.isEmpty()) return@withContext false
        if (UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateActive) {
            return@withContext false
        }
        val appId =
            sourceApplication?.trim()?.takeIf(String::isNotEmpty)
                ?: providePlatformConfig().facebookAppId
                ?: return@withContext false
        val url =
            NSURL.URLWithString("instagram-stories://share?source_application=$appId")
                ?: return@withContext false
        if (!UIApplication.sharedApplication.canOpenURL(url)) return@withContext false

        val pngData = pngBytes.toNSData()
        val items = listOf(mapOf<Any?, Any?>("com.instagram.sharedSticker.backgroundImage" to pngData))
        val options =
            mapOf<Any?, Any?>(
                UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(300.0),
                UIPasteboardOptionLocalOnly to true,
            )
        UIPasteboard.generalPasteboard.setItems(items, options = options)

        suspendCancellableCoroutine { cont ->
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>()) { opened ->
                if (cont.isActive) cont.resume(opened)
            }
        }
    }

    override suspend fun sharePngToSnapchat(
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean {
        // Without SCSDKCreativeKit linked, fall back to the native image share sheet where
        // Snapchat appears directly alongside Messages, X, and other image-aware apps.
        return sharePngImage(pngBytes, fileName)
    }

    override suspend fun sharePngImage(
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean {
        if (pngBytes.isEmpty()) return false
        val image = UIImage.imageWithData(pngBytes.toNSData()) ?: return false
        return presentActivityItems(listOf(image), subject = null)
    }

    private suspend fun presentActivityItems(
        items: List<Any>,
        subject: String?,
    ): Boolean = withContext(Dispatchers.Main) {
        val presenter = topMostViewController() ?: return@withContext false
        val activityItems =
            if (subject == null) {
                items
            } else {
                items.map { ShareActivityItemSource(it, subject) }
            }
        suspendCancellableCoroutine { cont ->
            val controller = UIActivityViewController(activityItems = activityItems, applicationActivities = null)
            controller.popoverPresentationController?.let { pop ->
                val bounds = presenter.view.bounds
                pop.sourceView = presenter.view
                bounds.useContents {
                    pop.sourceRect = CGRectMake(size.width / 2.0, size.height - 60.0, 0.0, 0.0)
                }
                pop.permittedArrowDirections = 0uL
            }
            controller.completionWithItemsHandler = { _, completed, _, _ ->
                if (cont.isActive) cont.resume(completed)
            }
            presenter.presentViewController(controller, animated = true, completion = null)
        }
    }
}

class IosImagePicker : ImagePicker {
    override suspend fun pickFromGallery(): String? = withContext(Dispatchers.Main) {
        val presenter = topMostViewController() ?: return@withContext null
        suspendCancellableCoroutine { cont ->
            val config =
                PHPickerConfiguration().apply {
                    filter = PHPickerFilter.imagesFilter()
                    selectionLimit = 1L
                    preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCompatible
                }
            val picker = PHPickerViewController(config)
            var retainedDelegate: GalleryPickerDelegate? = null
            val delegate =
                GalleryPickerDelegate(
                    onFinish = { path ->
                        retainedDelegate = null
                        if (cont.isActive) cont.resume(path)
                    },
                )
            retainedDelegate = delegate
            picker.delegate = delegate
            picker.presentationController?.delegate = delegate
            cont.invokeOnCancellation {
                retainedDelegate = null
                onMainThread { picker.dismissViewControllerAnimated(true, completion = null) }
            }
            presenter.presentViewController(picker, animated = true, completion = null)
            @Suppress("UNUSED_EXPRESSION")
            retainedDelegate
        }
    }

    override suspend fun pickFromCamera(): String? = withContext(Dispatchers.Main) {
        if (!UIImagePickerController.isSourceTypeAvailable(
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera,
            )
        ) {
            return@withContext null
        }
        if (infoPlistString("NSCameraUsageDescription").isNullOrBlank()) {
            return@withContext null
        }
        val presenter = topMostViewController() ?: return@withContext null
        suspendCancellableCoroutine { cont ->
            val picker =
                UIImagePickerController().apply {
                    sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                    allowsEditing = false
                }
            var retainedDelegate: CameraPickerDelegate? = null
            val delegate =
                CameraPickerDelegate(
                    onFinish = { path ->
                        retainedDelegate = null
                        if (cont.isActive) cont.resume(path)
                    },
                )
            retainedDelegate = delegate
            picker.delegate = delegate
            picker.presentationController?.delegate = delegate
            cont.invokeOnCancellation {
                retainedDelegate = null
                onMainThread { picker.dismissViewControllerAnimated(true, completion = null) }
            }
            presenter.presentViewController(picker, animated = true, completion = null)
            @Suppress("UNUSED_EXPRESSION")
            retainedDelegate
        }
    }
}

private class GalleryPickerDelegate(
    private val onFinish: (String?) -> Unit,
) : NSObject(),
    PHPickerViewControllerDelegateProtocol,
    UIAdaptivePresentationControllerDelegateProtocol {
    private var completed = false

    private fun deliver(path: String?) {
        if (completed) return
        completed = true
        onFinish(path)
    }

    override fun picker(
        picker: PHPickerViewController,
        didFinishPicking: List<*>,
    ) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val first = didFinishPicking.filterIsInstance<PHPickerResult>().firstOrNull()
        if (first == null) {
            deliver(null)
            return
        }
        val provider = first.itemProvider
        val typeId = UTTypeImage.identifier
        provider.loadFileRepresentationForTypeIdentifier(typeId) { url, error ->
            if (error != null || url == null) {
                deliver(null)
                return@loadFileRepresentationForTypeIdentifier
            }
            // The provider's temporary file is deleted immediately after this callback returns,
            // so copy it into our own temp file synchronously here.
            val ext = url.pathExtension?.takeIf(String::isNotBlank) ?: "jpg"
            val destPath = "${NSTemporaryDirectory()}onvo-pick-${NSUUID().UUIDString}.$ext"
            val destUrl = NSURL.fileURLWithPath(destPath)
            val copied =
                NSFileManager.defaultManager.copyItemAtURL(
                    url,
                    toURL = destUrl,
                    error = null,
                )
            deliver(if (copied) destPath else null)
        }
    }

    override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
        deliver(null)
    }
}

private class CameraPickerDelegate(
    private val onFinish: (String?) -> Unit,
) : NSObject(),
    UIImagePickerControllerDelegateProtocol,
    UINavigationControllerDelegateProtocol,
    UIAdaptivePresentationControllerDelegateProtocol {
    private var completed = false

    private fun deliver(path: String?) {
        if (completed) return
        completed = true
        onFinish(path)
    }

    override fun imagePickerController(
        picker: UIImagePickerController,
        didFinishPickingMediaWithInfo: Map<Any?, *>,
    ) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        picker.dismissViewControllerAnimated(true) {
            if (image == null) {
                deliver(null)
                return@dismissViewControllerAnimated
            }
            val data = UIImageJPEGRepresentation(image, 0.92)
            if (data == null) {
                deliver(null)
                return@dismissViewControllerAnimated
            }
            val destPath = "${NSTemporaryDirectory()}onvo-cam-${NSUUID().UUIDString}.jpg"
            val wrote = data.writeToFile(destPath, atomically = true)
            deliver(if (wrote) destPath else null)
        }
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true) {
            deliver(null)
        }
    }

    override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
        deliver(null)
    }
}

class IosBiometricAuth : BiometricAuth {
    override suspend fun canAuthenticate(): Boolean {
        val context = LAContext()
        return context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error = null)
    }

    override suspend fun authenticate(reason: String): BiometricResult = suspendCancellableCoroutine { cont ->
        val context = LAContext()
        if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error = null)) {
            cont.resume(BiometricResult.NotAvailable)
            return@suspendCancellableCoroutine
        }
        context.evaluatePolicy(
            LAPolicyDeviceOwnerAuthenticationWithBiometrics,
            localizedReason = reason,
        ) { success, error ->
            if (!cont.isActive) return@evaluatePolicy
            val result =
                when {
                    success -> BiometricResult.Success
                    error == null -> BiometricResult.Failed("Biometric authentication failed")
                    error.code == LAErrorUserCancel ||
                        error.code == LAErrorSystemCancel ||
                        error.code == LAErrorAppCancel -> BiometricResult.UserCancelled
                    error.code == LAErrorBiometryNotAvailable ||
                        error.code == LAErrorBiometryNotEnrolled ||
                        error.code == LAErrorPasscodeNotSet -> BiometricResult.NotAvailable
                    else -> BiometricResult.Failed(error.localizedDescription)
                }
            cont.resume(result)
        }
    }
}

class IosDeepLinkHandler : DeepLinkHandler {
    override fun isEnabled(): Boolean = true
}

class IosGallerySaver : GallerySaver {
    override suspend fun savePng(
        bytes: ByteArray,
        fileName: String,
    ): String? {
        if (bytes.isEmpty()) return null
        val image = UIImage.imageWithData(bytes.toNSData()) ?: return null
        val authorized =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
                    val ok =
                        status == PHAuthorizationStatusAuthorized ||
                            status == PHAuthorizationStatusLimited
                    if (cont.isActive) cont.resume(ok)
                }
            }
        if (!authorized) return null

        val saved =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                    {
                        PHAssetChangeRequest.creationRequestForAssetFromImage(image)
                    },
                    completionHandler = { success, _ ->
                        if (cont.isActive) cont.resume(success)
                    },
                )
            }
        return if (saved) fileName else null
    }
}

class IosInAppBrowser : InAppBrowser {
    override fun open(url: String): Boolean {
        val nsUrl = NSURL.URLWithString(url) ?: return false
        val scheme = nsUrl.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        onMainThread {
            val presenter = topMostViewController() ?: return@onMainThread
            val safari = SFSafariViewController(uRL = nsUrl)
            presenter.presentViewController(safari, animated = true, completion = null)
        }
        return true
    }
}

class IosTrackingPermission : TrackingPermission {
    override suspend fun requestIfNeeded(): TrackingStatus = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            ATTrackingManager.requestTrackingAuthorizationWithCompletionHandler { status ->
                val mapped =
                    when (status) {
                        ATTrackingManagerAuthorizationStatusNotDetermined -> TrackingStatus.NotDetermined
                        ATTrackingManagerAuthorizationStatusRestricted -> TrackingStatus.Restricted
                        ATTrackingManagerAuthorizationStatusDenied -> TrackingStatus.Denied
                        ATTrackingManagerAuthorizationStatusAuthorized -> TrackingStatus.Authorized
                        else -> TrackingStatus.NotDetermined
                    }
                if (cont.isActive) cont.resume(mapped)
            }
        }
    }
}

private class ShareActivityItemSource(
    private val item: Any,
    private val subject: String,
) : NSObject(),
    UIActivityItemSourceProtocol {
    override fun activityViewControllerPlaceholderItem(activityViewController: UIActivityViewController): Any = item

    @ObjCSignatureOverride
    override fun activityViewController(
        activityViewController: UIActivityViewController,
        itemForActivityType: String?,
    ): Any = item

    @ObjCSignatureOverride
    override fun activityViewController(
        activityViewController: UIActivityViewController,
        subjectForActivityType: String?,
    ): String = subject
}

actual class HapticsFactory {
    actual fun create(): Haptics = IosHaptics()
}

actual class ClipboardFactory {
    actual fun create(): Clipboard = IosClipboard()
}

actual class ShareSheetFactory {
    actual fun create(): ShareSheet = IosShareSheet()
}

actual class ImagePickerFactory {
    actual fun create(): ImagePicker = IosImagePicker()
}

actual class BiometricAuthFactory {
    actual fun create(): BiometricAuth = IosBiometricAuth()
}

actual class DeepLinkHandlerFactory {
    actual fun create(): DeepLinkHandler = IosDeepLinkHandler()
}

actual class GallerySaverFactory {
    actual fun create(): GallerySaver = IosGallerySaver()
}

actual class InAppBrowserFactory {
    actual fun create(): InAppBrowser = IosInAppBrowser()
}

actual class TrackingPermissionFactory {
    actual fun create(): TrackingPermission = IosTrackingPermission()
}
