package me.onvo.platform.share

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import co.touchlab.kermit.Logger
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

actual fun shareLauncher(): ShareLauncher = AndroidShareLauncher()

internal class AndroidShareLauncher : ShareLauncher {
    private val context: Context? get() = AppContextHolder.applicationContext

    override suspend fun share(
        text: String,
        title: String?,
        picture: ByteArray?,
    ): Boolean {
        val context = context ?: return false
        val preview = picture?.let { store(context, it) }
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                title?.let {
                    putExtra(Intent.EXTRA_TITLE, it)
                    putExtra(Intent.EXTRA_SUBJECT, it)
                }
                preview?.let { grant(it) }
            }
        return choose(send)
    }

    override suspend fun sharePicture(
        png: ByteArray,
        title: String?,
    ): Boolean {
        val context = context ?: return false
        val file = store(context, png) ?: return false
        val send = pictureIntent(file).apply { title?.let { putExtra(Intent.EXTRA_TITLE, it) } }
        return choose(send)
    }

    override fun has(app: ShareApp): Boolean {
        val packages = context?.packageManager ?: return false
        return packages.getLaunchIntentForPackage(app.packageName) != null
    }

    override suspend fun sendPicture(
        png: ByteArray,
        app: ShareApp,
    ): Boolean {
        val context = context ?: return false
        if (!has(app)) return false
        val file = store(context, png) ?: return false
        val send = pictureIntent(file).setPackage(app.packageName)
        // Instagram takes a picture in several places. The one for stories comes first.
        val places = context.packageManager.queryIntentActivities(send, 0).mapNotNull { it.activityInfo?.name }
        places.firstOrNull { it.contains("story", ignoreCase = true) }?.let { send.setClassName(app.packageName, it) }
        return start(send) || start(pictureIntent(file).setPackage(app.packageName))
    }

    override suspend fun savePicture(
        png: ByteArray,
        name: String,
    ): SaveResult {
        val context = context ?: return SaveResult.Failed
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !mayWrite(context)) return SaveResult.Denied
        return withContext(Dispatchers.IO) { if (insert(context, png, name)) SaveResult.Saved else SaveResult.Failed }
    }

    private fun insert(
        context: Context,
        png: ByteArray,
        name: String,
    ): Boolean {
        val isScoped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, PNG)
                if (isScoped) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ONVO")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
        val photos = context.contentResolver
        val row =
            try {
                photos.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            } catch (error: SecurityException) {
                Logger.w(error) { "The photos refused a new picture" }
                null
            } ?: return false
        return try {
            photos.openOutputStream(row)?.use { it.write(png) } ?: throw IOException("No stream")
            if (isScoped) photos.update(row, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (error: IOException) {
            Logger.w(error) { "The picture was not saved" }
            photos.delete(row, null, null)
            false
        }
    }

    private suspend fun mayWrite(context: Context): Boolean {
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return true
        val activity = AndroidActivityHolder.current() as? ComponentActivity ?: return false
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { waiting ->
                var asked: ActivityResultLauncher<String>? = null
                val request =
                    activity.activityResultRegistry.register("save_picture_${SystemClock.elapsedRealtimeNanos()}", RequestPermission()) {
                        asked?.unregister()
                        if (waiting.isActive) waiting.resume(it)
                    }
                asked = request
                waiting.invokeOnCancellation { activity.runOnUiThread { request.unregister() } }
                request.launch(permission)
            }
        }
    }

    private suspend fun store(
        context: Context,
        png: ByteArray,
    ): Uri? = withContext(Dispatchers.IO) {
        try {
            SharedFiles.put(context, png)
        } catch (error: IOException) {
            Logger.w(error) { "No room for the picture to share" }
            null
        }
    }

    private fun pictureIntent(file: Uri) = Intent(Intent.ACTION_SEND).apply {
        type = PNG
        putExtra(Intent.EXTRA_STREAM, file)
        grant(file)
    }

    private fun Intent.grant(file: Uri) {
        clipData = ClipData.newRawUri(null, file)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun choose(send: Intent): Boolean = start(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

    private fun start(intent: Intent): Boolean {
        val from = AndroidActivityHolder.current() ?: context ?: return false
        if (from === context) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            from.startActivity(intent)
            true
        } catch (error: ActivityNotFoundException) {
            Logger.i(error) { "No app takes this share" }
            false
        } catch (error: SecurityException) {
            Logger.w(error) { "The app does not take shares from outside" }
            false
        }
    }

    private val ShareApp.packageName: String
        get() =
            when (this) {
                ShareApp.Instagram -> "com.instagram.android"
                ShareApp.Snapchat -> "com.snapchat.android"
            }

    private companion object {
        const val PNG = "image/png"
    }
}
