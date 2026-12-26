package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.OnvoMotion

/** What the content of a [SheetStyle.Stage] needs for its own way in and out. */
@Stable
class StageState internal constructor(
    private val entry: OverlayEntry,
    private val host: OverlayHostState?,
) {
    /** From 0 to 1 while the back gesture is under way. */
    var backProgress by mutableFloatStateOf(0f)
        internal set

    /** Nobody wants the content any more: move it out and call [gone]. */
    val isClosing: Boolean get() = entry.isClosing

    /** Another sheet or a dialog lies over the content. */
    val isCovered: Boolean by derivedStateOf { host?.covers(entry) == true }

    /** It is out of sight. Before this call it stays, and what lies below cannot be touched. */
    fun gone() = entry.onGone()
}

/** Null outside of a [SheetStyle.Stage], as in a picture of the content alone. */
val LocalStage = compositionLocalOf<StageState?> { null }

@Composable
internal fun StageSurface(
    entry: OverlayEntry,
    onDismiss: () -> Unit,
    canDismiss: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalOverlayHost.current
    val scope = rememberCoroutineScope()
    val stage = remember(entry, host) { StageState(entry, host) }
    val settle = {
        val from = stage.backProgress
        scope.launch { Animatable(from).animateTo(0f, OnvoMotion.control()) { stage.backProgress = value } }
    }
    SystemBack(
        enabled = !entry.isClosing,
        onProgress = { if (canDismiss) stage.backProgress = it },
        onCancel = { settle() },
        onBack = {
            onDismiss()
            // The content may ask first and stay.
            if (!entry.isClosing) settle()
        },
    )
    // Content that never says so must not stay in the way.
    LaunchedEffect(entry.isClosing) {
        if (entry.isClosing) {
            delay(LONGEST_EXIT)
            entry.onGone()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures {} }
            .semantics {
                isTraversalGroup = true
                if (canDismiss) {
                    dismiss {
                        onDismiss()
                        true
                    }
                }
            },
    ) {
        CompositionLocalProvider(
            LocalStage provides stage,
            LocalSheetDismiss provides onDismiss,
            LocalBottomInset provides WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ) { content() }
    }
}

private const val LONGEST_EXIT = 1_500L
