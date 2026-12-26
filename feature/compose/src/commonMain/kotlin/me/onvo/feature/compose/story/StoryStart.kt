package me.onvo.feature.compose.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The way in: a photo, the camera, words or a game. */
@Composable
internal fun StoryStart(
    room: Int,
    onLibrary: () -> Unit,
    onCamera: (() -> Unit)?,
    onText: () -> Unit,
    onGame: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(OnvoSpacing.page),
            Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            Text(
                tr("stories.newTitle"),
                Modifier.fillMaxWidth().padding(bottom = OnvoSpacing.lg).semantics { heading() },
                style = OnvoTheme.type.largeTitle,
                textAlign = TextAlign.Center,
            )
            StartRow(
                OnvoIcon.Image,
                tr("stories.composer.library"),
                trPlural("stories.composer.photosHint", room.coerceAtLeast(1)),
                onLibrary,
                isFirst = true,
            )
            if (onCamera != null) StartRow(OnvoIcon.Camera, tr("stories.composer.camera"), tr("compose.story.camera"), onCamera)
            StartRow(OnvoIcon.Text, tr("stories.composer.text"), tr("compose.story.text"), onText)
            StartRow(OnvoIcon.Games, tr("stories.composer.game"), tr("stories.composer.pickGame"), onGame)
        }
    }
}

@Composable
private fun StartRow(
    icon: OnvoIcon,
    title: String,
    detail: String,
    onClick: () -> Unit,
    isFirst: Boolean = false,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(
                onClick,
                shape = OnvoShape.card,
            ).background(colors.cardRaised, OnvoShape.card)
            .padding(OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).background(if (isFirst) colors.action else colors.fill, OnvoShape.xl), Alignment.Center) {
            Icon(icon, null, isSolid = true, size = 24.dp, tint = if (isFirst) colors.onAction else colors.text)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = OnvoTheme.type.headline)
            Text(detail, style = OnvoTheme.type.meta, color = colors.textSecondary)
        }
        Icon(OnvoIcon.ChevronRight, null, size = 16.dp, tint = colors.textTertiary)
    }
}
