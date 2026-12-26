package me.onvo.design.media

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import me.onvo.platform.media.PhotoCrop

/** The shape of the part that is kept. */
@Immutable
sealed interface CropShape {
    /** Shown as a circle, like an avatar. The result is a square. */
    data object Round : CropShape

    data object Square : CropShape

    /** The person drags the edges. It starts with the whole picture. */
    data object Free : CropShape

    /** Width divided by height, such as [CoverAspect.Wide] or [CropShape.Post]. */
    data class Ratio(
        val aspect: Float,
    ) : CropShape

    companion object {
        /** Posts show photos upright. */
        val Post = Ratio(4f / 5f)
        val Story = Ratio(9f / 16f)
        val Cover = Ratio(CoverAspect.Wide)

        /** The picture at the top of a profile. */
        val Header = Ratio(10f / 3f)
    }
}

internal val CropShape.aspect: Float?
    get() =
        when (this) {
            CropShape.Round, CropShape.Square -> 1f
            CropShape.Free -> null
            is CropShape.Ratio -> aspect
        }

/** The picture on the crop screen, and the frame over it. */
@Stable
internal class CropState(
    private val stored: Size,
    shape: CropShape,
) {
    var shape by mutableStateOf(shape)
        private set
    var quarterTurns by mutableIntStateOf(0)
        private set
    var frame by mutableStateOf(Rect.Zero)
        private set
    var place by mutableStateOf(CropPlace(Offset.Zero, 1f))
        private set
    var isMoving by mutableStateOf(false)

    private var room = Rect.Zero

    /** The size of the picture the way it is turned now. */
    val picture: Size get() = if (quarterTurns % 2 == 0) stored else Size(stored.height, stored.width)

    /** @param new the part of the screen between the bars. */
    fun layOut(new: Rect) {
        if (new == room || new.width <= 0 || new.height <= 0) return
        room = new
        reset()
    }

    fun choose(new: CropShape) {
        shape = new
        reset()
    }

    /** A quarter to the left. */
    fun turn() {
        quarterTurns = (quarterTurns + 1) % 4
        reset()
    }

    fun move(
        around: Offset,
        pan: Offset,
        by: Float,
    ) {
        place = CropGeometry.moved(place, frame, picture, around, pan, by)
    }

    fun zoom(by: Float) = move(frame.center, Offset.Zero, by)

    fun handle(
        at: Offset,
        reach: Float,
    ): Offset? = if (shape == CropShape.Free) CropGeometry.handle(frame, at, reach) else null

    fun resize(
        handle: Offset,
        by: Offset,
        smallest: Float,
    ) {
        val shown = Rect(place.origin, picture * place.zoom)
        frame = CropGeometry.resized(frame, handle, by, shown.intersect(room), smallest)
    }

    fun crop(): PhotoCrop {
        val part = CropGeometry.keptPart(place, frame, picture)
        return PhotoCrop(part.left, part.top, part.width, part.height, quarterTurns)
    }

    private fun reset() {
        if (room == Rect.Zero) return
        frame = CropGeometry.frame(room, shape.aspect ?: (picture.width / picture.height))
        place = CropGeometry.centered(frame, picture)
    }
}
