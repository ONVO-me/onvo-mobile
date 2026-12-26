@file:OptIn(ExperimentalSharedTransitionApi::class)

package me.onvo.feature.projects.editors

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.design.components.FactPill
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.PillSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverPlaceholder
import me.onvo.design.media.CropShape
import me.onvo.design.media.ImageAbsence
import me.onvo.design.media.ImageCropper
import me.onvo.design.media.MediaItem
import me.onvo.design.media.PickedImage
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.Artwork
import me.onvo.domain.build.file
import me.onvo.domain.games.GameLimits
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectState
import me.onvo.platform.media.MediaKind
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia

/**
 * The cover and up to seven screenshots. Holding a picture and moving it changes the order. The menu
 * of each picture does the same without dragging.
 */
@Composable
internal fun ArtworkEditor(
    state: ProjectState,
    editor: EditorState,
    scroll: ScrollState,
    onIntent: (ProjectIntent) -> Unit,
    pictureOf: (file: String) -> String?,
) {
    val art = state.model.edits?.artwork ?: return
    val title = state.form?.let { StudioText.title(it) }.orEmpty()
    val free = GameLimits.images - art.size
    val viewer = rememberMediaViewer()
    val toasts = LocalToasts.current
    val removed = tr("studio.art.removed")
    val coverLabel = tr("studio.art.cover")
    val items =
        art.mapIndexedNotNull { index, picture ->
            val label = if (index == 0) coverLabel else tr("studio.art.screenshot", "number" to index)
            picture.url?.let { MediaItem(it, picture.key, label) }
        }
    var replacing by remember { mutableStateOf<String?>(null) }
    var cropping by remember { mutableStateOf<Crop?>(null) }
    val one = rememberPhotoPicker { picked -> cropping = Crop(picked.first(), replacing) }
    val several =
        rememberPhotoPicker(free.coerceAtLeast(1)) { picked ->
            if (picked.size == 1) cropping = Crop(picked.first(), null) else onIntent(ProjectIntent.AddPictures { prepare(picked) })
        }
    val add = {
        replacing = null
        several.pick()
    }

    ArtHeader(art.size, editor, onIntent)
    if (art.isEmpty()) {
        AddCover(!editor.isReading, add)
    } else {
        ArtTiles(art, free, title, scroll, !editor.isReading, onIntent, pictureOf, add, {
            Modifier.mediaViewerSource(viewer, it.key, OnvoRadius.lg)
        }) { picture, index ->
            pictureMenu(
                view = if (picture.url == null) null else ({ viewer.open(items, picture.key) }),
                crop = picture.file?.let(pictureOf)?.let { uri -> { cropping = Crop(photo(uri), picture.key) } },
                replace = {
                    replacing = picture.key
                    one.pick()
                },
                index = index,
                last = art.lastIndex,
                move = { onIntent(ProjectIntent.MovePicture(picture.key, it)) },
                remove = {
                    onIntent(ProjectIntent.RemovePicture(picture.key))
                    toasts.info(removed)
                },
            )
        }
    }
    cropping?.let { crop ->
        ImageCropper(
            crop.media,
            listOf(CropShape.Cover, CropShape.Free),
            PhotoSpec.GameImage,
            onDone = { photo ->
                cropping = null
                onIntent(ProjectIntent.AddPictures(crop.replacing) { listOf(photo.bytes) })
            },
            onCancel = { cropping = null },
        )
    }
}

private class Crop(
    val media: PickedMedia,
    /** The picture whose place it takes. */
    val replacing: String?,
)

private fun photo(uri: String) = PickedMedia(uri, MediaKind.Image, "image/jpeg")

/** One after another, because a photo of 48 megapixels takes a lot of memory. All or none. */
private suspend fun prepare(picked: List<PickedMedia>): List<ByteArray>? {
    val photos = mutableListOf<ByteArray>()
    for (media in picked) {
        when (val answer = PlatformMedia.files.preparePhoto(media, PhotoSpec.GameImage)) {
            is AppResult.Failure -> return null
            is AppResult.Success -> photos += answer.value.bytes
        }
    }
    return photos
}

