package me.onvo.feature.compose.story

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.core.text.cutTo
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Writes the words of a text sticker, right on the story. */
@Composable
internal fun TextStickerEditor(
    initial: Sticker,
    type: StoryType,
    onDone: (Sticker?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sticker by remember { mutableStateOf(initial) }
    var field by remember { mutableStateOf(TextFieldValue(initial.text, TextRange(initial.text.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val finish = { onDone(sticker.copy(text = field.text.trim()).takeIf { it.text.isNotEmpty() }) }
    Column(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f))) {
        Row(Modifier.fillMaxWidth().padding(OnvoSpacing.sm), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(
                if (sticker.hasPlate) OnvoIcon.Sticker else OnvoIcon.Text,
                tr("compose.sticker.plate"),
                { sticker = sticker.copy(hasPlate = !sticker.hasPlate) },
                surface = IconButtonSurface.GlassClear,
                isOn = sticker.hasPlate,
            )
            OnvoButton(tr("common.done"), finish, size = ButtonSize.Small)
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.xl),
            Alignment.Center,
        ) {
            val color = Color(if (sticker.hasPlate) sticker.tint.onPlate else sticker.tint.ink)
            BasicTextField(
                value = field,
                onValueChange = { new ->
                    field = if (new.text.length <= Sticker.MOST_TEXT) new else new.copy(text = new.text.cutTo(Sticker.MOST_TEXT))
                },
                modifier =
                    Modifier
                        .focusRequester(focus)
                        .then(if (sticker.hasPlate) Modifier.background(Color(sticker.tint.ink), OnvoShape.md) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .width(IntrinsicSize.Min)
                        .widthIn(min = 40.dp, max = 320.dp),
                textStyle = type.style(sticker.face).copy(color = color, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(color),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page),
            Arrangement.spacedBy(8.dp),
        ) {
            for (face in Sticker.Face.entries) {
                val isOn = face == sticker.face
                Box(
                    Modifier
                        .pressable({ sticker = sticker.copy(face = face) }, shape = OnvoShape.pill)
                        .semantics { selected = isOn }
                        .background(if (isOn) Color.White else Color.White.copy(alpha = 0.16f), OnvoShape.pill)
                        .heightIn(min = 36.dp)
                        .padding(horizontal = 14.dp),
                    Alignment.Center,
                ) {
                    Label(
                        tr("compose.face.${face.name.lowercase()}"),
                        style = type.style(face).copy(fontSize = OnvoTheme.type.meta.fontSize, lineHeight = OnvoTheme.type.meta.lineHeight),
                        color = if (isOn) Color.Black else Color.White,
                    )
                }
            }
        }
        TintRow(sticker.tint, { sticker = sticker.copy(tint = it) }, Modifier.padding(vertical = OnvoSpacing.sm))
    }
}

@Composable
internal fun TintRow(
    selected: Sticker.Tint,
    onPick: (Sticker.Tint) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.sm)) {
        for (tint in Sticker.Tint.entries) {
            val label = tr("compose.tint.${tint.name.lowercase()}")
            val isOn = tint == selected
            Box(
                Modifier
                    .pressable({ onPick(tint) }, shape = CircleShape, scale = 0.9f)
                    .semantics {
                        contentDescription = label
                        this.selected = isOn
                    }.size(44.dp),
                Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (isOn) 34.dp else 28.dp)
                        .border(if (isOn) 3.dp else 1.5.dp, Color.White.copy(alpha = if (isOn) 1f else 0.6f), CircleShape)
                        .padding(if (isOn) 5.dp else 1.5.dp)
                        .background(Color(tint.ink), CircleShape),
                )
            }
        }
    }
}

