package me.onvo.platform.share

import co.touchlab.kermit.Logger
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual fun shareLauncher(): ShareLauncher = DesktopShareLauncher()

/** A desktop has no share sheet. Texts go to the clipboard and pictures into the downloads. */
internal class DesktopShareLauncher : ShareLauncher {
    override suspend fun share(
        text: String,
        title: String?,
        picture: ByteArray?,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            true
        } catch (error: HeadlessException) {
            Logger.i(error) { "No clipboard" }
            false
        }
    }

    override suspend fun sharePicture(
        png: ByteArray,
        title: String?,
    ): Boolean = savePicture(png, "onvo-${System.currentTimeMillis()}") == SaveResult.Saved

    override fun has(app: ShareApp): Boolean = false

    override suspend fun sendPicture(
        png: ByteArray,
        app: ShareApp,
    ): Boolean = false

    override suspend fun savePicture(
        png: ByteArray,
        name: String,
    ): SaveResult = withContext(Dispatchers.IO) {
        try {
            File(System.getProperty("user.home"), "Downloads").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
            SaveResult.Saved
        } catch (error: IOException) {
            Logger.w(error) { "The picture was not saved" }
            SaveResult.Failed
        }
    }
}