@Composable
private fun ArtHeader(
    count: Int,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(tr("studio.art.note"), style = OnvoTheme.type.callout, color = colors.textSecondary)
        Row(Modifier.heightIn(min = 40.dp), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
            Text(
                OnvoFormat.leftToRight("$count / ${GameLimits.images}") + " · " +
                    tr("studio.art.best", "size" to OnvoFormat.leftToRight("1600 × 900")),
                Modifier.weight(1f),
                style = OnvoTheme.type.meta.tabular(),
                color = colors.textSecondary,
            )
            AnimatedVisibility(editor.undo != null, enter = motion.appear, exit = motion.disappear) {
                OnvoButton(
                    tr("studio.art.undo"),
                    { onIntent(ProjectIntent.UndoPictures) },
                    icon = OnvoIcon.Undo,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            }
        }
        if (editor.isReading) Hint(tr("studio.art.checking"), icon = OnvoIcon.Image)
        if (editor.problem != null) Hint(tr(editor.problem), icon = OnvoIcon.Alert, tone = HintTone.Danger)
    }
}

@Composable
private fun AddCover(
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val shape = RoundedCornerShape(OnvoRadius.xxl)
    Column(
        Modifier
            .fillMaxWidth()
            .pressable(onAdd, enabled = enabled, shape = shape, scale = 0.98f)
            .background(colors.fill, shape)
            .heightIn(min = 200.dp)
            .padding(OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(OnvoIcon.ImagePlus, null, size = 32.dp, tint = colors.text)
        Text(tr("studio.art.addCover"), style = OnvoTheme.type.headline, color = colors.text, textAlign = TextAlign.Center)
        Text(tr("studio.art.cover.note"), style = OnvoTheme.type.meta, color = colors.textSecondary, textAlign = TextAlign.Center)
    }
}

// Order

/** A picture in the hand. The others make room while it moves, and the order is kept when it drops. */
@Stable
private class ArtDrag {
    var key by mutableStateOf<String?>(null)
    var finger by mutableStateOf(Offset.Zero)

    /** From the finger to the corner of the picture. */
    var grip = Offset.Zero
    var size = Rect.Zero
    var target by mutableStateOf(0)
    lateinit var grid: ArtGrid

    fun start(
        key: String,
        index: Int,
        at: Offset,
    ) {
        val place = grid.place(index)
        this.key = key
        finger = at
        grip = place.topLeft - at
        size = place
        target = index
    }

    val corner: Offset get() = finger + grip
}

@Composable
private fun ArtTiles(
    art: List<Artwork>,
    free: Int,
    title: String,
    scroll: ScrollState,
    enabled: Boolean,
    onIntent: (ProjectIntent) -> Unit,
    pictureOf: (file: String) -> String?,
    onAdd: () -> Unit,
    source: @Composable (Artwork) -> Modifier,
    menu: @Composable (Artwork, Int) -> List<MenuEntry>,
) {
    val haptics = rememberHaptics()
    val drag = remember { ArtDrag() }
    val latest by rememberUpdatedState(art)
    val intent by rememberUpdatedState(onIntent)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val columns = if (isLargeText()) 1 else 2
    val held = drag.key
    // While one is in the hand, the others already stand in the new order.
    val order =
        remember(art, held, drag.target) {
            val from = art.indexOfFirst { it.key == held }
            if (from < 0) art else art.toMutableList().apply { add(drag.target.coerceIn(art.indices), removeAt(from)) }
        }
    AutoScroll(drag, scroll)
    LookaheadScope {
        Layout(
            {
                Box(Modifier.layoutId(TITLE)) {
                    PartTitle(
                        tr("studio.art.screenshots"),
                        tr("studio.art.screenshots.note") + " " + tr("projects.art.hint"),
                        Modifier.padding(top = OnvoSpacing.xl, bottom = OnvoSpacing.md),
                    )
                }
                // The place in the tree stays. Only the place on screen changes.
                for (picture in art) {
                    key(picture.key) {
                        val index = order.indexOf(picture)
                        val isHeld = picture.key == held
                        val spring = OnvoTheme.motion.layout<Rect>()
                        ArtTile(
                            picture,
                            index,
                            title,
                            isHeld,
                            enabled,
                            menu(picture, index),
                            pictureOf,
                            Modifier
                                .layoutId(picture.key)
                                .zIndex(if (isHeld) 1f else 0f)
                                .animateBounds(
                                    this@LookaheadScope,
                                    boundsTransform =
                                        BoundsTransform {
                                            _,
                                            _,
                                            ->
                                            if (isHeld) snap() else spring
                                        },
                                ).then(source(picture)),
                        )
                    }
                }
                if (free > 0) AddTile(enabled, onAdd, Modifier.layoutId(ADD))
            },
            Modifier.fillMaxWidth().pointerInput(enabled, isRtl) {
                if (!enabled) return@pointerInput

                fun fromStart(point: Offset) = if (isRtl) Offset(size.width - point.x, point.y) else point
                detectDragGesturesAfterLongPress(
                    onDragStart = { point ->
                        val at = fromStart(point)
                        val index = drag.grid.indexAt(at, latest.size)
                        if (latest.size > 1 && drag.grid.place(index).contains(at)) {
                            haptics.thud()
                            drag.start(latest[index].key, index, at)
                        }
                    },
                    onDragEnd = {
                        drag.key?.let { intent(ProjectIntent.MovePicture(it, drag.target)) }
                        drag.key = null
                    },
                    onDragCancel = { drag.key = null },
                ) { change, _ ->
                    if (drag.key == null) return@detectDragGesturesAfterLongPress
                    change.consume()
                    drag.finger = fromStart(change.position)
                    val target = drag.grid.indexAt(drag.finger, latest.size)
                    if (target != drag.target) {
                        haptics.select()
                        drag.target = target
                    }
                }
            },
        ) { parts, constraints ->
            val width = constraints.maxWidth
            val heading = parts.first { it.layoutId == TITLE }.measure(Constraints(maxWidth = width))
            val grid = ArtGrid(width.toFloat(), columns, OnvoSpacing.md.toPx(), heading.height.toFloat())
            drag.grid = grid

            fun fixed(place: Rect) = Constraints.fixed(place.width.roundToInt(), place.height.roundToInt())
            val places =
                order.mapIndexed { index, picture ->
                    val place = if (picture.key == held) Rect(drag.corner, drag.size.size) else grid.place(index)
                    parts.first { it.layoutId == picture.key }.measure(fixed(place)) to place.topLeft
                }
            val more =
                parts.firstOrNull { it.layoutId == ADD }?.let { part ->
                    val place = grid.place(order.size)
                    part.measure(fixed(place)) to place.topLeft
                }
            val count = order.size + if (more == null) 0 else 1
            layout(width, grid.height(count).roundToInt()) {
                if (count > 1) heading.placeRelative(0, grid.place(0).bottom.roundToInt())
                for ((part, corner) in places + listOfNotNull(more)) part.placeRelative(corner.x.roundToInt(), corner.y.roundToInt())
            }
        }
    }
}

/** Moves the page along when a picture is held at its upper or lower edge. */
@Composable
private fun AutoScroll(
    drag: ArtDrag,
    scroll: ScrollState,
) {
    if (drag.key == null) return
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    LaunchedEffect(drag.key) {
        while (true) {
            withFrameNanos {}
            val top = drag.corner.y - scroll.value
            val bottom = top + drag.size.height
            val speed =
                when {
                    top < 0 && scroll.canScrollBackward -> (top / edge).coerceAtLeast(-1f)
                    bottom > scroll.viewportSize && scroll.canScrollForward -> ((bottom - scroll.viewportSize) / edge).coerceAtMost(1f)
                    else -> 0f
                }
            // The finger rests, but the page moves under it.
            if (speed != 0f) drag.finger += Offset(0f, scroll.scrollBy(speed * SPEED))
        }
    }
}

@Composable
private fun ArtTile(
    picture: Artwork,
    index: Int,
    title: String,
    isHeld: Boolean,
    enabled: Boolean,
    menu: List<MenuEntry>,
    pictureOf: (file: String) -> String?,
    modifier: Modifier,
) {
    val radius = if (index == 0) OnvoRadius.xxl else OnvoRadius.lg
    val shape = RoundedCornerShape(radius)
    val lift by animateFloatAsState(if (isHeld) 1.04f else 1f, OnvoTheme.motion.control())
    val label = if (index == 0) tr("studio.art.cover") else tr("studio.art.screenshot", "number" to index)
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = lift
                    scaleY = lift
                }.then(if (isHeld) Modifier.shadow(18.dp, shape) else Modifier)
                .pressable({ isOpen = true }, tr("projects.art.actions"), enabled = enabled, shape = shape, scale = 0.98f)
                .semantics { contentDescription = label }
                .clip(shape)
                .artEdge(shape)
                .then(if (isHeld) Modifier.border(3.dp, OnvoTheme.colors.ring, shape) else Modifier),
        ) {
            ArtPicture(picture, title, pictureOf)
            if (index == 0) FactPill(tr("studio.art.cover"), Modifier.padding(OnvoSpacing.md), surface = PillSurface.OnArt)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(OnvoSpacing.sm)
                    .size(30.dp)
                    .background(Color.Black.copy(alpha = 0.62f), CircleShape),
                Alignment.Center,
            ) { Icon(OnvoIcon.More, null, size = 18.dp, tint = Color.White) }
        }
        OnvoMenu(isOpen, { isOpen = false }, menu, label)
    }
}

