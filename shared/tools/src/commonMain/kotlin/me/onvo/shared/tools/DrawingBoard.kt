package me.onvo.shared.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.platform.system.GallerySaver
import me.onvo.shared.tools.drawing.BoardDock
import me.onvo.shared.tools.drawing.BoardMode
import me.onvo.shared.tools.drawing.BoardSidebar
import me.onvo.shared.tools.drawing.BoardTools
import me.onvo.shared.tools.drawing.BoardView
import me.onvo.shared.tools.drawing.BrushSheet
import me.onvo.shared.tools.drawing.ColorSheet
import me.onvo.shared.tools.drawing.DrawingPaper
import me.onvo.shared.tools.drawing.DrawingStep
import org.koin.compose.koinInject

/**
 * The whole screen for a drawing. It keeps clear of the system bars by itself.
 *
 * @param onDone gets the finished picture. The draft stays until `draft.reset()`, so call that
 * after the post is out.
 * @param onClose leaves the board. Nothing is lost, the draft has it all.
 * @param doneLabel the words on the main button, "Use drawing" without them.
 */
@Composable
fun DrawingBoard(
    onDone: (DrawingResult) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    draft: DrawingDraft = rememberDrawingDraft(),
    doneLabel: String = tr("tools.draw.use"),
    gallery: GallerySaver = koinInject(),
) {
    val tools = remember { BoardTools() }
    val view = remember(draft) { BoardView(draft.width, draft.height) }
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    var sheet by remember { mutableStateOf<BoardSheet?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    val savedText = tr("tools.draw.saved")
    val failedText = tr("tools.draw.saveFailed")
    DisposableEffect(draft) { onDispose { draft.releasePixels() } }

    fun export(use: suspend (DrawingResult) -> Unit) {
        if (isExporting) return
        isExporting = true
        scope.launch {
            try {
                use(draft.export())
            } finally {
                isExporting = false
            }
        }
    }
    val save = {
        export { drawing ->
            if (gallery.savePng(drawing.png, "ONVO-drawing.png") != null) toasts.success(savedText) else toasts.error(failedText)
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(OnvoTheme.colors.canvas).safeDrawingPadding()) {
        val isWide = maxWidth > maxHeight
        val isCompact = maxWidth < 360.dp || LocalDensity.current.fontScale > 1.3f
        val paper: @Composable (Modifier) -> Unit = { place ->
            DrawingPaper(draft, tools, view, onPicked = haptics::select, modifier = place)
        }
        Column(Modifier.fillMaxSize()) {
            BoardBar(isCompact, draft, view, isExporting, doneLabel, onClose, { export(onDone) }, save, { sheet = BoardSheet.Paper })
            if (isWide) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    BoardSidebar(
                        tools,
                        { sheet = BoardSheet.Brush },
                        { sheet = BoardSheet.Color },
                        haptics::select,
                        Modifier.fillMaxHeight(),
                    )
                    paper(Modifier.weight(1f).fillMaxHeight().padding(OnvoSpacing.sm))
                }
            } else {
                paper(Modifier.weight(1f).fillMaxWidth().padding(horizontal = OnvoSpacing.sm))
                BoardDock(tools, { sheet = BoardSheet.Brush }, { sheet = BoardSheet.Color }, haptics::select)
            }
        }
    }
    val close = { sheet = null }
    when (sheet) {
        BoardSheet.Brush -> BrushSheet(tools, close)
        BoardSheet.Color ->
            ColorSheet(
                title = tr("tools.draw.color"),
                initial = tools.color,
                onChoose = {
                    tools.chooseOwn(it)
                    close()
                },
                onDismiss = close,
                onPick = {
                    tools.choose(BoardMode.Pick(tools.mode))
                    close()
                },
            )
        BoardSheet.Paper ->
            ColorSheet(
                title = tr("tools.draw.paperColor"),
                initial = draft.paper,
                onChoose = {
                    draft.add(DrawingStep.Paper(it.toArgb()))
                    close()
                },
                onDismiss = close,
            )
        null -> Unit
    }
}

private enum class BoardSheet { Brush, Color, Paper }

@Composable
private fun BoardBar(
    isCompact: Boolean,
    draft: DrawingDraft,
    view: BoardView,
    isExporting: Boolean,
    doneLabel: String,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onSave: () -> Unit,
    onPaper: () -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(OnvoIcon.Close, tr("common.close"), onClose)
        IconButton(OnvoIcon.Undo, tr("tools.draw.undo"), draft::undo, enabled = draft.canUndo)
        IconButton(OnvoIcon.Redo, tr("tools.draw.redo"), draft::redo, enabled = draft.canRedo)
        Box(Modifier.weight(1f))
        Box {
            IconButton(OnvoIcon.More, tr("tools.draw.more"), { isOpen = true })
            OnvoMenu(
                isOpen,
                { isOpen = false },
                persistentListOf(
                    MenuEntry(tr("tools.draw.paperColor"), OnvoIcon.Palette, onClick = onPaper),
                    MenuEntry(tr("tools.draw.fit"), OnvoIcon.Fullscreen, isEnabled = view.isMoved, onClick = view::fit),
                    MenuEntry(tr("tools.draw.save"), OnvoIcon.Download, isEnabled = !draft.isEmpty, onClick = onSave),
                    MenuEntry(
                        tr("tools.draw.clear"),
                        OnvoIcon.Trash,
                        isDestructive = true,
                        isEnabled = !draft.isEmpty,
                        startsSection = true,
                        onClick = draft::clear,
                    ),
                ),
            )
        }
        if (isCompact) {
            // The words do not fit beside the other buttons, so the check says it.
            IconButton(OnvoIcon.Check, doneLabel, onDone, surface = IconButtonSurface.Action, enabled = !draft.isEmpty && !isExporting)
        } else {
            OnvoButton(doneLabel, onDone, enabled = !draft.isEmpty, isLoading = isExporting)
        }
    }
}
