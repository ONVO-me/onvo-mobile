package me.onvo.feature.auth.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The background of the sign-in: the page itself, or a sheet over the app. */
val LocalAuthSurface = compositionLocalOf<Color?> { null }

internal val authSurface: Color
    @Composable get() = LocalAuthSurface.current ?: OnvoTheme.colors.canvas

/** Forms stay narrow on a tablet. */
internal val AuthColumn = 440.dp

/** How far a new account is. */
data class StepProgress(
    val step: Int,
    val count: Int,
)

/**
 * The page of one question: what is asked, the field, and the way on above the keyboard.
 *
 * @param onBack without it there is no arrow, because there is nothing to go back to.
 */
@Composable
fun StepPage(
    title: String,
    text: String?,
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    progress: StepProgress? = null,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(authSurface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StepBar(onBack, onClose, progress)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .widthIn(max = AuthColumn)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    Text(title, style = OnvoTheme.type.largeTitle, modifier = Modifier.semantics { heading() })
                    if (text != null) Text(text, style = OnvoTheme.type.body, color = OnvoTheme.colors.textSecondary)
                }
                content()
            }
        }
        Column(
            Modifier
                .widthIn(max = AuthColumn)
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            content = actions,
        )
    }
}

@Composable
private fun StepBar(
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    progress: StepProgress?,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp)) {
        if (onBack != null) IconButton(OnvoIcon.ArrowLeft, tr("auth.step.back"), onBack, Modifier.align(Alignment.CenterStart))
        if (progress != null) Progress(progress)
        if (onClose != null) IconButton(OnvoIcon.Close, tr("common.close"), onClose, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun BoxScope.Progress(progress: StepProgress) {
    val label = tr("auth.step.progress", "step" to progress.step, "count" to progress.count)
    Row(
        Modifier.align(Alignment.Center).clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (step in 1..progress.count) {
            val color = if (step <= progress.step) OnvoTheme.colors.ring else OnvoTheme.colors.fillPressed
            Box(Modifier.size(width = if (step == progress.step) 26.dp else 14.dp, height = 5.dp).background(color, OnvoShape.pill))
        }
    }
}

/** A quiet way out next to the main one: another account, a new code. */
@Composable
fun StepLink(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = title,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .pressable(onClick, enabled = enabled, shape = OnvoShape.md)
            .heightIn(min = OnvoSize.touch)
            .semantics(mergeDescendants = true) { if (label != title) contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = title,
            style = OnvoTheme.type.label.copy(textDecoration = TextDecoration.Underline),
            color = if (enabled) OnvoTheme.colors.text else OnvoTheme.colors.textTertiary,
        )
    }
}
