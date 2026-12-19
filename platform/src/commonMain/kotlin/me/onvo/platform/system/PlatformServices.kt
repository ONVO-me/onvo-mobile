package me.onvo.platform.system

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Aggregated declarations for haptics, clipboard, share sheet, image picker,
 * biometric auth, deep linking, gallery saver, in-app browser, and tracking permission.
 */

interface Haptics {
    fun light()

    fun medium()

    fun heavy()

    fun selection()

    fun success()

    fun warning()

    fun error()
}

interface Clipboard {
    fun copy(text: String)

    fun paste(): String?
}

interface ShareSheet {
    suspend fun shareText(
        text: String,
        subject: String? = null,
    ): Boolean

    suspend fun shareUrl(
        url: String,
        subject: String? = null,
    ): Boolean

    suspend fun shareImage(
        imagePath: String,
        mimeType: String = "image/jpeg",
    ): Boolean

    /** True when native image sharing is available on this platform. */
    val supportsImageSharing: Boolean
        get() = false

    /** True when Instagram Stories handoff (`instagram-stories://share`) is available and configured with a real Meta App ID. */
    val isInstagramStoriesAvailable: Boolean
        get() = false

    /** Alias for [isInstagramStoriesAvailable] matching the reconciled capability contract. */
    val supportsInstagramStories: Boolean
        get() = isInstagramStoriesAvailable

    /** True when Snapchat is installed on the device. */
    val isSnapchatAvailable: Boolean
        get() = false

    /**
     * Pushes a rendered PNG share card to Instagram Stories (pasteboard + URL scheme on iOS;
     * `com.instagram.share.ADD_TO_STORY` intent on Android).
     */
    suspend fun sharePngToInstagramStory(
        pngBytes: ByteArray,
        sourceApplication: String? = null,
    ): Boolean = false

    /**
     * Shares a rendered PNG share card to Snapchat (direct SDK when configured, otherwise falls
     * back to the native system image share sheet).
     */
    suspend fun sharePngToSnapchat(
        pngBytes: ByteArray,
        fileName: String = "onvo-card.png",
    ): Boolean = false

    /** Presents the native system image share sheet for raw PNG bytes. */
    suspend fun sharePngImage(
        pngBytes: ByteArray,
        fileName: String = "onvo-card.png",
    ): Boolean = false
}

interface ImagePicker {
    suspend fun pickFromGallery(): String?

    suspend fun pickFromCamera(): String?
}

interface BiometricAuth {
    suspend fun canAuthenticate(): Boolean

    suspend fun authenticate(reason: String): BiometricResult
}

sealed interface BiometricResult {
    data object Success : BiometricResult

    data object UserCancelled : BiometricResult

    data object NotAvailable : BiometricResult

    data class Failed(
        val reason: String,
    ) : BiometricResult
}

/**
 * Process-wide cold-start-safe bus for inbound `onvo://` and universal-link URLs.
 * Swift `onOpenURL` / `onContinueUserActivity` and Android `MainActivity` push raw URLs here;
 * `:ui`/`:composeApp` collects them and parses via `DeepLinkParser`.
 */
object PlatformDeepLinkBus {
    private val pendingState = MutableStateFlow<String?>(null)
    private val channel = Channel<String>(Channel.CONFLATED)

    val urls: Flow<String> = channel.receiveAsFlow()

    fun onIncomingUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        pendingState.value = trimmed
        channel.trySend(trimmed)
    }

    fun consumePending(): String? {
        val current = pendingState.value ?: return null
        pendingState.value = null
        return current
    }
}

interface DeepLinkHandler {
    fun isEnabled(): Boolean

    fun incomingUrls(): Flow<String> = PlatformDeepLinkBus.urls

    fun consumePendingUrl(): String? = PlatformDeepLinkBus.consumePending()
}

/**
 * Saves an image (PNG bytes) to a user-visible location and returns the saved
 * path/URI, or null on failure.
 *  - Android: MediaStore (Pictures/ONVO).
 *  - iOS: the Photos library (`PHPhotoLibrary` add-only auth + completion continuation).
 *  - Desktop: the user's `Downloads` folder.
 */
interface GallerySaver {
    suspend fun savePng(
        bytes: ByteArray,
        fileName: String,
    ): String?
}

/**
 * Opens an external URL in an in-app browser sheet:
 * - iOS: `SFSafariViewController`
 * - Android: Chrome Custom Tabs (`androidx.browser`) with `ACTION_VIEW` fallback
 * - Desktop: system default browser
 */
interface InAppBrowser {
    fun open(url: String): Boolean
}

enum class TrackingStatus {
    NotDetermined,
    Restricted,
    Denied,
    Authorized,
    NotApplicable,
}

/**
 * App Tracking Transparency permission request (iOS-only; returns [TrackingStatus.NotApplicable]
 * on Android and Desktop). On iOS this is chained 500 ms after the notification prompt.
 */
interface TrackingPermission {
    suspend fun requestIfNeeded(): TrackingStatus
}

expect class HapticsFactory() {
    fun create(): Haptics
}

expect class ClipboardFactory() {
    fun create(): Clipboard
}

expect class ShareSheetFactory() {
    fun create(): ShareSheet
}

expect class ImagePickerFactory() {
    fun create(): ImagePicker
}

expect class BiometricAuthFactory() {
    fun create(): BiometricAuth
}

expect class DeepLinkHandlerFactory() {
    fun create(): DeepLinkHandler
}

expect class GallerySaverFactory() {
    fun create(): GallerySaver
}

expect class InAppBrowserFactory() {
    fun create(): InAppBrowser
}

expect class TrackingPermissionFactory() {
    fun create(): TrackingPermission
}
