package me.onvo.presentation.feature.share

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Value key uniquely identifying a rendered share card output.
 *
 * Includes [hasAvatarBitmap], [hasGuestAvatarBitmap], and [localeCode] so cached
 * renders automatically invalidate once async avatars load or the user flips EN↔AR.
 */
data class ShareCardCacheKey(
    val templateId: String,
    val isProfile: Boolean,
    val displayName: String,
    val username: String,
    val verified: Boolean,
    val headline: String?,
    val question: String?,
    val avatarUrl: String?,
    val guestAvatarUrl: String?,
    val hasAvatarBitmap: Boolean,
    val hasGuestAvatarBitmap: Boolean,
    val localeCode: String,
)

/**
 * Bounded coroutine-safe LRU cache for off-main-thread share card renders (both preview
 * bitmaps and encoded 1080×1920 PNG byte arrays).
 *
 * Bounding [maxEntries] caps memory across rapid template switching without keeping
 * stale high-resolution cards resident.
 */
class ShareCardLruCache<V : Any>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val mutex = Mutex()
    private val entries = LinkedHashMap<ShareCardCacheKey, V>()

    suspend fun get(key: ShareCardCacheKey): V? =
        mutex.withLock {
            val value = entries.remove(key) ?: return@withLock null
            entries[key] = value
            value
        }

    suspend fun put(
        key: ShareCardCacheKey,
        value: V,
    ) {
        mutex.withLock {
            entries.remove(key)
            entries[key] = value
            while (entries.size > maxEntries) {
                val eldestKey = entries.keys.firstOrNull() ?: break
                entries.remove(eldestKey)
            }
        }
    }

    suspend fun clear() {
        mutex.withLock {
            entries.clear()
        }
    }

    suspend fun size(): Int = mutex.withLock { entries.size }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 12
    }
}
