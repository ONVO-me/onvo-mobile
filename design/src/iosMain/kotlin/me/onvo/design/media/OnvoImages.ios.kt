@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlinx.coroutines.ExperimentalCoroutinesApi::class,
)

package me.onvo.design.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.toBitmap
import kotlin.native.runtime.GC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import me.onvo.platform.http.SharedIosHttp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

private const val MEGABYTE = 1024L * 1024L
private const val IOS_MIN_CACHE_BYTES = 48L * MEGABYTE
private const val IOS_MAX_CACHE_BYTES = 128L * MEGABYTE

/**
 * Bounded Coil worker pools on iOS matching `SharedIosHttp.coilClient` (`6` HTTP/2 connections/host)
 * so heavy screens (e.g. Games Store mounting 20+ cards) cannot fan out across Kotlin/Native's
 * 64-thread `Dispatchers.IO` pool and spawn permanent idle OS pthreads.
 */
private val iosFetchDispatcher = Dispatchers.IO.limitedParallelism(6)
private val iosDecodeDispatcher = Dispatchers.Default.limitedParallelism(2)

internal actual fun httpStatus(error: Throwable): Int? = (error as? HttpException)?.response?.code

internal actual fun isConnectionProblem(error: Throwable): Boolean =
    error !is HttpException && error.message?.contains("offline", ignoreCase = true) == true

internal actual fun ComponentRegistry.Builder.addPlatformComponents() {
    add(KtorNetworkFetcherFactory(httpClient = { SharedIosHttp.coilClient }))
}

internal actual fun ImageLoader.Builder.configurePlatform(): ImageLoader.Builder =
    fetcherCoroutineContext(iosFetchDispatcher).decoderCoroutineContext(iosDecodeDispatcher)

/**
 * Matches native Swift `ImageCache.swift` (`physicalMemory / 40`), clamped to `48..128 MB`,
 * preventing Coil's default `maxSizePercent(0.20)` from retaining 300+ MB of decoded Skia bitmaps.
 */
internal actual fun MemoryCache.Builder.configureMemoryCache(context: PlatformContext): MemoryCache.Builder {
    val share = (NSProcessInfo.processInfo.physicalMemory / 40uL).toLong()
    val budget = share.coerceIn(IOS_MIN_CACHE_BYTES, IOS_MAX_CACHE_BYTES)
    return maxSizeBytes(budget)
}

internal actual fun schedulePlatformMemoryReclaim() {
    GC.schedule()
}

internal actual fun imageCacheFolder(context: PlatformContext): String? =
    (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String)
        ?.let { "$it/onvo-pictures" }

internal actual fun ImageRequest.Builder.still(): ImageRequest.Builder = this

internal actual fun coil3.Image.toPixels(): ImageBitmap? = toBitmap().asComposeImageBitmap()

internal actual fun ImageRequest.Builder.readable(): ImageRequest.Builder = this

internal actual fun coil3.Image.encoded(): PictureFile? =
    SkiaImage.makeFromBitmap(toBitmap()).encodeToData(EncodedImageFormat.PNG)?.let { PictureFile(it.bytes, "image/png") }

/** Pre-warms Coil's disk cache on iOS without requiring callers to depend on `coil3` directly. */
fun OnvoImages.warmUpIos() {
    warmUp(PlatformContext.INSTANCE)
}

/** Trims Coil's in-memory decoded bitmap cache on iOS memory warnings or background transitions. */
fun OnvoImages.trimMemoryIos() {
    trimMemory(PlatformContext.INSTANCE)
}
