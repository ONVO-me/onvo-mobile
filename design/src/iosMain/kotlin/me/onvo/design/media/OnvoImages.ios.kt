package me.onvo.design.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.ComponentRegistry
import coil3.PlatformContext
import coil3.network.HttpException
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.toBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal actual fun httpStatus(error: Throwable): Int? = (error as? HttpException)?.response?.code

internal actual fun isConnectionProblem(error: Throwable): Boolean =
    error !is HttpException && error.message?.contains("offline", ignoreCase = true) == true

internal actual fun ComponentRegistry.Builder.addPlatformComponents() {
    add(KtorNetworkFetcherFactory())
}

internal actual fun imageCacheFolder(context: PlatformContext): String? =
    (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String)
        ?.let { "$it/onvo-pictures" }

internal actual fun ImageRequest.Builder.still(): ImageRequest.Builder = this

internal actual fun coil3.Image.toPixels(): ImageBitmap? = toBitmap().asComposeImageBitmap()

internal actual fun ImageRequest.Builder.readable(): ImageRequest.Builder = this

internal actual fun coil3.Image.encoded(): PictureFile? =
    SkiaImage.makeFromBitmap(toBitmap()).encodeToData(EncodedImageFormat.PNG)?.let { PictureFile(it.bytes, "image/png") }
