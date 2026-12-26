package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The buttons over a picture in the viewer. Touches between them reach the picture. */
@Composable
internal fun MediaViewerControls(
    item: MediaItem,
    position: Int,
    count: Int,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(140.dp).background(OnvoGradient.ArtTop))
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(OnvoIcon.Close, tr("common.close"), onClose, surface = IconButtonSurface.GlassClear)
                Spacer(Modifier.weight(1f))
                if (!item.isVideo) PictureActions(item)
            }
            if (count > 1) PageCount(position + 1, count, Modifier.align(Alignment.Center))
        }
        if (!item.caption.isNullOrBlank()) Caption(item.caption, item.id, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun PageCount(
    position: Int,
    count: Int,
    modifier: Modifier,
) {
    Box(
        modifier
            .heightIn(min = 32.dp)
            .glass(GlassVariant.Clear, OnvoShape.pill)
            .padding(horizontal = OnvoSpacing.md, vertical = 6.dp)
            // The page says it.
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            // Position first and total second, also in Arabic.
            "\u2066$position / $count\u2069",
            style = OnvoTheme.type.meta.copy(fontFeatureSettings = "tnum"),
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** Two lines, and all of it after a tap. */
@Composable
private fun Caption(
    text: String,
    id: String,
    modifier: Modifier,
) {
    var isOpen by remember(id) { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .background(OnvoGradient.ArtBottom)
            .clickable(remember { MutableInteractionSource() }, indication = null) { isOpen = !isOpen }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, top = 48.dp, bottom = OnvoSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .then(if (isOpen) Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()) else Modifier),
            style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
            color = Color.White,
            maxLines = if (isOpen) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
