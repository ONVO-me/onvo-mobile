package me.onvo.design.media

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.request.SuccessResult
import coil3.size.Scale
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.SystemBack
import me.onvo.design.controls.ToastCenter
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.platform.media.PhotoCrop
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.media.PickedMedia
import me.onvo.platform.media.PlatformMedia
import me.onvo.platform.media.PreparedPhoto

/**
 * Fits a photo into a shape, full screen. What is inside the frame is what the caller gets, ready to
 * be sent. The screen works with a smaller copy; the result is cut out of the original.
 *
 * @param shapes more than one lets the person choose. The first one is where it starts.
 */
@Composable
fun ImageCropper(
    media: PickedMedia,
    shapes: List<CropShape>,
    spec: PhotoSpec,
    onDone: (PreparedPhoto) -> Unit,
    onCancel: () -> Unit,
) {
    FullScreenWindow(showsBars = false, onDismiss = onCancel) {
        OnvoTheme(isDark = true, language = LocalLanguage.current, reduceMotion = LocalReduceMotion.current) {
            OnvoSheetHost(Modifier.background(Color.Black), toasts = remember { ToastCenter() }) {
                SystemBack(enabled = true, onProgress = {}, onCancel = {}, onBack = onCancel)
                CropLoader(media, shapes, spec, onDone, onCancel)
            }
        }
    }
}

private sealed interface CropPicture {
    data object Loading : CropPicture

    data object Missing : CropPicture

    class Ready(
        val bitmap: ImageBitmap,
    ) : CropPicture
}

@Composable
private fun CropLoader(
    media: PickedMedia,
    shapes: List<CropShape>,
    spec: PhotoSpec,
    onDone: (PreparedPhoto) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val failed = tr("settings.profileForm.cropError")
    var isWorking by remember { mutableStateOf(false) }
    val picture by produceState<CropPicture>(CropPicture.Loading, media, context) {
        value = loadForCrop(context, media)?.let(CropPicture::Ready) ?: CropPicture.Missing
    }
    when (val ready = picture) {
        CropPicture.Loading ->
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { Spinner(size = 28.dp, color = Color.White) }
        CropPicture.Missing ->
            Box(Modifier.fillMaxSize()) {
                Gone()
                IconButton(
                    OnvoIcon.Close,
                    tr("common.close"),
                    onCancel,
                    Modifier.safeDrawingPadding().padding(OnvoSpacing.md),
                    surface = IconButtonSurface.Fill,
                )
            }
        is CropPicture.Ready ->
            CropScreen(
                picture = ready.bitmap,
                shapes = shapes,
                isWorking = isWorking,
                onUse = { crop ->
                    if (!isWorking) {
                        isWorking = true
                        scope.launch {
                            val result = PlatformMedia.files.preparePhoto(media, spec, crop)
                            isWorking = false
                            when (result) {
                                is AppResult.Success -> onDone(result.value)
                                is AppResult.Failure -> toasts.error(failed)
                            }
                        }
                    }
                },
                onCancel = onCancel,
            )
    }
}

/** A copy that is large enough for the screen and never larger than the graphics chip can draw. */
private suspend fun loadForCrop(
    context: PlatformContext,
    media: PickedMedia,
): ImageBitmap? {
    val request =
        imageRequest(context, media.uri)
            .size(CROP_PIXELS)
            .scale(Scale.FIT)
            .still()
            .readable()
            .build()
    return (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image?.toPixels()
}

private const val CROP_PIXELS = 2048

@Composable
internal fun CropScreen(
    picture: ImageBitmap,
    shapes: List<CropShape>,
    isWorking: Boolean,
    onUse: (PhotoCrop) -> Unit,
    onCancel: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val state =
        remember(picture) {
            CropState(Size(picture.width.toFloat(), picture.height.toFloat()), shapes.firstOrNull() ?: CropShape.Free)
        }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CropCanvas(picture, state, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(OnvoIcon.Close, tr("common.close"), onCancel, surface = IconButtonSurface.GlassClear)
                Text(
                    tr("settings.profileForm.crop"),
                    Modifier.weight(1f).semantics { heading() },
                    style = OnvoTheme.type.headline,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                IconButton(
                    OnvoIcon.Rotate,
                    tr("media.rotate"),
                    onClick = {
                        state.turn()
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    },
                    surface = IconButtonSurface.GlassClear,
                )
            }
            Spacer(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm)
                    // The frame uses the space between the bars.
                    .onGloballyPositioned { state.layOut(it.boundsInRoot()) },
            )
            if (shapes.size > 1) ShapeChoice(shapes, state)
            OnvoButton(
                tr("settings.profileForm.usePhoto"),
                onClick = { onUse(state.crop()) },
                modifier = Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.lg).widthIn(max = 420.dp),
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = isWorking,
            )
        }
    }
}

