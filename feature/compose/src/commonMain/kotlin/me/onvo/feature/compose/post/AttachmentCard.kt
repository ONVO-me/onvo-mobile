package me.onvo.feature.compose.post

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.shared.cards.invite.GameShareCard

/** The one thing the post carries, with what can be done to it. */
@Composable
internal fun AttachmentCard(
    attachment: Attachment,
    onRemove: () -> Unit,
    onCrop: () -> Unit,
    onChangeGame: () -> Unit,
    onShareAs: (GameShareKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (attachment) {
        Attachment.None -> Unit
        Attachment.Loading -> LoadingCard(modifier)
        is Attachment.Picture -> PictureCard(attachment, onRemove, onCrop, modifier)
        is Attachment.Game -> GameCard(attachment.ref, onRemove, onChangeGame, onShareAs, modifier)
        is Attachment.Catalog -> CatalogCard(attachment.pick, onRemove, modifier)
    }
}

@Composable
private fun LoadingCard(modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().height(200.dp).background(OnvoTheme.colors.fill, OnvoShape.xxl),
        contentAlignment = Alignment.Center,
    ) { Spinner(size = 26.dp) }
}

@Composable
private fun PictureCard(
    picture: Attachment.Picture,
    onRemove: () -> Unit,
    onCrop: () -> Unit,
    modifier: Modifier,
) {
    val label =
        tr(
            when (picture.look) {
                SavedCard.Picture.Look.Photo -> "compose.preview.photo"
                SavedCard.Picture.Look.Drawing -> "compose.preview.drawing"
                SavedCard.Picture.Look.Gif -> "compose.preview.gif"
            },
        )
    Box(
        modifier
            // A tall picture stays small enough to leave room for the words.
            .heightIn(max = 380.dp)
            .aspectRatio(picture.ratio.coerceIn(0.6f, 2.4f), matchHeightConstraintsFirst = picture.ratio < 0.95f)
            .clip(OnvoShape.xxl)
            .background(if (picture.look == SavedCard.Picture.Look.Drawing) Color.White else OnvoTheme.colors.fill)
            .artEdge(OnvoRadius.xxl),
    ) {
        AsyncImage(picture.path, label, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Row(Modifier.align(Alignment.TopEnd).padding(10.dp), Arrangement.spacedBy(8.dp)) {
            if (picture.look == SavedCard.Picture.Look.Photo) {
                IconButton(OnvoIcon.Crop, tr("compose.crop"), onCrop, surface = IconButtonSurface.GlassClear, size = 36.dp)
            }
            RemoveButton(onRemove, IconButtonSurface.GlassClear)
        }
        if (picture.look == SavedCard.Picture.Look.Gif) {
            Label(
                "GIF",
                Modifier
                    .align(
                        Alignment.BottomStart,
                    ).padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.6f), OnvoShape.sm)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = OnvoTheme.type.caption,
                color = Color.White,
            )
        }
    }
}

/** The card as it will stand in the post, and what it says. */
@Composable
private fun GameCard(
    ref: GameRef,
    onRemove: () -> Unit,
    onChange: () -> Unit,
    onShareAs: (GameShareKind) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        GameShareCard(ref, onRemove = onRemove)
        // An open room is a room and nothing else.
        if (ref.kind == GameShareKind.Room) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            ShareAs(ref.kind, onShareAs, Modifier.weight(1f))
            IconButton(OnvoIcon.SwapHorizontal, tr("feed.composer.changeGame"), onChange, surface = IconButtonSurface.Fill)
        }
    }
}

/** A recommendation, or a call for players. */
@Composable
private fun ShareAs(
    kind: GameShareKind,
    onChange: (GameShareKind) -> Unit,
    modifier: Modifier,
) {
    Row(modifier.background(OnvoTheme.colors.fill, OnvoShape.pill).padding(3.dp)) {
        for (choice in listOf(GameShareKind.Game, GameShareKind.Invite)) {
            val isOn = choice == kind
            Box(
                Modifier
                    .weight(1f)
                    .pressable(onClick = { onChange(choice) }, shape = OnvoShape.pill)
                    .background(if (isOn) OnvoTheme.colors.cardRaised else Color.Transparent, OnvoShape.pill)
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 8.dp),
                Alignment.Center,
            ) {
                Label(
                    tr(if (choice == GameShareKind.Game) "invite.as.game" else "invite.as.play"),
                    style = OnvoTheme.type.meta,
                    color = if (isOn) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun CatalogCard(
    pick: CatalogPick,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val isSong = pick.kind == CatalogKind.Song
    Row(
        modifier
            .fillMaxWidth()
            .clip(
                OnvoShape.card,
            ).background(OnvoTheme.colors.card)
            .border(1.dp, OnvoTheme.colors.hairline, OnvoShape.card)
            .padding(OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        RemoteImage(
            pick.picture,
            null,
            Modifier.size(width = 64.dp, height = if (isSong) 64.dp else 94.dp).clip(OnvoShape.md).artEdge(OnvoRadius.md),
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Row(Modifier.widthIn(max = 240.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                Icon(if (isSong) OnvoIcon.Music else OnvoIcon.Film, null, size = 14.dp, tint = OnvoTheme.colors.textTertiary)
                Label(
                    tr(if (isSong) "media.song" else "media.movie"),
                    style = OnvoTheme.type.caption,
                    color = OnvoTheme.colors.textTertiary,
                )
            }
            Text(pick.title, style = OnvoTheme.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            pick.subtitle?.let {
                Text(
                    it,
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RemoveButton(onRemove, IconButtonSurface.Fill)
    }
}

@Composable
private fun RemoveButton(
    onRemove: () -> Unit,
    surface: IconButtonSurface,
    modifier: Modifier = Modifier,
) = IconButton(OnvoIcon.Close, tr("replyModal.removeMedia"), onRemove, modifier, surface, size = 36.dp)
