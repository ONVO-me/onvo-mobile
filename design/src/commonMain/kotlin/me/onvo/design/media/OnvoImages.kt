package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import coil3.svg.SvgDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

/** The one loader for all pictures of the app: memory first, then disk, then the network. */
object OnvoImages {
    internal val failures = ImageFailures()

    /** Makes the loader of the app the default one of Coil. Call it once when the app starts. */
    fun install() {
        SingletonImageLoader.setSafe { create(it) }
    }

    /** Pre-warms the image loader and its disk cache on a background thread during app startup. */
    fun warmUp(context: PlatformContext) {
        val loaded = loader(context)
        loaded.diskCache
    }

    internal fun loader(context: PlatformContext): ImageLoader {
        // A no-op when `install` or a test was first.
        SingletonImageLoader.setSafe { create(it) }
        return SingletonImageLoader.get(context)
    }

    fun create(context: PlatformContext): ImageLoader = ImageLoader
        .Builder(context)
        .configurePlatform()
        .components {
            add(RenditionInterceptor(failures))
            add(SvgDecoder.Factory())
            addPlatformComponents()
        }.memoryCache { MemoryCache.Builder().configureMemoryCache(context).build() }
        .apply {
            imageCacheFolder(context)?.let { folder ->
                diskCache {
                    DiskCache
                        .Builder()
                        .directory(folder.toPath())
                        .maxSizeBytes(DISK_BYTES)
                        .build()
                }
            }
        }.build()

    /**
     * Loads pictures that are about to appear, a few at a time, so that the ones on screen keep most
     * of the connection. Ends early when the caller is cancelled.
     */
    suspend fun prefetch(
        context: PlatformContext,
        urls: List<String?>,
        width: Int,
        height: Int,
        fits: Boolean = false,
    ) {
        val loader = loader(context)
        for (some in urls.mapNotNull { MediaUrl.resolve(it) }.distinct().chunked(PREFETCH_AT_ONCE)) {
            coroutineScope {
                some
                    .map { url ->
                        async {
                            loader.execute(
                                imageRequest(context, url).size(width, height).scale(if (fits) Scale.FIT else Scale.FILL).build(),
                            )
                        }
                    }.awaitAll()
            }
        }
    }

    /** Frees decoded pictures, for the system's low memory call. */
    fun trimMemory(context: PlatformContext) {
        loader(context).memoryCache?.clear()
        schedulePlatformMemoryReclaim()
    }

    /**
     * Trims oldest off-screen decoded bitmaps once the cache exceeds [triggerFraction] of its cap,
     * preserving the hottest [keepFraction] so visible viewport pictures never flicker on tab hops.
     */
    fun trimStale(
        context: PlatformContext,
        triggerFraction: Double = 0.60,
        keepFraction: Double = 0.45,
    ) {
        val cache = loader(context).memoryCache ?: return
        val maxBytes = cache.maxSize
        if (maxBytes <= 0L) return
        val triggerBytes = (maxBytes * triggerFraction).toLong()
        if (cache.size <= triggerBytes) return
        val targetBytes = (maxBytes * keepFraction).toLong()
        for (key in cache.keys.toList()) {
            if (cache.size <= targetBytes) break
            cache.remove(key)
        }
        schedulePlatformMemoryReclaim()
    }

    /**
     * The end of a login. Whose faces, chats and stories somebody saw is nobody's business after they
     * left, so the next person loads everything again.
     */
    suspend fun forgetAll(context: PlatformContext) {
        val loader = loader(context)
        loader.memoryCache?.clear()
        failures.forgetAll()
        withContext(Dispatchers.IO) { loader.diskCache?.clear() }
        schedulePlatformMemoryReclaim()
    }

    private const val DISK_BYTES = 160L * 1024 * 1024
    private const val PREFETCH_AT_ONCE = 3
}

/**
 * Prepares the pictures of the next page or card while this is on screen.
 *
 * @param size the size at which they will appear.
 */
@Composable
fun PrefetchImages(
    urls: List<String?>,
    size: DpSize,
) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val latest by rememberUpdatedState(urls)
    LaunchedEffect(context, size, density) {
        val pixels = with(density) { size.width.roundToPx() to size.height.roundToPx() }
        snapshotFlow { latest }.collectLatest { OnvoImages.prefetch(context, it, pixels.first, pixels.second) }
    }
}

/** Returns a suspending prefetcher bound to the current platform context & density for list-level prefetching. */
@Composable
fun rememberImagePrefetcher(size: DpSize): suspend (List<String?>) -> Unit {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val widthPx = with(density) { size.width.roundToPx() }
    val heightPx = with(density) { size.height.roundToPx() }
    return androidx.compose.runtime.remember(context, widthPx, heightPx) {
        { urls -> OnvoImages.prefetch(context, urls, widthPx, heightPx) }
    }
}

/**
 * Releases decoded bitmaps from the in-memory Coil cache whenever [trigger] transitions to `true`
 * (e.g. entering settled full-screen gameplay) to give GPU/WebView maximum RAM headroom. Pictures
 * restore smoothly from the on-disk cache once the user returns to the app shell.
 */
