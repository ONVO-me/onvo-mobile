package me.onvo.shared.tools.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.media.rememberCamera
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.text.tr
import me.onvo.domain.media.GifRepository
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia
import me.onvo.shared.tools.CatalogPicker
import me.onvo.shared.tools.DrawingBoard
import me.onvo.shared.tools.GifPicker
import me.onvo.shared.tools.gifsAvailable
import me.onvo.shared.tools.rememberDrawingDraft
import org.koin.compose.koinInject

/** Opens the picker of a tool. The picked thing comes ready for the upload. */
@Stable
class AttachmentInput internal constructor(
    /** What works on this device and in this build. Games are for the caller, who knows them. */
    val tools: List<AttachmentTool>,
    /** A picture is being made ready or a GIF comes from the network. */
    val isPreparing: Boolean,
    private val onOpen: (AttachmentTool) -> Unit,
) {
    fun open(tool: AttachmentTool) = onOpen(tool)
}

/** Shows its own sheets, so call it inside of the sheet or page with the text field. */
@Composable
fun rememberAttachmentInput(onAttach: (ComposerAttachment) -> Unit): AttachmentInput {
    val latest by rememberUpdatedState(onAttach)
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val gifs = koinInject<GifRepository>()
    val failed = tr("media.pickFailed")
    var isPreparing by remember { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<AttachmentTool?>(null) }

    fun prepare(
        kind: ComposerAttachment.Kind,
        load: suspend () -> ByteArray?,
    ) {
        if (isPreparing) return
        isPreparing = true
        scope.launch {
            try {
                val bytes = load()
                if (bytes == null) toasts.error(failed) else latest(ComposerAttachment.Picture(bytes, kind))
            } finally {
                isPreparing = false
            }
        }
    }

    fun photo(media: PickedMedia) = prepare(ComposerAttachment.Kind.Photo) {
        when (val photo = PlatformMedia.files.preparePhoto(media, PhotoSpec.Message)) {
            is AppResult.Success -> photo.value.bytes
            is AppResult.Failure -> null
        }
    }

    val library = rememberPhotoPicker { photo(it.first()) }
    val camera = rememberCamera { photo(it) }
    when (sheet) {
        AttachmentTool.Gif ->
            OnvoSheet({ sheet = null }, SheetStyle.Tall) {
                SheetHeader(tr("composer.gif"))
                GifPicker(
                    onPick = { gif ->
                        sheet = null
                        prepare(ComposerAttachment.Kind.Gif) {
                            when (val file = gifs.download(gif)) {
                                is AppResult.Success -> file.value
                                is AppResult.Failure -> null
                            }
                        }
                    },
                    onClose = { sheet = null },
                    modifier = Modifier.weight(1f),
                )
            }
        AttachmentTool.Catalog ->
            OnvoSheet({ sheet = null }, SheetStyle.Tall) {
                SheetHeader(tr("composer.catalog"))
                CatalogPicker(
                    onPick = {
                        sheet = null
                        latest(ComposerAttachment.Catalog(it))
                    },
                    onClose = { sheet = null },
                    modifier = Modifier.weight(1f),
                )
            }
        AttachmentTool.Drawing ->
            OnvoSheet({ sheet = null }, SheetStyle.Cover) {
                val draft = rememberDrawingDraft()
                DrawingBoard(
                    onDone = {
                        sheet = null
                        latest(ComposerAttachment.Picture(it.png, ComposerAttachment.Kind.Drawing))
                        draft.reset()
                    },
                    onClose = { sheet = null },
                    modifier = Modifier.fillMaxSize(),
                    draft = draft,
                )
            }
        else -> Unit
    }
    val hasGifs = gifsAvailable(gifs)
    return AttachmentInput(
        tools =
            AttachmentTool.entries.filter {
                when (it) {
                    AttachmentTool.Camera -> camera.isAvailable
                    AttachmentTool.Gif -> hasGifs
                    AttachmentTool.Game -> false
                    else -> true
                }
            },
        isPreparing = isPreparing,
    ) { tool ->
        when (tool) {
            AttachmentTool.Library -> library.pick()
            AttachmentTool.Camera -> camera.takePhoto()
            else -> sheet = tool
        }
    }
}
