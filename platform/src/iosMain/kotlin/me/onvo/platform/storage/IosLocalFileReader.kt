@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.storage

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.posix.memcpy

/** Upper safety bound for local file reads (24 MiB) so oversized media never OOMs the process. */
private const val MAX_LOCAL_FILE_BYTES: Long = 24L * 1024L * 1024L

actual class LocalFileReader {
    actual suspend fun readBytes(localUri: String): ByteArray? = withContext(Dispatchers.IO) {
        val url =
            if (localUri.startsWith("file://")) {
                NSURL.URLWithString(localUri)
            } else {
                NSURL.fileURLWithPath(localUri)
            } ?: return@withContext null
        val data: NSData = NSData.dataWithContentsOfURL(url) ?: return@withContext null
        if (data.length.toLong() > MAX_LOCAL_FILE_BYTES) return@withContext null
        val length = data.length.toInt()
        if (length == 0) return@withContext ByteArray(0)
        val bytes = ByteArray(length)
        bytes.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, data.length)
        }
        bytes
    }
}
