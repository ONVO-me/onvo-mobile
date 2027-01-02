package me.onvo.feature.compose.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.ActionSheet
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.feature.compose.parts.BackHandler
import me.onvo.feature.compose.picture.rememberPictureSource
import me.onvo.feature.compose.picture.storyBytes
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.StoryDraft
import me.onvo.platform.media.MediaKind
import me.onvo.platform.media.PickTypes
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.people.picker.PeoplePicker
import me.onvo.shared.people.picker.PeoplePickerModel
import me.onvo.shared.tools.MoviePicker
import me.onvo.shared.tools.MusicPicker
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private enum class StoryPanel { Game, Stickers, Mention, Link, Music, Movie, Ink }

/** Makes a story from photos, words or a game. */
@Composable
internal fun StoryComposerRoot(
    draft: StoryDraft,
    viewModel: StoryComposerViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val painter = rememberStoryPainter()
    val onIntent = viewModel::onIntent
    var panel by rememberSaveable { mutableStateOf<StoryPanel?>(null) }
    var writing by remember { mutableStateOf<Sticker?>(null) }
    var isReplacing by rememberSaveable { mutableStateOf(false) }
    var isTrimming by rememberSaveable { mutableStateOf(false) }
    val clipLoop = remember { StoryClipLoop() }

    DisposableEffect(clipLoop) { onDispose { clipLoop.release() } }
    LaunchedEffect(state.clip == null) { if (state.clip == null) isTrimming = false }

    val pictures =
        rememberPictureSource(
            most = if (isReplacing) 1 else state.room,
            types = if (state.roll.isEmpty && !isReplacing) PickTypes.ImagesAndVideos else PickTypes.Images,
        ) { picked ->
            if (!isReplacing && state.roll.isEmpty) {
                val video = picked.firstOrNull { it.kind == MediaKind.Video }
                if (video != null) {
                    onIntent(StoryIntent.AddVideo(video.uri))
                    return@rememberPictureSource
                }
            }
            val sources = picked.filter { it.kind == MediaKind.Image }.map { media -> suspend { storyBytes(media) } }
            if (sources.isNotEmpty()) {
                if (isReplacing) onIntent(StoryIntent.ReplacePhoto(sources.first())) else onIntent(StoryIntent.AddPhotos(sources))
            }
            isReplacing = false
        }

    LaunchedEffect(viewModel) {
        onIntent(StoryIntent.Open(draft))
        viewModel.effects.collect { effect ->
            when (effect) {
                StoryEffect.Close -> navigator.dismiss()
                StoryEffect.Sent -> {
                    haptics.tap()
                    navigator.dismiss()
                }
                is StoryEffect.Say -> toasts.error(Strings.text(effect.key))
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { clipLoop.setActive(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        clipLoop.setActive(false)
        onIntent(StoryIntent.Pause)
    }
    BackHandler {
        when {
            writing != null -> writing = null
            panel != null -> panel = null
            isTrimming -> isTrimming = false
            else -> onIntent(StoryIntent.Leave)
        }
    }

    Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) {
        StoryComposerScreen(
            state = state,
            painter = painter,
            onIntent = onIntent,
            onTool = { tool ->
                when (tool) {
                    StoryTool.Library -> {
                        isReplacing = false
                        pictures.openLibrary()
                    }
                    StoryTool.Replace -> {
                        isReplacing = true
                        pictures.openLibrary()
                    }
                    StoryTool.Camera -> {
                        isReplacing = false
                        pictures.openCamera()
                    }
                    StoryTool.Game -> panel = StoryPanel.Game
                    StoryTool.Text -> writing = Sticker(kind = Sticker.Kind.Text, text = "")
                    StoryTool.Stickers -> panel = StoryPanel.Stickers
                    StoryTool.Ink -> panel = StoryPanel.Ink
                    StoryTool.Trim -> isTrimming = !isTrimming
                    StoryTool.Plans -> navigator.present(Sheet.Membership())
                    StoryTool.ViewLive -> state.live?.let { navigator.present(Sheet.Story(it.id)) }
                }
            },
            onEdit = { if (it.kind == Sticker.Kind.Text) writing = it },
            path = viewModel::path,
            writing = writing?.id,
            hasCamera = pictures.hasCamera,
            onPresent = navigator::present,
            clipLoop = clipLoop,
            isTrimming = isTrimming,
        )
        writing?.let { sticker ->
            TextStickerEditor(
                sticker,
                rememberStoryType(),
                onDone = { done ->
                    if (done != null) onIntent(StoryIntent.PutSticker(done)) else onIntent(StoryIntent.RemoveSticker(sticker.id))
                    writing = null
                },
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
            )
        }
        if (panel == StoryPanel.Ink) {
            InkEditor(
                initial = state.decor.ink,
                painter = painter,
                onDone = {
                    onIntent(StoryIntent.SetInk(it))
                    panel = null
                },
                modifier = Modifier.background(OnvoTheme.colors.canvas).windowInsetsPadding(WindowInsets.safeDrawing),
            ) { modifier ->
                StoryStage(state, painter, {}, {}, modifier.aspectRatio(StoryPainter.SHAPE), showsWords = false, showsInk = false)
            }
        }
    }
    StoryPanels(panel, state, onIntent) { panel = it }

    if (state.asksAboutLeaving) {
        ActionSheet(
            title = tr("feed.composer.draft.title"),
            message = tr("compose.story.draft.text"),
            items =
                listOf(
                    MenuEntry(tr("feed.composer.draft.save"), OnvoIcon.Save) { onIntent(StoryIntent.SaveAndLeave) },
                    MenuEntry(
                        tr("stories.composer.discard"),
                        OnvoIcon.Trash,
                        isDestructive = true,
                    ) { onIntent(StoryIntent.DiscardAndLeave) },
                    MenuEntry(tr("stories.composer.keep"), OnvoIcon.Pencil) { onIntent(StoryIntent.KeepEditing) },
                ),
            onDismiss = { onIntent(StoryIntent.KeepEditing) },
        )
    }
    if (state.asksAboutReplacing) {
        ConfirmDialog(
            title = tr("stories.composer.replaceTitle"),
            message = tr("stories.composer.replaceBody"),
            confirmTitle = tr("stories.composer.replace"),
            onConfirm = { onIntent(StoryIntent.ReplaceLive(painter)) },
            onDismiss = { onIntent(StoryIntent.KeepLive) },
            isDestructive = true,
        )
    }
}

@Composable
private fun StoryPanels(
    panel: StoryPanel?,
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
    onPanel: (StoryPanel?) -> Unit,
) {
    val close = { onPanel(null) }
    val put: (Sticker) -> Unit = {
        onIntent(StoryIntent.PutSticker(it))
        close()
    }
    when (panel) {
        null, StoryPanel.Ink -> Unit
        StoryPanel.Game ->
            GamePicker(
                onPick = { onIntent(StoryIntent.PickGame(it)) },
                onDismiss = close,
                // A photo can name a game, and nothing else.
                allowsRooms = state.kind != SavedStory.Kind.Photo || state.roll.isEmpty,
            )
        StoryPanel.Stickers -> OnvoSheet(close) { StickerTray(onPanel) }
        StoryPanel.Mention ->
            OnvoSheet(close, SheetStyle.Tall) {
                SheetHeader(tr("compose.tool.mention"))
                val people = koinInject<PeopleRepository>()
                val follows = koinInject<FollowsRepository>()
                val scope = rememberCoroutineScope()
                val model = remember { PeoplePickerModel(scope, people, follows.relationships, state.me?.id, limit = 1) }
                val picked by model.state.collectAsStateWithLifecycle()
                LaunchedEffect(picked.picked) {
                    picked.picked.firstOrNull()?.let {
                        put(
                            Sticker(kind = Sticker.Kind.Mention, text = it.username, tint = Sticker.Tint.Lemon),
                        )
                    }
                }
                PeoplePicker(model, focusesSearch = true)
            }
        StoryPanel.Link ->
            OnvoSheet(close) {
                SheetHeader(tr("compose.sticker.link"))
                LineEditor(
                    prompt = tr("compose.sticker.link.prompt"),
                    hint = tr("compose.sticker.link.hint"),
                    isAddress = true,
                    onDone = { typed ->
                        val address = StoryLinks.address(typed)
                        if (address != null) put(Sticker(kind = Sticker.Kind.Link, text = StoryLinks.title(address), detail = address))
                    },
                    check = { StoryLinks.address(it) != null },
                )
            }
        StoryPanel.Music -> OnvoSheet(close, SheetStyle.Tall) { MusicPicker({ put(it.sticker) }, close) }
        StoryPanel.Movie -> OnvoSheet(close, SheetStyle.Tall) { MoviePicker({ put(it.sticker) }, close) }
    }
}

private val CatalogPick.sticker: Sticker
    get() =
        Sticker(
            kind = if (kind == CatalogKind.Song) Sticker.Kind.Song else Sticker.Kind.Movie,
            text = title,
            detail = subtitle,
            picture = picture,
        )

/** What can be put on a story besides words. */
@Composable
private fun StickerTray(onPick: (StoryPanel) -> Unit) {
    val tiles =
        listOf(
            Triple(StoryPanel.Mention, OnvoIcon.Mention, tr("compose.sticker.mention")),
            Triple(StoryPanel.Link, OnvoIcon.Link, tr("compose.sticker.link")),
            Triple(StoryPanel.Music, OnvoIcon.Music, tr("compose.tool.music")),
            Triple(StoryPanel.Movie, OnvoIcon.Clapper, tr("compose.tool.movie")),
        )
    SheetHeader(tr("compose.story.stickers"))
    Column(Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl), Arrangement.spacedBy(OnvoSpacing.md)) {
        for (pair in tiles.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                for ((panel, icon, title) in pair) {
                    Column(
                        Modifier
                            .weight(1f)
                            .pressable({ onPick(panel) }, shape = OnvoShape.card)
                            .background(OnvoTheme.colors.fill, OnvoShape.card)
                            .padding(vertical = OnvoSpacing.lg, horizontal = OnvoSpacing.sm),
                        Arrangement.spacedBy(OnvoSpacing.sm),
                        Alignment.CenterHorizontally,
                    ) {
                        Icon(icon, null, isSolid = true, size = 28.dp)
                        Text(title, style = OnvoTheme.type.label, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** The faces of the theme, in the size of a story. */
@Composable
internal fun rememberStoryType(): StoryType {
    val type = OnvoTheme.type
    return remember(type) {
        // Without the trim the first and the last line keep room for tall and hanging letters.
        val whole = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        StoryType(
            strong = type.title.copy(fontSize = 30.sp, lineHeight = 1.25.em, lineHeightStyle = whole),
            classic =
                type.body.copy(
                    fontFamily = FontFamily.Serif,
                    fontSize = 28.sp,
                    lineHeight = 1.3.em,
                    letterSpacing = 0.sp,
                    lineHeightStyle = whole,
                ),
            mono =
                type.body.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 24.sp,
                    lineHeight = 1.3.em,
                    letterSpacing = 0.sp,
                    lineHeightStyle = whole,
                ),
            poster =
                type.display.copy(
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                    lineHeight = 1.12.em,
                    lineHeightStyle = whole,
                ),
        )
    }
}

@Composable
internal fun rememberStoryPainter(): StoryPainter {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val type = rememberStoryType()
    return remember(measurer, type) { StoryPainter(measurer, type) }
}
