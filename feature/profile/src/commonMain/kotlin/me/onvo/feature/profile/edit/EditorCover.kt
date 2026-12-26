package me.onvo.feature.profile.edit

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Choice
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.CoverImage
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.people.ProfileHeader
import me.onvo.feature.profile.bleeds
import me.onvo.feature.profile.edit.EditProfileContract.Games
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.Picture
import me.onvo.feature.profile.edit.EditProfileContract.PictureBytes
import me.onvo.feature.profile.edit.EditProfileContract.State
import me.onvo.feature.profile.page.bandImage

/** The top of the profile as others will see it, with the unsaved changes. Tapping the art or the face changes it. */
@Composable
internal fun EditorCover(
    state: State,
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
    doors: EditDoors,
) {
    val name = draft.displayName.ifBlank { draft.username }
    Column(Modifier.fillMaxWidth()) {
        Band(state, draft, name, doors.onPickCover)
        val place = Modifier.pulledUp().padding(horizontal = OnvoSpacing.page)
        if (isLargeText()) {
            // Next to the face it would reach into the art.
            Column(place, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Face(state, draft, name, onIntent, doors)
                Names(draft, name)
            }
        } else {
            Row(place, Arrangement.spacedBy(OnvoSpacing.md), Alignment.Bottom) {
                Face(state, draft, name, onIntent, doors)
                Names(draft, name, Modifier.padding(bottom = OnvoSpacing.sm))
            }
        }
        if (state.photo.failed || state.cover.failed) {
            Column(Modifier.padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.md)) {
                Hint(tr("settings.profileForm.uploadError"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
                Hint(tr("editProfile.photo.rule"))
            }
        }
        Column(
            Modifier.padding(OnvoSpacing.page).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            SectionHeader(tr("editProfile.cover"))
            SegmentedPills(
                selection = draft.header,
                choices =
                    persistentListOf(
                        Choice(ProfileHeader.None, tr("editProfile.cover.none")),
                        Choice(ProfileHeader.Game, tr("editProfile.cover.game")),
                        Choice(ProfileHeader.Image, tr("editProfile.cover.photo")),
                    ),
                onSelect = {
                    if (it == ProfileHeader.Image && !state.hasCoverPhoto) {
                        doors.onPickCover()
                    } else {
                        onIntent(Intent.Header(it))
                    }
                },
                fullWidth = true,
                label = tr("editProfile.cover"),
            )
            if (draft.header == ProfileHeader.Game) GameChoice(state.games, onIntent)
        }
    }
}

@Composable
private fun Names(
    draft: ProfileDraft,
    name: String,
    modifier: Modifier = Modifier,
) {
    val lines = if (isLargeText()) 2 else 1
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(name, color = OnvoTheme.colors.text, style = OnvoTheme.type.title, maxLines = lines, overflow = TextOverflow.Ellipsis)
        val flag = draft.country?.takeIf { draft.showCountry }?.let { OnvoCountry.byCode[it]?.flag }
        Text(
            OnvoFormat.leftToRight("@${draft.username}") + flag?.let { "  $it" }.orEmpty(),
            color = OnvoTheme.colors.textSecondary,
            style = OnvoTheme.type.meta,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Band(
    state: State,
    draft: ProfileDraft,
    name: String,
    onPick: () -> Unit,
) {
    val isUploading = state.cover.isUploading
    Box(Modifier.fillMaxWidth().height(150.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !isUploading, onClick = onPick)
                // The button on it says the same.
                .clearAndSetSemantics {},
        ) {
            val pinned = (state.games as? Games.Loaded)?.let { it.pinned ?: it.all.firstOrNull() }?.takeIf { it.images.isNotEmpty() }
            val art = Modifier.fillMaxSize()
            when {
                draft.header == ProfileHeader.None -> Box(art.background(OnvoTheme.colors.fill))
                draft.header == ProfileHeader.Game && pinned != null -> RemoteImage(pinned.bandImage, null, art)
                draft.header == ProfileHeader.Image && state.cover.bytes != null -> LocalPicture(state.cover.bytes, art)
                draft.header == ProfileHeader.Image && state.account?.headerUrl != null -> RemoteImage(state.account.headerUrl, null, art)
                else -> CoverBackdrop(state.account?.avatarUrl, name, art)
            }
        }
        OnvoButton(
            title =
                tr(
                    when {
                        isUploading -> "editProfile.cover.uploading"
                        state.hasCoverPhoto -> "editProfile.cover.change"
                        else -> "editProfile.cover.upload"
                    },
                ),
            onClick = onPick,
            modifier = Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.md),
            icon = OnvoIcon.ImagePlus,
            kind = ButtonKind.Inverse,
            size = ButtonSize.Small,
            isLoading = isUploading,
        )
        state.cover.progress?.let { share ->
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(share.coerceIn(0.02f, 1f))
                    .height(3.dp)
                    .background(OnvoTheme.colors.action),
            )
        }
    }
}

