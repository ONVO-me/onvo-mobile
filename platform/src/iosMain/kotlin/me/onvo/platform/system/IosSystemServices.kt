@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.system

import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.preferredLanguages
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
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UIPasteboard
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UISelectionFeedbackGenerator
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

class IosHaptics : Haptics {
    override fun light() = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight).impactOccurred()

    override fun medium() = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()

    override fun heavy() = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy).impactOccurred()

    override fun selection() = UISelectionFeedbackGenerator().selectionChanged()

    override fun success() = UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)

    override fun warning() = UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)

    override fun error() = UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeError)
}

class IosClipboard : Clipboard {
    override fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    override fun paste(): String? = UIPasteboard.generalPasteboard.string
}

class IosShareSheet : ShareSheet {
    override suspend fun shareText(
        text: String,
        subject: String?,
    ): Boolean = presentShare(listOf(text))

    override suspend fun shareUrl(
        url: String,
        subject: String?,
    ): Boolean = presentShare(listOf(NSURL.URLWithString(url) ?: url))

    override suspend fun shareImage(
        imagePath: String,
        mimeType: String,
    ): Boolean {
        val url = NSURL.fileURLWithPath(imagePath)
        return presentShare(listOf(url))
    }

    private suspend fun presentShare(items: List<Any>): Boolean = withContext(Dispatchers.Main) {
        val presenter = topMostViewController() ?: return@withContext false
        val vc = UIActivityViewController(activityItems = items, applicationActivities = null)
        presenter.presentViewController(vc, animated = true, completion = null)
        true
    }
}

class IosImagePicker : ImagePicker {
    override suspend fun pickFromGallery(): String? = null

    override suspend fun pickFromCamera(): String? = null
}

class IosBiometricAuth : BiometricAuth {
    override suspend fun canAuthenticate(): Boolean =
        LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error = null)

    override suspend fun authenticate(reason: String): BiometricResult = suspendCancellableCoroutine { cont ->
        val context = LAContext()
        if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error = null)) {
            cont.resume(BiometricResult.NotAvailable)
            return@suspendCancellableCoroutine
        }
        context.evaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, localizedReason = reason) { success, error ->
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
        val data = memScoped { NSData.create(bytes = allocArrayOf(bytes), length = bytes.size.toULong()) }
        val image = UIImage.imageWithData(data) ?: return null
        val authorized =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
                    val ok = status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
                    if (cont.isActive) cont.resume(ok)
                }
            }
        if (!authorized) return null
        val saved =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                    { PHAssetChangeRequest.creationRequestForAssetFromImage(image) },
                    completionHandler = { success, _ -> if (cont.isActive) cont.resume(success) },
                )
            }
        return if (saved) fileName else null
    }
}

private object IosAppLanguages : AppLanguages {
    override val isSupported: Boolean = false

    override fun chosen(): String? = null

    override fun choose(code: String?) = Unit

    override fun ofDevice(): List<String> =
        NSLocale.preferredLanguages
            .filterIsInstance<String>()
            .map { it.substringBefore('-').substringBefore('_').lowercase() }
            .distinct()
}

internal fun topMostViewController(): UIViewController? {
    val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
    val active = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive } ?: scenes.firstOrNull()
    val window =
        active?.windows?.filterIsInstance<UIWindow>()?.firstOrNull { it.isKeyWindow() }
            ?: active?.windows?.filterIsInstance<UIWindow>()?.firstOrNull()
            ?: return null
    var top = window.rootViewController
    while (top?.presentedViewController != null) {
        top = top.presentedViewController
    }
    return top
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

actual fun createAppLanguages(): AppLanguages = IosAppLanguages