@Composable
fun TrimImageMemoryOn(trigger: Boolean) {
    val context = LocalPlatformContext.current
    LaunchedEffect(trigger, context) {
        if (trigger) OnvoImages.trimMemory(context)
    }
}

/**
 * Gently evicts stale off-screen decoded bitmaps after [settleMillis] of navigation inactivity
 * (e.g. after switching tabs or popping a heavy screen) while keeping visible viewport bitmaps hot.
 */
@Composable
fun ReclaimImageMemoryOnSettle(
    key: Any?,
    settleMillis: Long = 3_500L,
) {
    val context = LocalPlatformContext.current
    LaunchedEffect(key, context) {
        delay(settleMillis)
        OnvoImages.trimStale(context)
    }
}

internal fun imageRequest(
    context: PlatformContext,
    url: String,
): ImageRequest.Builder = ImageRequest
    .Builder(context)
    .data(url)
    .precision(Precision.INEXACT)
    .placeholderMemoryCacheKey(OnvoImages.loader(context).cachedKey(url))

/** The largest size of a picture that is in memory. It is there in the first frame, so nothing blinks. */
private fun ImageLoader.cachedKey(url: String): MemoryCache.Key? {
    val cache = memoryCache ?: return null
    return MediaUrl.renditions(url).map { MemoryCache.Key(cacheName(it)) }.firstOrNull { cache[it] != null }
}

/** Inline pictures are long, and a key of a megabyte helps nobody. */
private fun cacheName(url: String): String = if (isInline(url)) "inline:${url.length}:${url.hashCode()}" else url

private fun isInline(url: String): Boolean = url.startsWith("data:", ignoreCase = true)

/**
 * Asks the CDN for the stored size that fits the view, and falls back to the address from the API,
 * which always exists. Addresses that failed a moment ago are not requested again.
 */
private class RenditionInterceptor(
    private val failures: ImageFailures,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val rendition = MediaUrl.rendition(url, chain.size.toTarget(chain.request.scale))
        if (rendition != url) {
            val result = load(chain, rendition)
            if (result is SuccessResult) return result
        }
        return load(chain, url)
    }

    private suspend fun load(
        chain: Interceptor.Chain,
        url: String,
    ): ImageResult {
        if (failures.isResting(url)) return ErrorResult(null, chain.request, RestingException())
        val request =
            chain.request
                .newBuilder()
                .data(url)
                .memoryCacheKey(cacheName(url))
                .build()
        val result =
            try {
                chain.withRequest(request).proceed()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ErrorResult(null, request, error)
            }
        when (result) {
            is SuccessResult -> failures.forget(url)
            is ErrorResult -> failures.record(result.throwable.kind(), url)
        }
        return result
    }

    private fun Size.toTarget(scale: Scale): ImageTarget {
        fun Dimension.pixels() = (this as? Dimension.Pixels)?.px
        val width = width.pixels() ?: height.pixels() ?: return ImageTarget.Detail
        return ImageTarget(width, height.pixels() ?: width, fills = scale == Scale.FILL)
    }
}

/** The address failed a moment ago. */
private class RestingException : Exception("This picture failed a moment ago")

private fun Throwable.kind(): ImageFailure = when (this) {
    is RestingException, is CancellationException -> ImageFailure.Neutral
    else ->
        httpStatus(this)?.let { if (it == 408 || it == 429 || it >= 500) ImageFailure.Passing else ImageFailure.Lasting }
            ?: if (isConnectionProblem(this)) ImageFailure.Passing else ImageFailure.Lasting
}

/** The status when the server answered, but not with a picture. */
internal expect fun httpStatus(error: Throwable): Int?

/** True when the bytes never arrived. */
internal expect fun isConnectionProblem(error: Throwable): Boolean

/** Network, and moving pictures where the system can play them. */
internal expect fun ComponentRegistry.Builder.addPlatformComponents()

/** Platform-specific decoder/bitmap defaults (e.g. RGB_565 for opaque images on Android). */
internal expect fun ImageLoader.Builder.configurePlatform(): ImageLoader.Builder

/** Platform-specific in-memory decoded bitmap cap matching native memory budgets. */
internal expect fun MemoryCache.Builder.configureMemoryCache(context: PlatformContext): MemoryCache.Builder

/** Conservatively hints the platform runtime to reclaim unreferenced native memory after trimming. */
internal expect fun schedulePlatformMemoryReclaim()

internal expect fun imageCacheFolder(context: PlatformContext): String?

/** Shows only the first frame of a moving picture, for people who turned motion off. */
internal expect fun ImageRequest.Builder.still(): ImageRequest.Builder

/** Pixels that can be read and drawn. The picture must have been loaded without hardware memory. */
internal expect fun coil3.Image.toPixels(): ImageBitmap?

internal expect fun ImageRequest.Builder.readable(): ImageRequest.Builder
