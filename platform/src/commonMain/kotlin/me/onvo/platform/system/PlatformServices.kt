package me.onvo.platform.system

import kotlin.time.Duration

/**
 * Aggregated declarations for haptics, clipboard, share sheet, image picker,
 * biometric auth, and deep linking. One file because each is a small protocol.
 * Each gets its own actual file per platform.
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

    /**
     * For a text that is as good as a password for [lifetime]. The system hides it in its preview,
     * and it leaves the clipboard when its time is over, unless something else was copied since.
     */
    fun copySecret(
        text: String,
        lifetime: Duration,
    ) = copy(text)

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
}

interface ImagePicker {
    suspend fun pickFromGallery(): String?

    suspend fun pickFromCamera(): String?
}

/** Asks whoever holds the phone for its fingerprint, face, PIN, pattern or password. */
interface BiometricAuth {
    /** False for a phone without a screen lock, which has nothing to ask for. */
    suspend fun canAuthenticate(): Boolean

    /** [reason] is shown to the person. */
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

/** DECISIONS.md B.3 — disabled in Phase 1. */
interface DeepLinkHandler {
    fun isEnabled(): Boolean
}

/**
 * Saves an image (PNG bytes) to a user-visible location and returns the saved
 * path/URI, or null on failure. Used by the QR card's "Download" action.
 *  - Android: MediaStore (Pictures/ONVO).
 *  - iOS: the Photos library (`UIImageWriteToSavedPhotosAlbum`; needs the
 *    `NSPhotoLibraryAddUsageDescription` Info.plist key + user permission).
 *  - Desktop: the user's `Downloads` folder.
 */
interface GallerySaver {
    suspend fun savePng(
        bytes: ByteArray,
        fileName: String,
    ): String?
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
