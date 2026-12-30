package me.onvo.platform.system

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.platform.AppContextHolder

class AndroidHaptics : Haptics {
    private fun vibrator(): Vibrator? = AppContextHolder.applicationContext?.let { ctx ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrate(
        durationMs: Long,
        amplitude: Int = VibrationEffect.DEFAULT_AMPLITUDE,
    ) {
        val v = vibrator() ?: return
        v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
    }

    override fun light() = vibrate(10)

    override fun medium() = vibrate(20)

    override fun heavy() = vibrate(40)

    override fun selection() = vibrate(5)

    override fun success() = vibrate(15)

    override fun warning() = vibrate(25)

    override fun error() = vibrate(50)
}

class AndroidShareSheet : ShareSheet {
    private fun launchSendIntent(content: Intent): Boolean {
        val context = AppContextHolder.applicationContext ?: return false
        return try {
            val chooser =
                Intent.createChooser(content, null).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            context.startActivity(chooser)
            true
        } catch (t: Throwable) {
            false
        }
    }

    override suspend fun shareText(
        text: String,
        subject: String?,
    ): Boolean = launchSendIntent(
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        },
    )

    override suspend fun shareUrl(
        url: String,
        subject: String?,
    ): Boolean = shareText(url, subject)

    override suspend fun shareImage(
        imagePath: String,
        mimeType: String,
    ): Boolean {
        // Stub for Phase 3 — proper impl requires FileProvider setup
        return false
    }
}

class AndroidImagePicker : ImagePicker {
    /**
     * Launches the system Photo Picker (`ActivityResultContracts.PickVisualMedia`) on the
     * foreground [androidx.activity.ComponentActivity] (tracked by [AndroidActivityHolder]),
     * bridging the async result into a suspend call. Returns the picked `content://` URI as a
     * string — [me.onvo.platform.storage.LocalFileReader] reads content URIs directly, so no
     * temp-file copy is needed. Returns null if the user cancels or no Activity is foreground.
     */
    override suspend fun pickFromGallery(): String? = withContext(Dispatchers.Main.immediate) {
        val activity = AndroidActivityHolder.current() as? ComponentActivity ?: return@withContext null
        // M41: rotation no longer orphans this coroutine — MainActivity declares
        // configChanges=orientation|screenSize|… so it isn't recreated on rotation. Process death
        // tears down the whole coroutine (nothing to leak). The withTimeoutOrNull is defensive
        // belt-and-suspenders: should the registry result ever fail to arrive, the call resolves to
        // null (treated as "cancelled") after a generous window instead of suspending forever.
        // (Full process-death survival — restoring the pick across a cold start — would need an
        // onCreate-registered ActivityResultLauncher + SavedStateHandle and is feature work.)
        withTimeoutOrNull(PICK_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val key = "onvo_pick_${SystemClock.elapsedRealtimeNanos()}"
                lateinit var launcher: ActivityResultLauncher<PickVisualMediaRequest>
                launcher =
                    activity.activityResultRegistry.register(key, PickVisualMedia()) { uri ->
                        launcher.unregister()
                        if (cont.isActive) cont.resume(uri?.toString())
                    }
                cont.invokeOnCancellation { launcher.unregister() }
                try {
                    launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                } catch (_: RuntimeException) {
                    launcher.unregister()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private companion object {
        // Generous upper bound on a single pick — long enough never to interrupt real browsing,
        // short enough to recover from an unforeseen orphaned result instead of leaking forever.
        const val PICK_TIMEOUT_MS = 5L * 60L * 1000L
    }

    // Camera capture requires a FileProvider + TakePicture contract; deferred (the composer
    // and profile-edit flows use the gallery picker). Documented as a known gap.
    override suspend fun pickFromCamera(): String? = null
}

class AndroidDeepLinkHandler : DeepLinkHandler {
    override fun isEnabled(): Boolean = false // DECISIONS.md B.3
}

actual class HapticsFactory {
    actual fun create(): Haptics = AndroidHaptics()
}

actual class ClipboardFactory {
    actual fun create(): Clipboard = AndroidClipboard()
}

actual class ShareSheetFactory {
    actual fun create(): ShareSheet = AndroidShareSheet()
}

actual class ImagePickerFactory {
    actual fun create(): ImagePicker = AndroidImagePicker()
}

actual class BiometricAuthFactory {
    actual fun create(): BiometricAuth = AndroidBiometricAuth()
}

actual class DeepLinkHandlerFactory {
    actual fun create(): DeepLinkHandler = AndroidDeepLinkHandler()
}

class AndroidGallerySaver : GallerySaver {
    override suspend fun savePng(
        bytes: ByteArray,
        fileName: String,
    ): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val ctx = AppContextHolder.applicationContext ?: return@withContext null
        val safe = fileName.ifBlank { "onvo-qr" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val display = if (safe.endsWith(".png", ignoreCase = true)) safe else "$safe.png"
        try {
            val values =
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, display)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ONVO")
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
            val resolver = ctx.contentResolver
            val collection =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.provider.MediaStore.Images.Media.getContentUri(
                        android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    )
                } else {
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
            val uri = resolver.insert(collection, values) ?: return@withContext null
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@withContext null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri.toString()
        } catch (t: Throwable) {
            null
        }
    }
}

actual class GallerySaverFactory {
    actual fun create(): GallerySaver = AndroidGallerySaver()
}
