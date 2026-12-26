package me.onvo.shared.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import me.onvo.shared.tools.drawing.DrawingFile
import me.onvo.shared.tools.drawing.DrawingStep
import me.onvo.shared.tools.drawing.InkRaster

/**
 * A drawing in progress. Keep it beside the composer, not inside the board, so that closing the
 * board loses nothing and opening it again goes on with undo and redo.
 */
@Stable
class DrawingDraft(
    val width: Int = 1080,
    val height: Int = 1350,
) {
    internal var steps: PersistentList<DrawingStep> by mutableStateOf(persistentListOf())
        private set
    private var undone: PersistentList<DrawingStep> by mutableStateOf(persistentListOf())
    private var raster: InkRaster? = null

    /** True when there is nothing that would be worth sending. */
    val isEmpty: Boolean by derivedStateOf {
        steps.subList(steps.indexOfLast { it is DrawingStep.Clear } + 1, steps.size).none {
            it is DrawingStep.Fill || it is DrawingStep.Shape || it is DrawingStep.Ink
        }
    }
    val canUndo: Boolean get() = steps.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()

    internal val paper: Color by derivedStateOf {
        (steps.lastOrNull { it is DrawingStep.Paper } as? DrawingStep.Paper)?.let { Color(it.color) } ?: Color.White
    }

    internal fun add(step: DrawingStep) {
        steps = steps.add(step)
        undone = persistentListOf()
    }

    fun undo() {
        val last = steps.lastOrNull() ?: return
        steps = steps.removeAt(steps.lastIndex)
        undone = undone.add(last)
    }

    fun redo() {
        val next = undone.lastOrNull() ?: return
        undone = undone.removeAt(undone.lastIndex)
        steps = steps.add(next)
    }

    /** Empties the paper. Undo brings everything back. */
    fun clear() {
        if (!isEmpty) add(DrawingStep.Clear)
    }

    /** Forgets everything, after the drawing was sent. */
    fun reset() {
        steps = persistentListOf()
        undone = persistentListOf()
        releasePixels()
    }

    internal fun load(saved: List<DrawingStep>) {
        steps = saved.toPersistentList()
        undone = persistentListOf()
    }

    /** All finished steps as a picture without the paper. Main thread only. */
    internal fun ink(): ImageBitmap = pixels().image

    /** The color that is seen at a place of the drawing. */
    internal fun colorAt(
        x: Float,
        y: Float,
    ): Color = pixels().colorAt(x.toInt(), y.toInt()) ?: paper

    private fun pixels() = (raster ?: InkRaster(width, height).also { raster = it }).also { it.show(steps) }

    /** The pictures of a large drawing take many megabytes. The steps can make them again. */
    internal fun releasePixels() {
        raster = null
    }

    /** The finished picture. Call it on the main thread, it does the slow part somewhere else. */
    suspend fun export(): DrawingResult {
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            drawRect(paper)
            drawImage(ink())
        }
        return withContext(Dispatchers.Default) { DrawingResult(image.encodePng(), width, height) }
    }
}

/**
 * The draft that belongs to one composer.
 *
 * @param key a name such as "post" keeps the drawing on the phone until [DrawingDraft.reset], also
 * when the app is closed. Without one the drawing lives as long as the screen.
 */
@OptIn(FlowPreview::class)
@Composable
fun rememberDrawingDraft(
    width: Int = 1080,
    height: Int = 1350,
    key: String? = null,
): DrawingDraft {
    val draft = remember(key, width, height) { DrawingDraft(width, height) }
    if (key != null) {
        LaunchedEffect(draft) {
            val file = DrawingFile(key, width, height)
            val saved = withContext(Dispatchers.Default) { file.read() }
            if (saved.isNotEmpty() && !draft.canUndo) draft.load(saved)
            snapshotFlow { draft.steps }.drop(1).debounce(400).collect { steps ->
                withContext(Dispatchers.Default) { file.write(steps) }
            }
        }
    }
    return draft
}
