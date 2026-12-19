package me.onvo.platform.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.platform.AppContextHolder
import me.onvo.platform.config.providePlatformConfig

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

class AndroidClipboard : Clipboard {
    private fun manager(): ClipboardManager? = AppContextHolder.applicationContext
        ?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    override fun copy(text: String) {
        manager()?.setPrimaryClip(ClipData.newPlainText("onvo", text))
    }

    override fun paste(): String? = manager()
        ?.primaryClip
        ?.getItemAt(0)
        ?.text
        ?.toString()
}

class AndroidShareSheet : ShareSheet {
    override val supportsImageSharing: Boolean = true

    override val isInstagramStoriesAvailable: Boolean
        get() {
            val ctx = AppContextHolder.applicationContext ?: return false
            if (providePlatformConfig().facebookAppId == null) return false
            val intent =
                Intent("com.instagram.share.ADD_TO_STORY").apply {
                    type = "image/png"
                    setPackage("com.instagram.android")
                }
            return intent.resolveActivity(ctx.packageManager) != null
        }

    override val isSnapchatAvailable: Boolean
        get() {
            val ctx = AppContextHolder.applicationContext ?: return false
            return runCatching {
                ctx.packageManager.getLaunchIntentForPackage("com.snapchat.android") != null
            }.getOrDefault(false)
        }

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
    ): Boolean = withContext(Dispatchers.IO) {
        val ctx = AppContextHolder.applicationContext ?: return@withContext false
        val uri =
            when {
                imagePath.startsWith("content://") -> Uri.parse(imagePath)
                else -> {
                    val file =
                        if (imagePath.startsWith("file://")) {
                            File(Uri.parse(imagePath).path.orEmpty())
                        } else {
                            File(imagePath)
                        }
                    if (!file.isFile) return@withContext false
                    val staged = stageSharedCacheFile(ctx, file.readBytes(), file.name) ?: return@withContext false
                    runCatching {
                        FileProvider.getUriForFile(ctx, "${ctx.packageName}.onvo.fileprovider", staged)
                    }.getOrNull() ?: return@withContext false
                }
            }
        launchSendIntent(
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    }

    override suspend fun sharePngToInstagramStory(
        pngBytes: ByteArray,
        sourceApplication: String?,
    ): Boolean = withContext(Dispatchers.IO) {
        if (pngBytes.isEmpty()) return@withContext false
        val ctx = AppContextHolder.applicationContext ?: return@withContext false
        val appId =
            sourceApplication?.trim()?.takeIf(String::isNotEmpty)
                ?: providePlatformConfig().facebookAppId
                ?: return@withContext false
        val file = stageSharedCacheFile(ctx, pngBytes, "onvo-story-card.png") ?: return@withContext false
        val uri =
            runCatching {
                FileProvider.getUriForFile(ctx, "${ctx.packageName}.onvo.fileprovider", file)
            }.getOrNull() ?: return@withContext false

        val intent =
            Intent("com.instagram.share.ADD_TO_STORY").apply {
                setDataAndType(uri, "image/png")
                setPackage("com.instagram.android")
                putExtra("source_application", appId)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        runCatching {
            ctx.grantUriPermission("com.instagram.android", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override suspend fun sharePngToSnapchat(
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean = sharePngImage(pngBytes, fileName)

    override suspend fun sharePngImage(
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean = withContext(Dispatchers.IO) {
        if (pngBytes.isEmpty()) return@withContext false
        val ctx = AppContextHolder.applicationContext ?: return@withContext false
        val safe = fileName.ifBlank { "onvo-card.png" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val finalName = if (safe.endsWith(".png", ignoreCase = true)) safe else "$safe.png"
        val file = stageSharedCacheFile(ctx, pngBytes, finalName) ?: return@withContext false
        val uri =
            runCatching {
                FileProvider.getUriForFile(ctx, "${ctx.packageName}.onvo.fileprovider", file)
            }.getOrNull() ?: return@withContext false
        launchSendIntent(
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    }

    private fun stageSharedCacheFile(
        ctx: Context,
        bytes: ByteArray,
        fileName: String,
    ): File? = runCatching {
        val dir = File(ctx.cacheDir, "shared_images").apply { mkdirs() }
        File(dir, fileName).apply { writeBytes(bytes) }
    }.getOrNull()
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
                launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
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

class AndroidBiometricAuth : BiometricAuth {
    override suspend fun canAuthenticate(): Boolean = false // Wired via BiometricPrompt in Phase 5+

    override suspend fun authenticate(reason: String): BiometricResult = BiometricResult.NotAvailable
}

class AndroidDeepLinkHandler : DeepLinkHandler {
    override fun isEnabled(): Boolean = true
}

class AndroidInAppBrowser : InAppBrowser {
    override fun open(url: String): Boolean {
        val context = AppContextHolder.applicationContext ?: return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        return runCatching {
            val customTabs = CustomTabsIntent.Builder().build()
            customTabs.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            customTabs.launchUrl(context, uri)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            }.getOrDefault(false)
        }
    }
}

class AndroidTrackingPermission : TrackingPermission {
    override suspend fun requestIfNeeded(): TrackingStatus = TrackingStatus.NotApplicable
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

actual class InAppBrowserFactory {
    actual fun create(): InAppBrowser = AndroidInAppBrowser()
}

actual class TrackingPermissionFactory {
    actual fun create(): TrackingPermission = AndroidTrackingPermission()
}