@Composable
private fun Face(
    state: State,
    draft: ProfileDraft,
    name: String,
    onIntent: (Intent) -> Unit,
    doors: EditDoors,
) {
    val size by animateDpAsState(if (draft.smallAvatar) 62.dp else 86.dp, OnvoTheme.motion.control())
    var isOpen by remember { mutableStateOf(false) }
    val label = tr("settings.profileForm.changePhoto")
    val entries =
        listOfNotNull(
            MenuEntry(tr("editProfile.photo.choose"), OnvoIcon.Image, onClick = doors.onPickPhoto),
            doors.onTakePhoto?.let { MenuEntry(tr("editProfile.photo.take"), OnvoIcon.Camera, onClick = it) },
            MenuEntry(tr("editProfile.photo.remove"), OnvoIcon.Trash, isDestructive = true) { onIntent(Intent.RemovePhoto) }
                .takeIf { state.hasPhoto },
        )
    Box(
        Modifier
            .pressable(onClick = { isOpen = true }, label = label, shape = CircleShape, enabled = !state.photo.isUploading)
            .background(OnvoTheme.colors.sheet, CircleShape)
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        val picture = state.photo.bytes
        if (picture != null) {
            LocalPicture(picture, Modifier.size(size).clip(CircleShape))
        } else {
            Avatar(state.account?.avatarUrl.takeIf { draft.photo != ProfileDraft.Photo.Removed }, name, size = size)
        }
        Progress(state.photo, Modifier.size(size))
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(30.dp)
                .background(OnvoTheme.colors.text, CircleShape)
                .border(2.dp, OnvoTheme.colors.sheet, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OnvoIcon.Camera, null, isSolid = true, size = 15.dp, tint = OnvoTheme.colors.canvas)
        }
        OnvoMenu(isOpen, { isOpen = false }, entries)
    }
}

@Composable
private fun Progress(
    picture: Picture,
    modifier: Modifier,
) {
    val share = picture.progress ?: return
    Box(modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { share.coerceIn(0.03f, 1f) },
            modifier = Modifier.size(34.dp),
            color = Color.White,
            strokeWidth = 3.dp,
            trackColor = Color.White.copy(alpha = 0.3f),
        )
    }
}

@Composable
private fun GameChoice(
    games: Games,
    onIntent: (Intent) -> Unit,
) {
    when (games) {
        Games.Loading -> SkeletonBox(Modifier.fillMaxWidth().height(72.dp).skeleton())
        Games.Failed ->
            OnvoButton(
                tr("editProfile.cover.gamesError"),
                { onIntent(Intent.LoadGames) },
                icon = OnvoIcon.Refresh,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
            )
        is Games.Loaded ->
            when (games.all.size) {
                0 -> Hint(tr("editProfile.cover.noGames"))
                1 -> Unit
                else -> {
                    Hint(tr("editProfile.cover.pick"))
                    Row(
                        Modifier
                            .bleeds(OnvoSpacing.page)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = OnvoSpacing.page),
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        for (game in games.all) PinChoice(game) { onIntent(Intent.Pin(game.id)) }
                    }
                }
            }
    }
}

@Composable
private fun PinChoice(
    game: Game,
    onPin: () -> Unit,
) {
    Column(
        Modifier
            .width(128.dp)
            .pressable(onClick = onPin, label = game.title, shape = OnvoShape.lg)
            .semantics { selected = game.pinned },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CoverImage(
            game.cover,
            game.title,
            Modifier.then(if (game.pinned) Modifier.border(2.5.dp, OnvoTheme.colors.ring, OnvoShape.lg) else Modifier),
            radius = OnvoRadius.lg,
        )
        Text(game.title, color = OnvoTheme.colors.text, style = OnvoTheme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A picture that is still in the memory of the app. */
@Composable
private fun LocalPicture(
    picture: PictureBytes,
    modifier: Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(null, picture) {
        value = withContext(Dispatchers.Default) { runCatching { picture.data.decodeToImageBitmap() }.getOrNull() }
    }
    Box(modifier.background(OnvoTheme.colors.fill)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** The face stands on the edge of the art. */
private fun Modifier.pulledUp(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = 38.dp.roundToPx()
    layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
}
