@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.data.cache

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.posix.memcpy

private const val CACHE_DIR_NAME = "onvo-response-cache"

actual fun platformResponseCacheStorage(): ResponseCacheStorage = IosResponseCacheStorage()

private class IosResponseCacheStorage : ResponseCacheStorage {
    private val fm: NSFileManager
        get() = NSFileManager.defaultManager

    private fun rootPath(): String {
        val caches =
            (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String)
                ?: NSTemporaryDirectory()
        return caches.trimEnd('/') + "/" + CACHE_DIR_NAME
    }

    override fun write(
        scopeDir: String,
        fileName: String,
        bytes: ByteArray,
        nowMillis: Long,
    ) {
        runCatching {
            val dir = "${rootPath()}/$scopeDir"
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            val path = "$dir/$fileName"
            val data =
                if (bytes.isEmpty()) {
                    NSData()
                } else {
                    bytes.usePinned { pinned ->
                        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
                    }
                }
            data.writeToFile(path, atomically = true)
        }
    }

    override fun read(
        scopeDir: String,
        fileName: String,
    ): CachedFileRecord? = runCatching {
        val path = "${rootPath()}/$scopeDir/$fileName"
        if (!fm.fileExistsAtPath(path)) return null
        val attrs = fm.attributesOfItemAtPath(path, error = null) ?: return null
        val modDate = attrs[NSFileModificationDate] as? NSDate ?: return null
        val modMillis = (modDate.timeIntervalSince1970 * 1000.0).toLong()
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        val length = data.length.toInt()
        val out = ByteArray(length)
        if (length > 0) {
            out.usePinned { pinned ->
                memcpy(pinned.addressOf(0), data.bytes, data.length)
            }
        }
        CachedFileRecord(bytes = out, modifiedAtMillis = modMillis)
    }.getOrNull()

    override fun listAll(): List<CachedFileMeta> = runCatching {
        val root = rootPath()
        val scopes = fm.contentsOfDirectoryAtPath(root, error = null) ?: return emptyList()
        val result = mutableListOf<CachedFileMeta>()
        for (scopeAny in scopes) {
            val scopeName = scopeAny as? String ?: continue
            val scopePath = "$root/$scopeName"
            val files = fm.contentsOfDirectoryAtPath(scopePath, error = null) ?: continue
            for (fileAny in files) {
                val fileName = fileAny as? String ?: continue
                if (!fileName.endsWith(".json")) continue
                val filePath = "$scopePath/$fileName"
                val attrs = fm.attributesOfItemAtPath(filePath, error = null) ?: continue
                val size = (attrs[NSFileSize] as? NSNumber)?.longValue ?: 0L
                val modDate = attrs[NSFileModificationDate] as? NSDate
                val modMillis = modDate?.let { (it.timeIntervalSince1970 * 1000.0).toLong() } ?: 0L
                result +=
                    CachedFileMeta(
                        scopeDir = scopeName,
                        fileName = fileName,
                        sizeBytes = size,
                        modifiedAtMillis = modMillis,
                    )
            }
        }
        result
    }.getOrDefault(emptyList())

    override fun delete(
        scopeDir: String,
        fileName: String,
    ) {
        runCatching { fm.removeItemAtPath("${rootPath()}/$scopeDir/$fileName", error = null) }
    }

    override fun clearAll() {
        runCatching { fm.removeItemAtPath(rootPath(), error = null) }
    }
}
