package me.onvo.platform.media

import android.Manifest
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

internal actual fun createMediaExporter(): MediaExporter = AndroidMediaExporter(AppContextHolder.require())

internal class AndroidMediaExporter(
    private val context: Context,
) : MediaExporter {
    override suspend fun saveToGallery(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): SaveResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !mayWrite()) return SaveResult.Denied
        return withContext(Dispatchers.IO) {
            try {
                insert(bytes, safeFileName(name, mimeType), mimeType)
            } catch (_: IOException) {
                SaveResult.Failed
            } catch (_: SecurityException) {
                SaveResult.Denied
            } catch (_: IllegalArgumentException) {
                SaveResult.Failed
            } catch (_: IllegalStateException) {
                SaveResult.Failed
            }
        }
    }

    private fun insert(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): SaveResult {
        val resolver = context.contentResolver
        val isVideo = mimeType.startsWith("video/")
        val hasFolders = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (hasFolders) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/$ALBUM")
                    // Other apps see it only when it is complete.
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                } else {
                    @Suppress("DEPRECATION")
                    val album = File(Environment.getExternalStoragePublicDirectory(folder), ALBUM).apply { mkdirs() }
                    @Suppress("DEPRECATION")
                    put(MediaStore.MediaColumns.DATA, File(album, "${UUID.randomUUID().toString().take(8)}-$name").absolutePath)
                }
            }
        val gallery = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val entry = resolver.insert(gallery, values) ?: return SaveResult.Failed
        try {
            val out = resolver.openOutputStream(entry) ?: throw IOException("The gallery gave no file")
            out.use { it.write(bytes) }
        } catch (error: IOException) {
            resolver.delete(entry, null, null)
            throw error
        }
        if (hasFolders) {
            resolver.update(entry, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
        return SaveResult.Saved
    }

    override suspend fun share(
        bytes: ByteArray,
        name: String,
        mimeType: String,
        text: String?,
    ): Boolean {
        val uri =
            withContext(Dispatchers.IO) {
                try {
                    // A folder of its own keeps the name of the file nice and two shares apart.
                    val folder = File(context.cacheDir, "${OnvoFileProvider.SHARED}/${UUID.randomUUID()}").apply { mkdirs() }
                    val file = File(folder, safeFileName(name, mimeType))
                    file.writeBytes(bytes)
                    OnvoFileProvider.uriFor(context, file)
                } catch (_: IOException) {
                    null
                }
            } ?: return false
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                if (text != null) putExtra(Intent.EXTRA_TEXT, text)
                // The clip gives the preview in the share sheet the right to read the file.
                clipData = ClipData.newUri(context.contentResolver, null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        return withContext(Dispatchers.Main) { open(Intent.createChooser(send, null)) }
    }

    override fun openAppSettings() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }

    private fun open(intent: Intent): Boolean {
        val activity = AndroidActivityHolder.current()
        if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            (activity ?: context).startActivity(intent)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            false
        }
    }

    /** Asks for the permission that systems before Android 10 want. */
    private suspend fun mayWrite(): Boolean = withContext(Dispatchers.Main.immediate) {
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) return@withContext true
        val activity = AndroidActivityHolder.current() as? ComponentActivity ?: return@withContext false
        suspendCancellableCoroutine { waiting ->
            var launcher: ActivityResultLauncher<String>? = null
            launcher =
                activity.activityResultRegistry.register("onvo-gallery-${UUID.randomUUID()}", RequestPermission()) { isGranted ->
                    launcher?.unregister()
                    if (waiting.isActive) waiting.resume(isGranted)
                }
            waiting.invokeOnCancellation { launcher.unregister() }
            launcher.launch(permission)
        }
    }

    private companion object {
        const val ALBUM = "ONVO"
    }
}
