package me.onvo.shared.tools.drawing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.tools.DrawingDraft

/**
 * The paper. One finger or a stylus draws, two fingers move and zoom. Once a stylus was seen,
 * fingers and the palm only move the paper.
 */
@Composable
internal fun DrawingPaper(
    draft: DrawingDraft,
    tools: BoardTools,
    view: BoardView,
    onPicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = tr("tools.draw.paper")
    val edge = OnvoTheme.colors.hairline
    var live by remember(draft) { mutableStateOf<DrawingStep?>(null) }
    var lens by remember(draft) { mutableStateOf<Lens?>(null) }
    val stylus = remember { StylusMemory() }
    Canvas(
        modifier
            .clipToBounds()
            .semantics { contentDescription = label }
            .onSizeChanged { view.resize(it.toSize()) }
            .pointerInput(draft, tools, view) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) stylus.wasSeen = true
                    if (stylus.wasSeen && down.type == PointerType.Touch) return@awaitEachGesture movePaper(view)
                    val gesture = start(down, draft, tools, view)
                    val isFinished =
                        follow(down, gesture) {
                            live = gesture.step
                            lens = gesture.lens
                        }
                    live = null
                    lens = null
                    if (!isFinished) return@awaitEachGesture movePaper(view)
                    gesture.finish()
                    if (gesture is PickGesture) onPicked()
                }
            },
    ) {
        val origin = view.origin
        withTransform({
            translate(origin.x, origin.y)
            scale(view.scale, view.scale, Offset.Zero)
        }) {
            val paper = Size(draft.width.toFloat(), draft.height.toFloat())
            drawRect(draft.paper, size = paper)
            clipRect(right = paper.width, bottom = paper.height) { drawInk(draft, live, paper, view) }
            drawRect(edge, size = paper, style = Stroke(1.dp.toPx() / view.scale))
        }
        lens?.let { drawLens(it) }
    }
}

private class StylusMemory {
    var wasSeen = false
}

internal class Lens(
    val place: Offset,
    val color: Color,
)

private fun DrawScope.drawInk(
    draft: DrawingDraft,
    live: DrawingStep?,
    paper: Size,
    view: BoardView,
) {
    val isErasing = live is DrawingStep.Ink && live.tool == InkTool.Eraser
    // Close up, sharp squares would look broken. From afar, thin lines must not disappear.
    val quality = if (view.scale < 1f) FilterQuality.Medium else FilterQuality.Low
    drawIntoCanvas { canvas ->
        // The eraser clears what is below it, so ink gets a layer that does not include the paper.
        if (isErasing) canvas.saveLayer(Rect(Offset.Zero, paper), Paint())
        drawImage(
            draft.ink(),
            dstSize = IntSize(paper.width.toInt(), paper.height.toInt()),
            filterQuality = quality,
        )
        live?.let { drawStep(it) }
        if (isErasing) canvas.restore()
    }
}

/** A ring above the finger, because the finger hides the place that it points at. */
private fun DrawScope.drawLens(lens: Lens) {
    val center = lens.place - Offset(0f, 56.dp.toPx())
    drawCircle(Color.White, 27.dp.toPx(), center)
    drawCircle(lens.color, 24.dp.toPx(), center)
    drawCircle(Color.Black.copy(alpha = 0.3f), 27.dp.toPx(), center, style = Stroke(1.dp.toPx()))
}

/** True when the finger left the paper, false when a second one came and the paper should move. */
private suspend fun AwaitPointerEventScope.follow(
    down: PointerInputChange,
    gesture: BoardGesture,
    onChange: () -> Unit,
): Boolean {
    onChange()
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return true
        val hasSecond = event.changes.any { it.id != down.id && it.pressed && it.type == PointerType.Touch }
        // Late in a stroke the second finger is an accident, and the stroke is worth more.
        if (hasSecond && down.type == PointerType.Touch && change.uptimeMillis - down.uptimeMillis < SECOND_FINGER_MS) return false
        for (past in change.historical) gesture.move(past.position, change.pressure)
        gesture.move(change.position, change.pressure)
        event.changes.forEach { it.consume() }
        onChange()
        if (!change.pressed) return true
    }
}

