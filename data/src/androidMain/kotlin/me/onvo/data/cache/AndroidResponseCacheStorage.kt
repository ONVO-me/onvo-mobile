package me.onvo.data.cache

import java.io.File
import me.onvo.platform.AppContextHolder

private const val CACHE_DIR_NAME = "onvo-response-cache"

actual fun platformResponseCacheStorage(): ResponseCacheStorage = AndroidResponseCacheStorage()

private class AndroidResponseCacheStorage : ResponseCacheStorage {
    private fun rootDir(): File {
        val base = AppContextHolder.peek()?.cacheDir ?: File(System.getProperty("java.io.tmpdir").orEmpty())
        return File(base, CACHE_DIR_NAME)
    }

    override fun write(
        scopeDir: String,
        fileName: String,
        bytes: ByteArray,
        nowMillis: Long,
    ) {
        runCatching {
            val dir = File(rootDir(), scopeDir)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, fileName)
            val tmp = File(dir, "$fileName.tmp")
            tmp.writeBytes(bytes)
            tmp.setLastModified(nowMillis)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                target.setLastModified(nowMillis)
                tmp.delete()
            }
        }
    }

    override fun read(
        scopeDir: String,
        fileName: String,
    ): CachedFileRecord? = runCatching {
        val file = File(File(rootDir(), scopeDir), fileName)
        if (!file.isFile) return null
        CachedFileRecord(
            bytes = file.readBytes(),
            modifiedAtMillis = file.lastModified(),
        )
    }.getOrNull()

    override fun listAll(): List<CachedFileMeta> = runCatching {
        val root = rootDir()
        if (!root.exists()) return emptyList()
        val result = mutableListOf<CachedFileMeta>()
        root.listFiles()?.forEach { scope ->
            if (scope.isDirectory) {
                scope.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.endsWith(".json")) {
                        result +=
                            CachedFileMeta(
                                scopeDir = scope.name,
                                fileName = file.name,
                                sizeBytes = file.length(),
                                modifiedAtMillis = file.lastModified(),
                            )
                    }
                }
            }
        }
        result
    }.getOrDefault(emptyList())

    override fun delete(
        scopeDir: String,
        fileName: String,
    ) {
        runCatching { File(File(rootDir(), scopeDir), fileName).delete() }
    }

    override fun clearAll() {
        runCatching { rootDir().deleteRecursively() }
    }
}
