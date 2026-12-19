package me.onvo.data.cache

/** Metadata describing one file persisted in [ResponseCacheStorage]. */
data class CachedFileMeta(
    val scopeDir: String,
    val fileName: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
)

/** Read result pairing raw cached bytes with their last-modified timestamp. */
data class CachedFileRecord(
    val bytes: ByteArray,
    val modifiedAtMillis: Long,
)

/**
 * Disk storage backend for [ResponseCache].
 *
 * Files are organized as `<root>/<scopeDir>/<fileName>` (matching iOS
 * `Caches/onvo-response-cache/<sha256(scope)>/<sha256(key)>.json`).
 */
interface ResponseCacheStorage {
    fun write(
        scopeDir: String,
        fileName: String,
        bytes: ByteArray,
        nowMillis: Long,
    )

    fun read(
        scopeDir: String,
        fileName: String,
    ): CachedFileRecord?

    fun listAll(): List<CachedFileMeta>

    fun delete(
        scopeDir: String,
        fileName: String,
    )

    fun clearAll()
}

/** Platform disk storage rooted in the OS caches directory (`onvo-response-cache`). */
expect fun platformResponseCacheStorage(): ResponseCacheStorage
