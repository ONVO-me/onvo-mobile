package me.onvo.ui.feature.share

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import coil3.Image as CoilImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.platform.system.GallerySaver
import me.onvo.platform.system.ShareSheet as PlatformShareSheet
import me.onvo.presentation.feature.share.ShareCardCacheKey
import me.onvo.presentation.feature.share.ShareCardLruCache
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.trNow

/**
 * Encodes an [ImageBitmap] to PNG bytes.
 * - Android: `Bitmap.compress(PNG, 100)`
 * - iOS / Desktop: Skia `Image.makeFromBitmap(asSkiaBitmap()).encodeToData(PNG)`
 */
internal expect fun ImageBitmap.encodeToPngBytes(): ByteArray?

/**
 * Converts a decoded Coil [CoilImage] into a Compose [ImageBitmap] using the platform
 * backing bitmap (Android `Bitmap` or Skia `Bitmap`).
 */
internal expect fun CoilImage.toComposeImageBitmap(): ImageBitmap?

/** Cached offscreen render product: full 1080×1920 [bitmap] + encoded [pngBytes]. */
@Immutable
data class RenderedShareCard(
    val bitmap: ImageBitmap,
    val pngBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedShareCard) return false
        return bitmap == other.bitmap && pngBytes.contentEquals(other.pngBytes)
    }

    override fun hashCode(): Int = 31 * bitmap.hashCode() + pngBytes.contentHashCode()
}

/**
 * Process-scoped bounded LRU cache of rendered share cards (12 entries max) so switching
 * back to a previously viewed template is instant without re-rasterizing or re-encoding.
 */
object ShareCardRenderCache {
    private val cache = ShareCardLruCache<RenderedShareCard>(
        maxEntries = ShareCardLruCache.DEFAULT_MAX_ENTRIES,
    )

    suspend fun get(key: ShareCardCacheKey): RenderedShareCard? = cache.get(key)

    suspend fun put(
        key: ShareCardCacheKey,
        value: RenderedShareCard,
    ) {
        cache.put(key, value)
    }

    suspend fun clear() {
        cache.clear()
    }
}

/**
 * Offscreen 360×640 dp @ 3× (`1080×1920 px`) share-card rasterizer with off-main-thread
 * PNG encoding (`Dispatchers.Default`) and LRU caching via [ShareCardRenderCache].
 *
 * The offscreen capture node is mounted only on cache miss and records directly into a
 * Compose `GraphicsLayer` without painting onto the visible screen canvas.
 */
@Composable
fun rememberRenderedShareCard(
    template: ShareCardTemplate,
    data: ShareCardData,
): RenderedShareCard? {
    val locale = LocalAppLocale.current
    val cacheKey = remember(template, data, locale.code) {
        data.toCacheKey(template = template, localeCode = locale.code)
    }
    var rendered by remember(cacheKey) { mutableStateOf<RenderedShareCard?>(null) }
    var needsCapture by remember(cacheKey) { mutableStateOf(false) }
    val graphicsLayer = rememberGraphicsLayer()

    LaunchedEffect(cacheKey) {
        val cached = ShareCardRenderCache.get(cacheKey)
        if (cached != null) {
            rendered = cached
            needsCapture = false
            return@LaunchedEffect
        }
        needsCapture = true
        // Allow two frame boundaries for layout + GraphicsLayer.record to flush.
        withFrameNanos { }
        withFrameNanos { }
        val bitmap = try {
            graphicsLayer.toImageBitmap()
        } catch (_: Throwable) {
            null
        }
        needsCapture = false
        if (bitmap == null) return@LaunchedEffect
        val pngBytes = withContext(Dispatchers.Default) {
            bitmap.encodeToPngBytes()
        } ?: return@LaunchedEffect
        val result = RenderedShareCard(bitmap = bitmap, pngBytes = pngBytes)
        ShareCardRenderCache.put(cacheKey, result)
        rendered = result
    }

    if (needsCapture) {
        OffscreenShareCardCapture(
            template = template,
            data = data,
            graphicsLayer = graphicsLayer,
        )
    }

    return rendered
}