/** A picture of the listing, saved or still on this phone. */
@Composable
private fun ArtPicture(
    picture: Artwork,
    title: String,
    pictureOf: (file: String) -> String?,
) {
    val local = picture.file?.let(pictureOf)
    if (local != null) {
        PickedImage(photo(local), null, Modifier.fillMaxSize())
    } else {
        RemoteImage(picture.url, null, Modifier.fillMaxSize()) {
            CoverPlaceholder(title, Modifier.fillMaxSize(), showsInitial = it == ImageAbsence.Missing)
        }
    }
}

@Composable
private fun AddTile(
    enabled: Boolean,
    onAdd: () -> Unit,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val shape = RoundedCornerShape(OnvoRadius.lg)
    Column(
        modifier.pressable(onAdd, enabled = enabled, shape = shape).background(colors.fill, shape).padding(OnvoSpacing.sm),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(OnvoIcon.Plus, null, size = 24.dp, tint = colors.text)
        Text(tr("studio.art.add"), style = OnvoTheme.type.label, color = colors.text, textAlign = TextAlign.Center)
    }
}

/** Everything that can be done with one picture, also without dragging. */
@Composable
private fun pictureMenu(
    view: (() -> Unit)?,
    crop: (() -> Unit)?,
    replace: () -> Unit,
    index: Int,
    last: Int,
    move: (Int) -> Unit,
    remove: () -> Unit,
): List<MenuEntry> {
    val view = view?.let { MenuEntry(tr("studio.art.view"), OnvoIcon.Expand, onClick = it) }
    val crop = crop?.let { MenuEntry(tr("projects.art.crop"), OnvoIcon.Crop, onClick = it) }
    val cover = MenuEntry(tr("studio.art.makeCover"), OnvoIcon.Star) { move(0) }.takeIf { index > 0 }
    val earlier = MenuEntry(tr("studio.art.earlier"), OnvoIcon.ArrowUp) { move(index - 1) }.takeIf { index > 0 }
    val later = MenuEntry(tr("studio.art.later"), OnvoIcon.ArrowDown) { move(index + 1) }.takeIf { index < last }
    val replaced = MenuEntry(tr("studio.art.replace"), OnvoIcon.Refresh, onClick = replace)
    val removed = MenuEntry(tr("studio.art.remove"), OnvoIcon.Trash, isDestructive = true, startsSection = true, onClick = remove)
    return listOfNotNull(view, crop, cover, earlier, later, replaced, removed)
}

private const val TITLE = "title"
private const val ADD = "add"

/** Pixels per frame at full speed. */
private const val SPEED = 18f
