package me.onvo.shared.tools.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.GameCover
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogKind

/** What is attached, as it will look, with a button that takes it off. */
@Composable
fun AttachmentPreview(
    attachment: ComposerAttachment,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    when (attachment) {
        is ComposerAttachment.Picture -> PicturePreview(attachment, onRemove, modifier)
        is ComposerAttachment.Game ->
            RowPreview(
                title = attachment.ref.title ?: tr("invite.as.game"),
                detail = attachment.ref.creator?.let { OnvoFormat.leftToRight("@$it") } ?: tr("invite.as.game"),
                onRemove = onRemove,
                modifier = modifier,
            ) {
                GameCover(
                    attachment.ref.image,
                    attachment.ref.title.orEmpty(),
                    Modifier.size(width = 84.dp, height = 47.dp),
                    CoverAspect.Wide,
                    OnvoRadius.md,
                )
            }
        is ComposerAttachment.Catalog -> {
            val isSong = attachment.pick.kind == CatalogKind.Song
            RowPreview(attachment.pick.title, attachment.pick.subtitle, onRemove, modifier) {
                RemoteImage(
                    attachment.pick.picture,
                    null,
                    Modifier.size(width = 52.dp, height = if (isSong) 52.dp else 76.dp).clip(OnvoShape.md).artEdge(OnvoRadius.md),
                )
            }
        }
    }
}

/** Holds the place while a picture is read or a GIF is on its way. */
@Composable
fun AttachmentPlaceholder(modifier: Modifier = Modifier) {
    Box(modifier.size(120.dp).background(OnvoTheme.colors.fill, OnvoShape.xl), Alignment.Center) { Spinner() }
}

@Composable
private fun PicturePreview(
    picture: ComposerAttachment.Picture,
    onRemove: (() -> Unit)?,
    modifier: Modifier,
) {
    val label =
        tr(
            when (picture.kind) {
                ComposerAttachment.Kind.Photo -> "media.photo"
                ComposerAttachment.Kind.Drawing -> "composer.drawing"
                ComposerAttachment.Kind.Gif -> "composer.gif.name"
            },
        )
    var ratio by remember(picture) { mutableFloatStateOf(1f) }
    Box(
        modifier
            // Small enough to leave room for the words and the keyboard.
            .heightIn(max = 200.dp)
            .aspectRatio(ratio, matchHeightConstraintsFirst = true)
            .clip(OnvoShape.xl)
            .background(if (picture.kind == ComposerAttachment.Kind.Drawing) Color.White else OnvoTheme.colors.fill)
            .artEdge(OnvoRadius.xl),
    ) {
        AsyncImage(
            model = picture.file,
            contentDescription = label,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            onSuccess = {
                val image = it.result.image
                if (image.width > 0 && image.height > 0) ratio = (image.width.toFloat() / image.height).coerceIn(0.6f, 1.7f)
            },
        )
        if (onRemove != null) {
            RemoveButton(onRemove, IconButtonSurface.GlassClear, Modifier.align(Alignment.TopEnd).padding(2.dp))
        }
    }
}

@Composable
private fun RowPreview(
    title: String,
    detail: String?,
    onRemove: (() -> Unit)?,
    modifier: Modifier,
    art: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.xl).padding(OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        art()
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Label(detail, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
        if (onRemove != null) RemoveButton(onRemove, IconButtonSurface.Plain)
    }
}

@Composable
private fun RemoveButton(
    onRemove: () -> Unit,
    surface: IconButtonSurface,
    modifier: Modifier = Modifier,
) = IconButton(OnvoIcon.Close, tr("replyModal.removeMedia"), onRemove, modifier, surface, size = 32.dp)
