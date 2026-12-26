package me.onvo.feature.compose.story

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult

/** Loads covers with the loader and the cache of the app. */
internal class CoilCovers(
    private val context: PlatformContext,
) : CoverLoader {
    override suspend fun load(url: String): ImageBitmap? {
        val request =
            ImageRequest
                .Builder(context)
                .data(url)
                .size(SIZE)
                .drawable()
                .build()
        val result = SingletonImageLoader.get(context).execute(request)
        return (result as? SuccessResult)?.image?.toImageBitmap()
    }

    private companion object {
        const val SIZE = 400
    }
}

/** Pixels in the memory of the graphics chip can not be drawn into a file. */
internal expect fun ImageRequest.Builder.drawable(): ImageRequest.Builder

internal expect fun Image.toImageBitmap(): ImageBitmap