/** Draws with the finger on the picture. */
@Composable
internal fun InkEditor(
    initial: List<InkLine>,
    painter: StoryPainter,
    onDone: (List<InkLine>) -> Unit,
    modifier: Modifier = Modifier,
    stage: @Composable (Modifier) -> Unit,
) {
    val lines = remember { mutableStateListOf<InkLine>().also { it.addAll(initial) } }
    var tint by remember { mutableStateOf(Sticker.Tint.Lemon) }
    var width by remember { mutableStateOf(PenWidth.Medium) }
    var isMarker by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
            IconButton(OnvoIcon.Undo, tr("compose.ink.undo"), {
                lines.removeLastOrNull()
            }, surface = IconButtonSurface.GlassClear, enabled = lines.isNotEmpty())
            IconButton(
                OnvoIcon.Trash,
                tr("compose.ink.clear"),
                { lines.clear() },
                surface = IconButtonSurface.GlassClear,
                enabled = lines.isNotEmpty(),
            )
            Box(Modifier.weight(1f))
            OnvoButton(tr("common.done"), { onDone(lines.toList()) }, size = ButtonSize.Small)
        }
        Box(Modifier.weight(1f).padding(horizontal = OnvoSpacing.sm), Alignment.Center) {
            stage(Modifier)
            Canvas(
                Modifier.matchParentSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()

                        fun share(
                            x: Float,
                            y: Float,
                        ) = listOf((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                        lines +=
                            InkLine(tint, if (isMarker) width.units * 3 else width.units, share(down.position.x, down.position.y), isMarker)
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            // Points between two frames keep a quick line round.
                            val points =
                                change.historical.flatMap { share(it.position.x, it.position.y) } +
                                    share(change.position.x, change.position.y)
                            lines[lines.lastIndex] = lines.last().let { it.copy(points = it.points + points) }
                            change.consume()
                        } while (change.pressed)
                    }
                },
            ) { with(painter) { lines.forEach { drawInk(it) } } }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.sm),
            Alignment.CenterVertically,
        ) {
            for (choice in PenWidth.entries) {
                val label = tr(choice.textKey)
                val isOn = choice == width
                Box(
                    Modifier
                        .pressable({ width = choice }, shape = CircleShape, scale = 0.9f)
                        .semantics {
                            contentDescription = label
                            selected = isOn
                        }.size(44.dp)
                        .background(if (isOn) Color.White.copy(alpha = 0.2f) else Color.Transparent, CircleShape),
                    Alignment.Center,
                ) { Box(Modifier.size((choice.units * 1.4f).dp).background(Color.White, CircleShape)) }
            }
            Box(Modifier.weight(1f))
            OnvoButton(
                tr("compose.ink.marker"),
                { isMarker = !isMarker },
                icon = OnvoIcon.Marker,
                kind = if (isMarker) ButtonKind.Inverse else ButtonKind.Secondary,
                size = ButtonSize.Small,
            )
        }
        TintRow(tint, { tint = it }, Modifier.padding(bottom = OnvoSpacing.sm))
    }
}

private enum class PenWidth(
    val units: Float,
    val textKey: String,
) {
    Thin(4f, "compose.ink.thin"),
    Medium(9f, "compose.ink.medium"),
    Thick(18f, "compose.ink.thick"),
}

/** One line for a name or an address, in a small sheet. */
@Composable
internal fun LineEditor(
    prompt: String,
    hint: String,
    isAddress: Boolean,
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
    check: (String) -> Boolean,
) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val colors = OnvoTheme.colors
    Column(modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.md)) {
        BasicTextField(
            text,
            { text = it },
            Modifier
                .focusRequester(focus)
                .fillMaxWidth()
                .background(colors.fill, OnvoShape.xl)
                .padding(OnvoSpacing.lg),
            textStyle = OnvoTheme.type.body.copy(color = colors.text),
            singleLine = true,
            cursorBrush = SolidColor(colors.ring),
            keyboardOptions =
                KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = if (isAddress) KeyboardType.Uri else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions =
                androidx.compose.foundation.text
                    .KeyboardActions { if (check(text)) onDone(text) },
            decorationBox = { field ->
                if (text.isEmpty()) Text(prompt, style = OnvoTheme.type.body, color = colors.textTertiary)
                field()
            },
        )
        Text(hint, style = OnvoTheme.type.meta, color = colors.textSecondary)
        OnvoButton(tr("compose.sticker.add"), { onDone(text) }, fullWidth = true, size = ButtonSize.Large, enabled = check(text))
    }
}
