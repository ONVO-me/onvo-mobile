package me.onvo.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

/** Standard ONVO crop ratios (`ImageCropper.swift`: 4:5 post, 9:16 story, 1:1 avatar). */
enum class CropAspect(
    val ratio: Float,
) {
    Portrait4x5(4f / 5f),
    Story9x16(9f / 16f),
    Square(1f),
}

/**
 * Full-screen pinch-to-zoom (1x..5x) and drag cropper mirroring iOS `ImageCropper.swift`.
 * Circular preview mask for [CropAspect.Square] (avatars), 6 dp rounded rect for 4:5 and 9:16.
 */
@Composable
fun ImageCropper(
    image: ImageBitmap,
    aspect: CropAspect = CropAspect.Square,
    targetWidth: Int = 1080,
    onCrop: (ImageBitmap) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember(image, aspect) { mutableFloatStateOf(1f) }
    var offset by remember(image, aspect) { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black),
    ) {
        val density = LocalDensity.current
        val maxFrameW = (maxWidth - 36.dp).coerceAtLeast(120.dp)
        val rawFrameH = maxFrameW / aspect.ratio
        val maxFrameH = (maxHeight - 220.dp).coerceAtLeast(120.dp)
        val (frameW, frameH) =
            if (rawFrameH > maxFrameH) {
                (maxFrameH * aspect.ratio) to maxFrameH
            } else {
                maxFrameW to rawFrameH
            }
        val frameWPx = with(density) { frameW.toPx() }
        val frameHPx = with(density) { frameH.toPx() }
        val cropShape = if (aspect == CropAspect.Square) CircleShape else RoundedCornerShape(6.dp)

        fun clampOffset(
            raw: Offset,
            currentScale: Float,
        ): Offset {
            val baseScale = max(frameWPx / image.width.toFloat(), frameHPx / image.height.toFloat())
            val dispW = image.width * baseScale * currentScale
            val dispH = image.height * baseScale * currentScale
            val maxX = max(0f, (dispW - frameWPx) / 2f)
            val maxY = max(0f, (dispH - frameHPx) / 2f)
            return Offset(
                x = raw.x.coerceIn(-maxX, maxX),
                y = raw.y.coerceIn(-maxY, maxY),
            )
        }

        Box(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .size(width = frameW, height = frameH)
                    .clip(cropShape)
                    .border(width = 2.dp, color = Color.White.copy(alpha = 0.85f), shape = cropShape)
                    .pointerInput(image, aspect, frameWPx, frameHPx) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = clampOffset(offset + pan, nextScale)
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
            )
        }

        // Top close bar
        Row(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("common.close"),
                    tint = Color.White,
                )
            }
            Spacer(Modifier.weight(1f))
        }

        // Bottom confirm CTA
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(OnvoColor.brand)
                        .clickable(role = Role.Button) {
                            val cropped =
                                renderCroppedBitmap(
                                    source = image,
                                    frameWidthPx = frameWPx,
                                    frameHeightPx = frameHPx,
                                    scale = scale,
                                    offsetPx = offset,
                                    aspect = aspect,
                                    targetWidth = targetWidth,
                                )
                            onCrop(cropped)
                        }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = tr("crop.use"),
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * Pure-math crop rectangle computation in source image pixel coordinates.
 * Exported as `internal` for unit testing across all crop ratios and zoom/pan bounds.
 */
internal fun computeCropRect(
    sourceWidth: Int,
    sourceHeight: Int,
    frameWidthPx: Float,
    frameHeightPx: Float,
    scale: Float,
    offsetPx: Offset,
): IntRect {
    if (sourceWidth <= 0 || sourceHeight <= 0 || frameWidthPx <= 0f || frameHeightPx <= 0f) {
        return IntRect(0, 0, max(1, sourceWidth), max(1, sourceHeight))
    }
    val clampedScale = scale.coerceIn(1f, 5f)
    val baseScale = max(frameWidthPx / sourceWidth.toFloat(), frameHeightPx / sourceHeight.toFloat())
    val totalScale = baseScale * clampedScale

    val cropW = (frameWidthPx / totalScale).coerceAtMost(sourceWidth.toFloat())
    val cropH = (frameHeightPx / totalScale).coerceAtMost(sourceHeight.toFloat())

    val centerX = sourceWidth / 2f - offsetPx.x / totalScale
    val centerY = sourceHeight / 2f - offsetPx.y / totalScale

    val left = (centerX - cropW / 2f).coerceIn(0f, max(0f, sourceWidth - cropW)).roundToInt()
    val top = (centerY - cropH / 2f).coerceIn(0f, max(0f, sourceHeight - cropH)).roundToInt()
    val width = cropW.roundToInt().coerceIn(1, sourceWidth - left)
    val height = cropH.roundToInt().coerceIn(1, sourceHeight - top)

    return IntRect(left = left, top = top, right = left + width, bottom = top + height)
}

private fun renderCroppedBitmap(
    source: ImageBitmap,
    frameWidthPx: Float,
    frameHeightPx: Float,
    scale: Float,
    offsetPx: Offset,
    aspect: CropAspect,
    targetWidth: Int,
): ImageBitmap {
    val srcRect =
        computeCropRect(
            sourceWidth = source.width,
            sourceHeight = source.height,
            frameWidthPx = frameWidthPx,
            frameHeightPx = frameHeightPx,
            scale = scale,
            offsetPx = offsetPx,
        )
    val outW = targetWidth.coerceAtLeast(64)
    val outH = (outW / aspect.ratio).roundToInt().coerceAtLeast(64)
    val out = ImageBitmap(outW, outH)
    val canvas = Canvas(out)
    val paint =
        Paint().apply {
            isAntiAlias = true
            filterQuality = FilterQuality.High
        }
    canvas.drawImageRect(
        image = source,
        srcOffset = IntOffset(srcRect.left, srcRect.top),
        srcSize = IntSize(srcRect.width, srcRect.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(outW, outH),
        paint = paint,
    )
    return out
}