@Composable
private fun ShapeChoice(
    shapes: List<CropShape>,
    state: CropState,
) {
    Row(Modifier.padding(horizontal = OnvoSpacing.page), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
        for (shape in shapes) {
            val isOn = state.shape == shape
            Box(
                Modifier
                    .clip(OnvoShape.pill)
                    .selectable(isOn, role = Role.RadioButton) { state.choose(shape) }
                    .heightIn(min = OnvoSize.touch)
                    .padding(vertical = 6.dp)
                    .background(if (isOn) Color.White else Color.White.copy(alpha = 0.12f), OnvoShape.pill)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(shape.title(), style = OnvoTheme.type.label, color = if (isOn) Color.Black else Color.White, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CropShape.title(): String = when (this) {
    CropShape.Round -> tr("media.shape.round")
    CropShape.Square -> tr("media.shape.square")
    CropShape.Free -> tr("media.shape.free")
    is CropShape.Ratio ->
        "\u2066" +
            when (aspect) {
                4f / 5f -> "4:5"
                9f / 16f -> "9:16"
                16f / 9f -> "16:9"
                10f / 3f -> "10:3"
                else -> "${(aspect * 100).toInt() / 100f}:1"
            } + "\u2069"
}

@Composable
private fun CropCanvas(
    picture: ImageBitmap,
    state: CropState,
    modifier: Modifier,
) {
    val label = tr("settings.profileForm.crop")
    val zoomIn = tr("media.zoomIn")
    val zoomOut = tr("media.zoomOut")
    val reach = with(LocalDensity.current) { 28.dp.toPx() }
    val smallest = with(LocalDensity.current) { 72.dp.toPx() }
    val grid by animateFloatAsState(if (state.isMoving) 1f else 0f, OnvoMotion.fade())
    Canvas(
        modifier
            .semantics {
                contentDescription = label
                role = Role.Image
                customActions =
                    listOf(
                        CustomAccessibilityAction(zoomIn) { true.also { state.zoom(1.25f) } },
                        CustomAccessibilityAction(zoomOut) { true.also { state.zoom(0.8f) } },
                    )
            }.pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val handle = state.handle(down.position, reach)
                    state.isMoving = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            val pan = event.calculatePan()
                            if (handle != null && event.changes.size == 1) {
                                state.resize(handle, pan, smallest)
                            } else {
                                val middle = event.calculateCentroid()
                                if (middle != Offset.Unspecified) state.move(middle, pan, event.calculateZoom())
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } finally {
                        state.isMoving = false
                    }
                }
            },
    ) {
        if (state.frame.isEmpty) return@Canvas
        drawPicture(picture, state)
        drawFrame(state, grid)
    }
}

private fun DrawScope.drawPicture(
    picture: ImageBitmap,
    state: CropState,
) {
    val width = picture.width.toFloat()
    val height = picture.height.toFloat()
    withTransform({
        translate(state.place.origin.x, state.place.origin.y)
        scale(state.place.zoom, state.place.zoom, Offset.Zero)
        when (state.quarterTurns) {
            1 -> translate(0f, width)
            2 -> translate(width, height)
            3 -> translate(height, 0f)
        }
        rotate(-90f * state.quarterTurns, Offset.Zero)
    }) {
        drawImage(
            picture,
            dstSize = IntSize(picture.width, picture.height),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** Darkens what will be cut off. The thirds help to place a face while the picture moves. */
private fun DrawScope.drawFrame(
    state: CropState,
    grid: Float,
) {
    val frame = state.frame
    val corner =
        when (state.shape) {
            CropShape.Round -> frame.width / 2
            CropShape.Free -> 0f
            else -> 14.dp.toPx()
        }
    val hole = Path().apply { addRoundRect(RoundRect(frame, CornerRadius(corner))) }
    clipPath(hole, ClipOp.Difference) { drawRect(Color.Black, alpha = 0.68f - 0.23f * grid) }
    if (grid > 0f) {
        clipPath(hole) {
            val line = Color.White.copy(alpha = 0.4f * grid)
            for (share in listOf(1f / 3, 2f / 3)) {
                val x = frame.left + frame.width * share
                val y = frame.top + frame.height * share
                drawLine(line, Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx())
                drawLine(line, Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx())
            }
        }
    }
    drawPath(hole, Color.White.copy(alpha = 0.9f), style = Stroke(1.5.dp.toPx()))
    if (state.shape == CropShape.Free) drawCorners(frame)
}

private fun DrawScope.drawCorners(frame: Rect) {
    val long = 20.dp.toPx()
    val thick = 4.dp.toPx()
    for ((corner, x, y) in listOf(
        Triple(frame.topLeft, 1, 1),
        Triple(frame.topRight, -1, 1),
        Triple(frame.bottomLeft, 1, -1),
        Triple(frame.bottomRight, -1, -1),
    )) {
        drawLine(Color.White, corner, corner + Offset(long * x, 0f), thick, StrokeCap.Round)
        drawLine(Color.White, corner, corner + Offset(0f, long * y), thick, StrokeCap.Round)
    }
}