private suspend fun AwaitPointerEventScope.movePaper(view: BoardView) {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) return
        val center = event.calculateCentroid()
        if (center != Offset.Unspecified) view.transform(center, event.calculatePan(), event.calculateZoom())
        event.changes.forEach { it.consume() }
    }
}

private const val SECOND_FINGER_MS = 260L

/** One touch from start to end. Places come in pixels of the screen. */
internal interface BoardGesture {
    val step: DrawingStep? get() = null
    val lens: Lens? get() = null

    fun move(
        place: Offset,
        pressure: Float,
    )

    fun finish()
}

private fun start(
    down: PointerInputChange,
    draft: DrawingDraft,
    tools: BoardTools,
    view: BoardView,
): BoardGesture {
    val mode = if (down.type == PointerType.Eraser) BoardMode.Ink(InkTool.Eraser) else tools.mode
    val gesture =
        when (mode) {
            is BoardMode.Ink -> InkGesture(draft, tools, view, mode.tool, down.type == PointerType.Stylus)
            is BoardMode.Shape -> ShapeGesture(draft, tools, view, mode.kind, down.position)
            BoardMode.Fill -> FillGesture(draft, tools, view, down.position)
            is BoardMode.Pick -> PickGesture(draft, tools, view)
        }
    gesture.move(down.position, down.pressure)
    return gesture
}

private class InkGesture(
    private val draft: DrawingDraft,
    tools: BoardTools,
    private val view: BoardView,
    private val tool: InkTool,
    hasPressure: Boolean,
) : BoardGesture {
    private val color = tools.color.toArgb()

    // The line on the screen has the chosen size at every zoom, so zooming in is for details.
    private val width = tools.width / view.zoom
    private val opacity = if (tool == InkTool.Eraser) 1f else tools.opacity
    private val recorder = InkRecorder(width, tools.smoothing, hasPressure)
    private var last = Offset.Zero

    override val step get() = DrawingStep.Ink(tool, color, width, opacity, recorder.points())

    override fun move(
        place: Offset,
        pressure: Float,
    ) {
        last = view.toDrawing(place)
        recorder.add(last.x, last.y, pressure)
    }

    override fun finish() {
        recorder.finish(last.x, last.y)
        if (!recorder.isEmpty) draft.add(step)
    }
}

private class ShapeGesture(
    private val draft: DrawingDraft,
    tools: BoardTools,
    private val view: BoardView,
    private val kind: ShapeKind,
    from: Offset,
) : BoardGesture {
    private val color = tools.color.toArgb()
    private val width = tools.width / view.zoom
    private val opacity = tools.opacity
    private val from = view.toDrawing(from)
    private var to = this.from

    override val step get() = DrawingStep.Shape(kind, color, width, opacity, from.x, from.y, to.x, to.y)

    override fun move(
        place: Offset,
        pressure: Float,
    ) {
        to = view.toDrawing(place)
    }

    override fun finish() {
        // A tap is not a shape.
        if ((to - from).getDistance() * view.scale > 6f) draft.add(step)
    }
}

private class FillGesture(
    private val draft: DrawingDraft,
    private val tools: BoardTools,
    private val view: BoardView,
    private val from: Offset,
) : BoardGesture {
    private var to = from

    override fun move(
        place: Offset,
        pressure: Float,
    ) {
        to = place
    }

    override fun finish() {
        val place = view.toDrawing(from)
        val isOnPaper = place.x >= 0 && place.y >= 0 && place.x < draft.width && place.y < draft.height
        if (!isOnPaper || (to - from).getDistance() > 60f) return
        draft.add(DrawingStep.Fill(tools.color.toArgb(), tools.opacity, place.x, place.y, tools.tolerance))
    }
}

private class PickGesture(
    private val draft: DrawingDraft,
    private val tools: BoardTools,
    private val view: BoardView,
) : BoardGesture {
    override var lens: Lens? = null
        private set

    override fun move(
        place: Offset,
        pressure: Float,
    ) {
        val at = view.toDrawing(place)
        lens = Lens(place, draft.colorAt(at.x, at.y))
    }

    override fun finish() {
        lens?.let { tools.picked(it.color) }
    }
}