/**
 * Measures [ShareCardView] at exact `1080×1920 px` under `Density(3f, fontScale = 1f)`
 * (= `360×640 dp`), records into [graphicsLayer], and reports zero layout footprint on
 * screen without emitting to the parent canvas.
 */
@Composable
private fun OffscreenShareCardCapture(
    template: ShareCardTemplate,
    data: ShareCardData,
    graphicsLayer: GraphicsLayer,
) {
    CompositionLocalProvider(
        LocalDensity provides Density(density = SHARE_CARD_EXPORT_SCALE, fontScale = 1f),
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val placeable = measurable.measure(
                        Constraints.fixed(
                            width = SHARE_CARD_EXPORT_WIDTH_PX,
                            height = SHARE_CARD_EXPORT_HEIGHT_PX,
                        ),
                    )
                    layout(0, 0) {
                        placeable.place(0, 0)
                    }
                }
                .drawWithContent {
                    graphicsLayer.record(
                        density = this,
                        layoutDirection = layoutDirection,
                        size = IntSize(SHARE_CARD_EXPORT_WIDTH_PX, SHARE_CARD_EXPORT_HEIGHT_PX),
                    ) {
                        this@drawWithContent.drawContent()
                    }
                },
        ) {
            ShareCardView(template = template, data = data)
        }
    }
}

/**
 * Loads an avatar URL through Coil's shared memory+disk cache on `Dispatchers.Default`,
 * fixing the iOS bug where `ShareSheet` bypassed image caches via `URLSession.shared`.
 */
internal suspend fun loadCachedCardAvatar(
    rawUrl: String?,
    platformContext: PlatformContext,
): ImageBitmap? {
    val resolved = resolveShareAssetUrl(rawUrl) ?: return null
    return withContext(Dispatchers.Default) {
        try {
            val request = ImageRequest.Builder(platformContext)
                .data(resolved)
                .build()
            val result = SingletonImageLoader.get(platformContext).execute(request)
            (result as? SuccessResult)?.image?.toComposeImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }
}

internal fun resolveShareAssetUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    val slash = if (trimmed.startsWith("/")) "" else "/"
    return "$WEB_BASE_URL$slash$trimmed"
}

/**
 * Cross-platform delivery facade delegating to `:platform`'s [PlatformShareSheet] and
 * [GallerySaver] contracts (Instagram Stories pasteboard/intent, Snapchat fallback,
 * Photos save, and system image share).
 */
internal object ShareCardDelivery {
    suspend fun toInstagramStory(
        shareSheet: PlatformShareSheet,
        pngBytes: ByteArray,
    ): Boolean {
        val launched =
            shareSheet.isInstagramStoriesAvailable &&
                shareSheet.sharePngToInstagramStory(pngBytes = pngBytes)
        if (!launched) {
            ToastCenter.error(trNow("share.notInstalled", "app" to "Instagram"))
        }
        return launched
    }

    suspend fun toSnapchat(
        shareSheet: PlatformShareSheet,
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean {
        if (shareSheet.sharePngToSnapchat(pngBytes = pngBytes, fileName = fileName)) {
            return true
        }
        return shareSheet.sharePngImage(pngBytes = pngBytes, fileName = fileName)
    }

    suspend fun toSystemImageShare(
        shareSheet: PlatformShareSheet,
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean = shareSheet.sharePngImage(pngBytes = pngBytes, fileName = fileName)

    suspend fun saveToPhotos(
        gallerySaver: GallerySaver,
        pngBytes: ByteArray,
        fileName: String,
    ): Boolean {
        val savedPath = withContext(Dispatchers.Default) {
            gallerySaver.savePng(bytes = pngBytes, fileName = fileName)
        }
        return if (savedPath != null) {
            ToastCenter.success(trNow("share.savedImage"))
            true
        } else {
            ToastCenter.error(trNow("common.error"))
            false
        }
    }
}

private const val WEB_BASE_URL: String = "https://onvo.me"
