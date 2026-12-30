package me.onvo.design.media

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import coil3.BitmapImage
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.BitmapFactoryDecoder
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.bitmapConfig
import coil3.toBitmap
import java.io.ByteArrayOutputStream
import java.io.IOException
import me.onvo.platform.http.SharedAndroidOkHttp

internal actual fun httpStatus(error: Throwable): Int? = (error as? HttpException)?.response?.code

internal actual fun isConnectionProblem(error: Throwable): Boolean = error is IOException

internal actual fun ComponentRegistry.Builder.addPlatformComponents() {
    add(OkHttpNetworkFetcherFactory(callFactory = { SharedAndroidOkHttp.coilClient }))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
}

internal actual fun ImageLoader.Builder.configurePlatform(): ImageLoader.Builder = allowRgb565(true)

internal actual fun MemoryCache.Builder.configureMemoryCache(context: PlatformContext): MemoryCache.Builder =
    maxSizePercent(context, ANDROID_MEMORY_SHARE)

internal actual fun schedulePlatformMemoryReclaim() = Unit

private const val ANDROID_MEMORY_SHARE = 0.12

internal actual fun imageCacheFolder(context: PlatformContext): String? = context.cacheDir.resolve("pictures").absolutePath

internal actual fun ImageRequest.Builder.still(): ImageRequest.Builder = decoderFactory(BitmapFactoryDecoder.Factory())

internal actual fun coil3.Image.toPixels(): ImageBitmap? {
    val bitmap = (this as? BitmapImage)?.bitmap ?: toBitmap()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)?.asImageBitmap()
    } else {
        bitmap.asImageBitmap()
    }
}

internal actual fun ImageRequest.Builder.readable(): ImageRequest.Builder = allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888)

internal actual fun coil3.Image.encoded(): PictureFile? {
    val bitmap = toBitmap()
    val isSeeThrough = bitmap.hasAlpha() && bitmap.hasClearPixels()
    val out = ByteArrayOutputStream()
    val format = if (isSeeThrough) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    if (!bitmap.compress(format, 95, out)) return null
    return PictureFile(out.toByteArray(), if (isSeeThrough) "image/png" else "image/jpeg")
}

/** Decoders say "may be see-through" for every WebP, so a small copy is looked at. */
private fun Bitmap.hasClearPixels(): Boolean {
    val small = scale(64, 64)
    val pixels = IntArray(64 * 64)
    small.getPixels(pixels, 0, 64, 0, 0, 64, 64)
    return pixels.any { it ushr 24 < 250 }
}
