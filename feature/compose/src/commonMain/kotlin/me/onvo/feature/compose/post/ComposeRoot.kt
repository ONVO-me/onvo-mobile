package me.onvo.feature.compose.post

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.ActionSheet
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CropShape
import me.onvo.design.media.ImageCropper
import me.onvo.design.text.tr
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.feature.compose.logic.PostLength
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.parts.BackHandler
import me.onvo.feature.compose.picture.rememberPictureSource
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia
import me.onvo.platform.media.PreparedPhoto
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.people.mention.MentionEverybody
import me.onvo.shared.people.mention.rememberMentionState
import me.onvo.shared.tools.CodeEditor
import me.onvo.shared.tools.DrawingBoard
import me.onvo.shared.tools.GifPicker
import me.onvo.shared.tools.MoviePicker
import me.onvo.shared.tools.MusicPicker
import me.onvo.shared.tools.gifsAvailable
import me.onvo.shared.tools.rememberDrawingDraft
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** What lies over the composer. */
private enum class Panel { Game, Gif, Music, Movie, Drawing, Code, Crop, Drafts }

/** Writes a new post or quotes one: words, one attachment, who may see it and what it is about. */
@Composable
internal fun ComposeRoot(
    draft: ComposeDraft,
    viewModel: ComposeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    val onIntent = viewModel::onIntent

    // The untouched photo, so that a second crop can show what the first one cut off.
    var original by remember { mutableStateOf<PickedMedia?>(null) }
    val scope = rememberCoroutineScope()
    val take: (PickedMedia) -> Unit = { media ->
        original = media
        scope.launch {
            when (val photo = PlatformMedia.files.preparePhoto(media, PhotoSpec.Post)) {
                is AppResult.Success -> onIntent(photo.value.attached(SavedCard.Picture.Look.Photo))
                is AppResult.Failure -> toasts.error(Strings.text("compose.problem.picture"))
            }
        }
    }
    val pictures = rememberPictureSource { picked -> picked.firstOrNull()?.let(take) }

    LaunchedEffect(viewModel) {
        onIntent(ComposeIntent.Open(draft))
        viewModel.effects.collect { effect ->
            when (effect) {
                ComposeEffect.Close -> navigator.dismiss()
                ComposeEffect.Sent -> {
                    haptics.tap()
                    keyboard?.hide()
                    navigator.dismiss()
                }
                is ComposeEffect.Say -> toasts.error(Strings.text(effect.key))
            }
        }
    }
    val isFirstOpen = rememberFirstOpen()
    LaunchedEffect(Unit) {
        if (!isFirstOpen) return@LaunchedEffect
        draft.media.firstOrNull()?.let { given ->
            PlatformMedia.files.describe(given)?.let(take) ?: toasts.error(Strings.text("compose.problem.picture"))
            if (draft.media.size > 1) toasts.info(Strings.text("compose.onePicture"))
        }
        if (draft.startsWithPhotos) {
            pictures.openLibrary()
        } else {
            // While the page still moves in, a keyboard would make it stutter.
            delay(KEYBOARD_PAUSE)
            focus.requestFocus()
            keyboard?.show()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onIntent(ComposeIntent.Pause) }
    BackHandler { if (panel != null) panel = null else onIntent(ComposeIntent.Leave) }

    val session = koinInject<SessionStore>()
    val people = koinInject<PeopleRepository>()
    val me = state.me?.id ?: session.me?.id
    val mentions = rememberMentionState(remember(people, me) { MentionEverybody(people, emptyList(), me) })

    ComposeScreen(
        state = state,
        onIntent = onIntent,
        onTool = { tool ->
            keyboard?.hide()
            when (tool) {
                ComposerTool.Library -> pictures.openLibrary()
                ComposerTool.Camera -> pictures.openCamera()
                ComposerTool.Game -> panel = Panel.Game
                ComposerTool.Gif -> panel = Panel.Gif
                ComposerTool.Music -> panel = Panel.Music
                ComposerTool.Movie -> panel = Panel.Movie
                ComposerTool.Drawing -> panel = Panel.Drawing
                ComposerTool.Code -> panel = Panel.Code
                ComposerTool.Mention -> Unit
            }
        },
        onCrop = { panel = Panel.Crop },
        onDrafts = { panel = Panel.Drafts },
        onPlans = { navigator.present(Sheet.Membership()) },
        mentions = mentions,
        focus = focus,
        hasGifs = gifsAvailable(),
        hasCamera = pictures.hasCamera,
    )
    Panels(panel, state, original, onIntent) { panel = null }

    if (state.asksAboutLeaving) {
        ActionSheet(
            title = tr("feed.composer.draft.title"),
            message = tr("feed.composer.draft.text"),
            items =
                listOf(
                    MenuEntry(tr("feed.composer.draft.save"), OnvoIcon.Save) { onIntent(ComposeIntent.SaveAndLeave) },
                    MenuEntry(
                        tr("feed.composer.draft.discard"),
                        OnvoIcon.Trash,
                        isDestructive = true,
                    ) { onIntent(ComposeIntent.DiscardAndLeave) },
                    MenuEntry(tr("feed.composer.draft.keep"), OnvoIcon.Pencil) { onIntent(ComposeIntent.KeepWriting) },
                ),
            onDismiss = { onIntent(ComposeIntent.KeepWriting) },
        )
    }
}

@Composable
private fun Panels(
    panel: Panel?,
    state: ComposeState,
    original: PickedMedia?,
    onIntent: (ComposeIntent) -> Unit,
    onClose: () -> Unit,
) {
    // Kept while the composer is open, so that closing the board loses nothing.
    val drawing = rememberDrawingDraft()
    val add: (ComposeIntent) -> Unit = {
        onIntent(it)
        onClose()
    }
    when (panel) {
        null -> Unit
        Panel.Game -> GamePicker({ add(ComposeIntent.AttachGame(it)) }, onClose)
        Panel.Gif -> OnvoSheet(onClose, SheetStyle.Tall) { GifPicker({ add(ComposeIntent.AttachGif(it)) }, onClose) }
        Panel.Music -> OnvoSheet(onClose, SheetStyle.Tall) { MusicPicker({ add(ComposeIntent.AttachCatalog(it)) }, onClose) }
        Panel.Movie -> OnvoSheet(onClose, SheetStyle.Tall) { MoviePicker({ add(ComposeIntent.AttachCatalog(it)) }, onClose) }
        Panel.Drawing ->
            OnvoSheet(onClose, SheetStyle.Cover) {
                DrawingBoard(
                    onDone = { add(ComposeIntent.AttachPicture(it.png, SavedCard.Picture.Look.Drawing, it.width, it.height)) },
                    onClose = onClose,
                    draft = drawing,
                )
            }
        Panel.Code ->
            OnvoSheet(onClose, SheetStyle.Cover) {
                val space = PostLength.POST - state.text.trim().length - 2
                CodeEditor(
                    onDone = { snippet ->
                        onIntent(ComposeIntent.Insert(snippet.markdown))
                        onClose()
                    },
                    onClose = onClose,
                    maxLength = space.coerceAtLeast(0),
                )
            }
        Panel.Crop -> Cropper(state.attachment as? Attachment.Picture, original, add, onClose)
        Panel.Drafts ->
            OnvoSheet(onClose) {
                SheetHeader(tr("compose.drafts.title"))
                val language = Strings.language.collectAsStateWithLifecycle().value
                DraftList(
                    drafts = state.drafts,
                    ages = { OnvoFormat.relative(Instant.fromEpochMilliseconds(it), Clock.System.now(), language) },
                    onOpen = { add(ComposeIntent.OpenDraft(it.id)) },
                    onDelete = { onIntent(ComposeIntent.DeleteDraft(it.id)) },
                )
                LaunchedEffect(state.drafts.isEmpty()) { if (state.drafts.isEmpty()) onClose() }
            }
    }
}

@Composable
private fun Cropper(
    picture: Attachment.Picture?,
    original: PickedMedia?,
    onDone: (ComposeIntent) -> Unit,
    onClose: () -> Unit,
) {
    // After a restart only the prepared photo is left.
    val media by produceState(original) {
        if (value == null) value = picture?.let { PlatformMedia.files.describe("file://" + it.path) }
        if (value == null) onClose()
    }
    val photo = media ?: return
    ImageCropper(
        media = photo,
        shapes = listOf(CropShape.Free, CropShape.Square, CropShape.Post, CropShape.Ratio(16f / 9f)),
        spec = PhotoSpec.Post,
        onDone = { onDone(it.attached(SavedCard.Picture.Look.Photo)) },
        onCancel = onClose,
    )
}

private fun PreparedPhoto.attached(look: SavedCard.Picture.Look) = ComposeIntent.AttachPicture(bytes, look, width, height)

private const val KEYBOARD_PAUSE = 260L
