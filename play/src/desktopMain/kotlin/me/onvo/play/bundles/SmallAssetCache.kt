package me.onvo.play.bundles

/**
 * Bounded, thread-safe in-memory LRU cache for small, frequently requested game bundle assets
 * (scripts, shaders, JSON metadata, CSS, small sprites/icons). Avoids repeated disk seeks and
 * 64 KB stream buffer allocations when WebView reloads or re-requests hot files.
 */
class SmallAssetCache(
    val maxEntryBytes: Int = DEFAULT_MAX_ENTRY_BYTES,
    val maxTotalBytes: Int = DEFAULT_MAX_TOTAL_BYTES,
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, ByteArray>(32, 0.75f, true)
    private var totalBytes = 0

    val cachedBytes: Int
        get() = synchronized(lock) { totalBytes }

    val size: Int
        get() = synchronized(lock) { entries.size }

    fun get(key: String): ByteArray? = synchronized(lock) { entries[key] }

    /**
     * Stores [bytes] under [key] if within [maxEntryBytes] and [maxTotalBytes], evicting the
     * least-recently-used entries until the cache stays within budget.
     */
    fun put(
        key: String,
        bytes: ByteArray,
    ): Boolean {
        if (bytes.isEmpty() || bytes.size > maxEntryBytes || bytes.size > maxTotalBytes) return false
        synchronized(lock) {
            entries.remove(key)?.let { totalBytes -= it.size }
            while (totalBytes + bytes.size > maxTotalBytes && entries.isNotEmpty()) {
                val eldest = entries.entries.iterator().next()
                totalBytes -= eldest.value.size
                entries.remove(eldest.key)
            }
            entries[key] = bytes
            totalBytes += bytes.size
            return true
        }
    }

    /** Returns the cached bytes for [key] or loads them once via [loader] if [expectedSize] fits. */
    inline fun getOrLoad(
        key: String,
        expectedSize: Long,
        loader: () -> ByteArray,
    ): ByteArray? {
        if (expectedSize <= 0L || expectedSize > maxEntryBytes.toLong()) return null
        get(key)?.let { return it }
        val loaded = loader()
        put(key, loaded)
        return loaded
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        totalBytes = 0
    }

    companion object {
        const val DEFAULT_MAX_ENTRY_BYTES = 512 * 1024
        const val DEFAULT_MAX_TOTAL_BYTES = 8 * 1024 * 1024
    }
}
