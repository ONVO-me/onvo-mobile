package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Asks before something that cannot be undone. It is open as long as it is in the composition.
 * Both answers call [onDismiss], a yes calls [onConfirm] after it.
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false,
    cancelTitle: String = tr("common.cancel"),
) {
    OnvoDialog(onDismiss, title) {
        Text(title, style = OnvoTheme.type.title2, modifier = Modifier.semantics { heading() })
        if (message != null) Text(message, style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        val confirm: @Composable (Modifier) -> Unit = {
            OnvoButton(
                title = confirmTitle,
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                modifier = it,
                kind = if (isDestructive) ButtonKind.Destructive else ButtonKind.Primary,
            )
        }
        val cancel: @Composable (Modifier) -> Unit = {
            OnvoButton(cancelTitle, onDismiss, it, kind = ButtonKind.Secondary)
        }
        val isStacked = LocalDensity.current.fontScale > 1.3f || maxOf(confirmTitle.length, cancelTitle.length) > 14
        if (isStacked) {
            Column(Modifier.padding(top = OnvoSpacing.sm), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                confirm(Modifier.fillMaxWidth())
                cancel(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.padding(top = OnvoSpacing.sm), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                cancel(Modifier.weight(1f))
                confirm(Modifier.weight(1f))
            }
        }
    }
}

/** A solid card in the middle of the screen. For a question, or one short field. [label] is what TalkBack says first. */
@Composable
fun OnvoDialog(
    onDismiss: () -> Unit,
    label: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    Overlay(OverlayLayer.Page) { entry -> DialogSurface(entry, label, { dismiss() }, content) }
}

@Composable
private fun DialogSurface(
    entry: OverlayEntry,
    label: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(entry.isClosing) {
        shown.animateTo(if (entry.isClosing) 0f else 1f, if (reduceMotion) OnvoMotion.fade() else OnvoMotion.control())
        if (entry.isClosing) entry.onGone()
    }
    SystemBack(enabled = !entry.isClosing, onProgress = {}, onCancel = {}, onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = if (OnvoTheme.colors.isDark) 0.62f else 0.42f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(OnvoSpacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    if (!reduceMotion) {
                        scaleX = 0.92f + 0.08f * shown.value
                        scaleY = 0.92f + 0.08f * shown.value
                    }
                }.clip(OnvoShape.card)
                .background(OnvoTheme.colors.cardRaised)
                .pointerInput(Unit) { detectTapGestures {} }
                .focusGroup()
                .semantics {
                    paneTitle = label
                    isTraversalGroup = true
                    dismiss {
                        onDismiss()
                        true
                    }
                }.verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            content = content,
        )
    }
}
