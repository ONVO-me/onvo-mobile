package me.onvo.platform.share

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Gives other apps the pictures in one folder of the cache and nothing else. */
class SharedFiles : FileProvider() {
    companion object {
        private const val FOLDER = "shared"
        private const val KEPT_MILLIS = 24 * 60 * 60 * 1000L

        /** Another app may read the picture long after ONVO is gone, so old ones go with the next share. */
        fun put(
            context: Context,
            png: ByteArray,
        ): Uri {
            val folder = File(context.cacheDir, FOLDER)
            folder.mkdirs()
            val oldest = System.currentTimeMillis() - KEPT_MILLIS
            folder.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
            val file = File(folder, "onvo-${UUID.randomUUID()}.png")
            file.writeBytes(png)
            return getUriForFile(context, "${context.packageName}.shared", file)
        }
    }
}
