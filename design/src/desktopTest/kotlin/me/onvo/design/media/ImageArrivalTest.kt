package me.onvo.design.media

import coil3.ColorImage
import coil3.PlatformContext
import coil3.compose.AsyncImagePainter
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class ImageArrivalTest {
    @Test
    fun memoryCacheAndCriticalImagesSkipAlphaLayerAndAnimatable() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val arrival = ImageArrival(scope)
            assertTrue(arrival.showsPlaceholder)
            assertFalse(arrival.needsAlphaLayer)
            assertEquals(1f, arrival.alpha)

            val request = ImageRequest.Builder(PlatformContext.INSTANCE).data("https://cdn.onvo.me/a.webp").build()
            val memorySuccess =
                AsyncImagePainter.State.Success(
                    painter = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.Black),
                    result = SuccessResult(ColorImage(), request, DataSource.MEMORY_CACHE),
                )
            arrival.follow(memorySuccess, fades = true)
            assertFalse(arrival.showsPlaceholder)
            assertFalse(arrival.needsAlphaLayer)
            assertEquals(1f, arrival.alpha)

            val criticalArrival = ImageArrival(scope)
            val networkSuccess =
                AsyncImagePainter.State.Success(
                    painter = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.Black),
                    result = SuccessResult(ColorImage(), request, DataSource.NETWORK),
                )
            criticalArrival.follow(networkSuccess, fades = false)
            assertFalse(criticalArrival.showsPlaceholder)
            assertFalse(criticalArrival.needsAlphaLayer)
            assertEquals(1f, criticalArrival.alpha)
        } finally {
            scope.cancel()
        }
    }
}
