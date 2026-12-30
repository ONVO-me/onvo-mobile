package me.onvo.design.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.toBitmap
import java.io.File
import java.io.IOException
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage

internal actual fun httpStatus(error: Throwable): Int? = (error as? HttpException)?.response?.code

internal actual fun isConnectionProblem(error: Throwable): Boolean = error is IOException

internal actual fun ComponentRegistry.Builder.addPlatformComponents() {
    add(OkHttpNetworkFetcherFactory())
}

internal actual fun ImageLoader.Builder.configurePlatform(): ImageLoader.Builder = this

internal actual fun MemoryCache.Builder.configureMemoryCache(context: PlatformContext): MemoryCache.Builder =
    maxSizePercent(context, 0.15)

internal actual fun schedulePlatformMemoryReclaim() = Unit

internal actual fun imageCacheFolder(context: PlatformContext): String? =
    File(System.getProperty("java.io.tmpdir"), "onvo-pictures").absolutePath

/** The desktop draws the first frame anyway. */
internal actual fun ImageRequest.Builder.still(): ImageRequest.Builder = this

internal actual fun coil3.Image.toPixels(): ImageBitmap? = toBitmap().asComposeImageBitmap()

internal actual fun ImageRequest.Builder.readable(): ImageRequest.Builder = this

internal actual fun coil3.Image.encoded(): PictureFile? =
    SkiaImage.makeFromBitmap(toBitmap()).encodeToData(EncodedImageFormat.PNG)?.let { PictureFile(it.bytes, "image/png") }
