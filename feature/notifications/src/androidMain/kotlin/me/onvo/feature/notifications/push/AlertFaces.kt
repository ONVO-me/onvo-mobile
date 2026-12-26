package me.onvo.feature.notifications.push

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.design.media.MediaUrl
import me.onvo.design.theme.OnvoColors

/** Round faces for alerts. Without a picture they show the first letter of the name. */
internal class AlertFaces(
    private val context: Context,
) {
    suspend fun load(face: AlertFace): Bitmap = MediaUrl.resolve(face.url)?.let { picture(it) }?.let(::round) ?: letter(face.name)

    private suspend fun picture(url: String): Bitmap? {
        val request =
            ImageRequest
                .Builder(context)
                .data(url)
                .size(SIZE)
                // The bitmap goes to another process, which can not read one from the graphics memory.
                .allowHardware(false)
                .build()
        val answer = withTimeoutOrNull(PATIENCE) { SingletonImageLoader.get(context).execute(request) }
        return (answer as? SuccessResult)?.image?.toBitmap()
    }

    private fun round(picture: Bitmap): Bitmap {
        val side = minOf(picture.width, picture.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader =
            BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                val scale = SIZE.toFloat() / side
                setLocalMatrix(
                    Matrix().apply {
                        setTranslate(-(picture.width - side) / 2f, -(picture.height - side) / 2f)
                        postScale(scale, scale)
                    },
                )
            }
        return drawn { it.drawCircle(HALF, HALF, HALF, paint) }
    }

    private fun letter(name: String): Bitmap = drawn { canvas ->
        val colors = OnvoColors.Light
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = colors.accentSoft.toArgb()
        canvas.drawCircle(HALF, HALF, HALF, paint)
        val first = name.firstOrNull { it.isLetterOrDigit() } ?: return@drawn
        paint.color = colors.text.toArgb()
        paint.textSize = SIZE * 0.44f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(first.uppercase(), HALF, HALF - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun drawn(draw: (Canvas) -> Unit): Bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    companion object {
        private const val SIZE = 192
        private const val HALF = SIZE / 2f
        private val PATIENCE = 4.seconds

        /** With the margin that launchers cut away from the picture of a shortcut. */
        fun padded(face: Bitmap): Bitmap {
            val side = face.width * 3 / 2
            val result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            canvas.drawColor(OnvoColors.Light.accentSoft.toArgb())
            canvas.drawBitmap(face, (side - face.width) / 2f, (side - face.height) / 2f, null)
            return result
        }
    }
}
