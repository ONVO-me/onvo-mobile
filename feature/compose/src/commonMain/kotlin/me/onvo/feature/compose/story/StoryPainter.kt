package me.onvo.feature.compose.story

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import me.onvo.domain.stories.StoryFrameShape
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StorySize

/** The letters of stickers. They come from the theme, so that a story looks like the app. */
class StoryType(
    val strong: TextStyle,
    val classic: TextStyle,
    val mono: TextStyle,
    val poster: TextStyle,
) {
    fun style(face: Sticker.Face): TextStyle = when (face) {
        Sticker.Face.Strong -> strong
        Sticker.Face.Classic -> classic
        Sticker.Face.Mono -> mono
        Sticker.Face.Poster -> poster
    }
}

/**
 * Draws a story. The composer and the finished picture use the same code, so what somebody sees is
 * what goes out.
 *
 * Every length is measured on a phone that is [WIDE] units wide, whatever the size of the canvas.
 */
@Stable
class StoryPainter(
    private val measurer: TextMeasurer,
    private val type: StoryType,
) {
    fun DrawScope.drawBackground(background: StoryBackground) {
        val stops = background.stops.map { (place, color) -> place to Color(color) }.toTypedArray()
        drawRect(Brush.linearGradient(*stops, start = Offset(size.width * 0.2f, 0f), end = Offset(size.width * 0.8f, size.height)))
    }

    /** @param behind a tiny copy of the photo. Enlarged it is a blurred one. */
    fun DrawScope.drawPhoto(
        photo: ImageBitmap,
        behind: ImageBitmap?,
        part: PhotoPart?,
        fits: Boolean,
        place: StoryPlacement? = null,
    ) {
        if (place != null) {
            drawPlacedPhoto(photo, behind, place)
            return
        }
        if (!fits) {
            drawPart(photo, part ?: framing(photo).middle)
            return
        }
        val back = behind ?: photo
        drawPart(back, framing(back).middle)
        drawRect(Color.Black.copy(alpha = 0.4f))
        val scale = min(size.width / photo.width, size.height / photo.height)
        val fitted = IntSize((photo.width * scale).roundToInt(), (photo.height * scale).roundToInt())
        drawImage(
            photo,
            dstOffset = IntOffset(((size.width - fitted.width) / 2).roundToInt(), ((size.height - fitted.height) / 2).roundToInt()),
            dstSize = fitted,
            filterQuality = FilterQuality.High,
        )
    }

    private fun DrawScope.drawPlacedPhoto(
        photo: ImageBitmap,
        behind: ImageBitmap?,
        place: StoryPlacement,
    ) {
        val space = StorySize(size.width.toDouble(), size.height.toDouble())
        val photoSize = StorySize(photo.width.toDouble(), photo.height.toDouble())
        val covers = place.covers(space, photoSize)
        if (!covers) {
            val back = behind ?: photo
            drawPart(back, framing(back).middle)
            drawRect(Color.Black.copy(alpha = 0.4f))
        }
        val drawn = place.size(photoSize, space)
        val center = place.center(space)
        val w = drawn.width.toFloat().coerceAtLeast(1f)
        val h = drawn.height.toFloat().coerceAtLeast(1f)
        val radius = if (covers) 0f else (StoryFrameShape.radius(space) * min(1.0, place.scale)).toFloat()
        val rect = Rect(Offset(-w / 2f, -h / 2f), Size(w, h))
        val clip = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(radius))) }
        withTransform({
            translate(center.x.toFloat(), center.y.toFloat())
            rotate((place.angle * 180.0 / PI).toFloat(), Offset.Zero)
        }) {
            if (!covers) {
                drawRoundRect(
                    Color.Black.copy(alpha = 0.35f),
                    topLeft = Offset(-w / 2f, -h / 2f + 8f * size.width / WIDE),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius),
                )
            }
            clipPath(clip) {
                drawImage(
                    photo,
                    dstOffset = IntOffset((-w / 2f).roundToInt(), (-h / 2f).roundToInt()),
                    dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.High,
                )
            }
        }
    }

    private fun DrawScope.framing(photo: ImageBitmap) = Framing(photo.width.toFloat() / photo.height, size.width / size.height)

    private fun DrawScope.drawPart(
        photo: ImageBitmap,
        part: PhotoPart,
    ) {
        val source =
            IntSize(
                (part.width * photo.width).roundToInt().coerceIn(1, photo.width),
                (part.height * photo.height).roundToInt().coerceIn(1, photo.height),
            )
        drawImage(
            photo,
            srcOffset =
                IntOffset(
                    (part.left * photo.width).roundToInt().coerceIn(0, photo.width - source.width),
                    (part.top * photo.height).roundToInt().coerceIn(0, photo.height - source.height),
                ),
            srcSize = source,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.High,
        )
    }

    /**
     * @param pictures the covers that are loaded, by their address.
     * @param hidden a sticker whose words are being written in a field above it.
     */
    fun DrawScope.drawDecor(
        decor: StoryDecor,
        pictures: Map<String, ImageBitmap>,
        hidden: String? = null,
    ) {
        decor.ink.forEach { drawInk(it) }
        decor.stickers.filter { it.id != hidden }.forEach { drawSticker(it, pictures[it.picture]) }
    }

    fun DrawScope.drawInk(line: InkLine) {
        val points =
            line.points
                .chunked(2)
                .filter { it.size == 2 }
                .map { (x, y) -> Offset(x * size.width, y * size.height) }
        val first = points.firstOrNull() ?: return
        val color = Color(line.tint.ink).copy(alpha = if (line.isMarker) 0.45f else 1f)
        val width = line.width * size.width / WIDE
        if (points.size == 1) return drawCircle(color, width / 2, first)
        val path =
            Path().apply {
                moveTo(first.x, first.y)
                // Curves through the middle between two points, or a quick line has corners.
                for (index in 1 until points.lastIndex) {
                    val middle = (points[index] + points[index + 1]) / 2f
                    quadraticTo(points[index].x, points[index].y, middle.x, middle.y)
                }
                lineTo(points.last().x, points.last().y)
            }
        drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    private fun DrawScope.drawSticker(
        sticker: Sticker,
        picture: ImageBitmap?,
    ) {
        val unit = size.width / WIDE
        val look = layout(sticker, unit)
        val middle = Offset(sticker.x * size.width, sticker.y * size.height)
        withTransform({
            translate(middle.x, middle.y)
            rotate(sticker.shownRotation, Offset.Zero)
            scale(sticker.scale, sticker.scale, Offset.Zero)
            translate(-look.size.width / 2, -look.size.height / 2)
        }) {
            when (sticker.kind) {
                Sticker.Kind.Text -> drawWords(sticker, look, unit)
                Sticker.Kind.Mention, Sticker.Kind.Link -> drawPill(sticker, look, unit)
                Sticker.Kind.Song, Sticker.Kind.Movie -> drawCard(look, picture, unit)
            }
        }
    }

    private fun DrawScope.drawWords(
        sticker: Sticker,
        look: Look,
        unit: Float,
    ) {
        if (sticker.hasPlate) {
            drawRoundRect(Color(sticker.tint.ink), size = look.size, cornerRadius = CornerRadius(12 * unit))
        }
        val inset = Offset((look.size.width - look.title.size.width) / 2, (look.size.height - look.title.size.height) / 2)
        drawText(look.title, topLeft = inset)
    }

    private fun DrawScope.drawPill(
        sticker: Sticker,
        look: Look,
        unit: Float,
    ) {
        drawRoundRect(Color(sticker.tint.ink), size = look.size, cornerRadius = CornerRadius(look.size.height / 2))
        val height = look.size.height
        if (sticker.kind == Sticker.Kind.Link) drawChain(Offset(PILL_SIDE * unit, height / 2), unit, Color(sticker.tint.onPlate))
        drawText(
            look.title,
            topLeft =
                Offset(
                    look.size.width - PILL_SIDE * unit - look.title.size.width,
                    (height - look.title.size.height) / 2,
                ),
        )
    }

    /** Two links of a chain, for an address. */
    private fun DrawScope.drawChain(
        start: Offset,
        unit: Float,
        color: Color,
    ) {
        val line = Stroke(2.2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val link = Size(11 * unit, 8 * unit)
        withTransform({ rotate(-35f, start + Offset(9 * unit, 0f)) }) {
            for (shift in listOf(0f, 7.5f)) {
                drawRoundRect(color, start + Offset(shift * unit, -link.height / 2), link, CornerRadius(4 * unit), line)
            }
        }
    }

    private fun DrawScope.drawCard(
        look: Look,
        picture: ImageBitmap?,
        unit: Float,
    ) {
        drawRoundRect(Color(0xE6101209), size = look.size, cornerRadius = CornerRadius(16 * unit))
        drawRoundRect(Color(0x26FFFFFF), size = look.size, cornerRadius = CornerRadius(16 * unit), style = Stroke(unit))
        val inset = CARD_INSET * unit
        val side = look.size.height - 2 * inset
        val cover = Rect(Offset(inset, inset), Size(side, side))
        val shape = Path().apply { addRoundRect(RoundRect(cover, CornerRadius(9 * unit))) }
        clipPath(shape) {
            drawRect(Color(0xFF2A2F24), cover.topLeft, cover.size)
            if (picture != null) {
                val edge = min(picture.width, picture.height)
                drawImage(
                    picture,
                    srcOffset = IntOffset((picture.width - edge) / 2, (picture.height - edge) / 2),
                    srcSize = IntSize(edge, edge),
                    dstOffset = IntOffset(cover.left.roundToInt(), cover.top.roundToInt()),
                    dstSize = IntSize(side.roundToInt(), side.roundToInt()),
                    filterQuality = FilterQuality.High,
                )
            }
        }
        val detail = look.detail
        val height = look.title.size.height + (detail?.size?.height ?: 0) + if (detail == null) 0f else 2 * unit
        val left = cover.right + 10 * unit
        val top = (look.size.height - height) / 2
        drawText(look.title, topLeft = Offset(left, top))
        if (detail != null) drawText(detail, topLeft = Offset(left, top + look.title.size.height + 2 * unit))
    }

    // Sizes

    private class Look(
        val size: Size,
        val title: TextLayoutResult,
        val detail: TextLayoutResult? = null,
    )

    private fun layout(
        sticker: Sticker,
        unit: Float,
    ): Look {
        fun measured(
            text: String,
            style: TextStyle,
            width: Float,
            lines: Int = Int.MAX_VALUE,
        ) = measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = lines,
            constraints = Constraints(maxWidth = (width * unit).roundToInt().coerceAtLeast(1)),
            // The size of letters in a picture does not follow the text size of the phone.
            density = Density(unit, 1f),
        )
        return when (sticker.kind) {
            Sticker.Kind.Text -> {
                val color = Color(if (sticker.hasPlate) sticker.tint.onPlate else sticker.tint.ink)
                val title = measured(sticker.text, type.style(sticker.face).copy(color = color, textAlign = TextAlign.Center), 320f)
                Look(Size(title.size.width + 28 * unit, title.size.height + 14 * unit), title)
            }

            Sticker.Kind.Mention, Sticker.Kind.Link -> {
                val words = if (sticker.kind == Sticker.Kind.Mention) "@" + sticker.text else sticker.text
                val style = type.strong.copy(color = Color(sticker.tint.onPlate), fontSize = 20.sp, lineHeight = 26.sp)
                val title = measured(words, style, 250f, lines = 1)
                val icon = if (sticker.kind == Sticker.Kind.Link) 26 * unit else 0f
                Look(Size(title.size.width + 2 * PILL_SIDE * unit + icon, title.size.height + 16 * unit), title)
            }

            Sticker.Kind.Song, Sticker.Kind.Movie -> {
                val title =
                    measured(sticker.text, type.strong.copy(color = Color.White, fontSize = 16.sp, lineHeight = 20.sp), 170f, lines = 1)
                val detail =
                    sticker.detail?.takeIf { it.isNotBlank() }?.let {
                        measured(it, type.classic.copy(color = Color(0xB3FFFFFF), fontSize = 13.sp, lineHeight = 17.sp), 170f, lines = 1)
                    }
                val words = max(title.size.width, detail?.size?.width ?: 0)
                val height = 72 * unit
                Look(Size(height - CARD_INSET * unit + 10 * unit + words + 16 * unit, height), title, detail)
            }
        }
    }

    /** The size on a canvas of this width, before it is turned. */
    fun size(
        sticker: Sticker,
        width: Float,
    ): Size = layout(sticker, width / WIDE).size * sticker.scale

    /** The sticker on top at this point. Small ones can be hit beside them, too. */
    fun hit(
        decor: StoryDecor,
        at: Offset,
        canvas: Size,
        reach: Float,
    ): Sticker? = decor.stickers.lastOrNull { sticker ->
        val size = size(sticker, canvas.width)
        val angle = -sticker.shownRotation * (kotlin.math.PI.toFloat() / 180f)
        val dx = at.x - sticker.x * canvas.width
        val dy = at.y - sticker.y * canvas.height
        val x = dx * cos(angle) - dy * sin(angle)
        val y = dx * sin(angle) + dy * cos(angle)
        abs(x) <= max(size.width / 2, reach) && abs(y) <= max(size.height / 2, reach)
    }

    // The finished picture

    private fun paint(draw: DrawScope.() -> Unit): ImageBitmap {
        val image = ImageBitmap(PICTURE.width, PICTURE.height)
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            Canvas(image),
            Size(PICTURE.width.toFloat(), PICTURE.height.toFloat()),
            draw,
        )
        return image
    }

    fun picture(
        photo: ImageBitmap,
        behind: ImageBitmap?,
        look: StoryPhoto,
        pictures: Map<String, ImageBitmap>,
    ): ImageBitmap = paint {
        drawPhoto(photo, behind, look.part, look.fits, look.place?.toDomain())
        drawDecor(look.decor, pictures)
    }

    /** Only stickers and ink on a transparent 9:16 canvas, for video stories. Null when empty. */
    fun overlay(
        decor: StoryDecor,
        pictures: Map<String, ImageBitmap>,
    ): ImageBitmap? {
        if (decor.isEmpty) return null
        return paint { drawDecor(decor, pictures) }
    }

    fun picture(
        background: StoryBackground,
        decor: StoryDecor,
        pictures: Map<String, ImageBitmap>,
    ): ImageBitmap = paint {
        drawBackground(background)
        drawDecor(decor, pictures)
    }

    companion object {
        const val WIDE = 390f
        private const val PILL_SIDE = 16f
        private const val CARD_INSET = 9f

        /** What the server keeps of a story. */
        val PICTURE = IntSize(1080, 1920)
        const val SHAPE = 9f / 16f

        /** The longer side of the copy that is enlarged to a blurred one. */
        const val TINY = 28
    }
}
