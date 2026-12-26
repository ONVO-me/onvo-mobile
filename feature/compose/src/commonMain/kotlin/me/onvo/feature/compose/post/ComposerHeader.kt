package me.onvo.feature.compose.post

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Close on one side, the one thing this page is for on the other. */
@Composable
internal fun ComposerHeader(
    title: String,
    action: String,
    canAct: Boolean,
    onClose: () -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = OnvoSpacing.sm)) {
        IconButton(OnvoIcon.Close, tr("common.close"), onClose, Modifier.align(Alignment.CenterStart))
        // With large letters the button needs the place, and the page explains itself.
        if (LocalDensity.current.fontScale < 1.5f) {
            Label(
                title,
                Modifier.align(Alignment.Center).padding(horizontal = 88.dp).semantics { heading() },
                style = OnvoTheme.type.headline,
            )
        }
        OnvoButton(
            title = action,
            onClick = onAction,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = OnvoSpacing.sm),
            kind = if (canAct) ButtonKind.Primary else ButtonKind.Secondary,
            size = ButtonSize.Small,
            enabled = canAct,
        )
    }
}
