package me.onvo.shared.tools.drawing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Any color there is.
 *
 * @param onPick takes the color from the drawing instead. Null hides it.
 */
@Composable
internal fun ColorSheet(
    title: String,
    initial: Color,
    onChoose: (Color) -> Unit,
    onDismiss: () -> Unit,
    onPick: (() -> Unit)? = null,
) {
    var chosen by remember { mutableStateOf(initial.toHsv()) }
    var hex by remember { mutableStateOf(initial.hex) }

    fun choose(next: Hsv) {
        chosen = next
        hex = next.color.hex
    }
    OnvoSheet(onDismiss) {
        SheetHeader(title)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            ColorField(chosen, ::choose)
            InkSlider(
                value = { chosen.hue },
                onChange = { choose(chosen.copy(hue = it)) },
                label = tr("tools.draw.hue"),
                range = 0f..360f,
                track = Brush.horizontalGradient(Rainbow),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(OnvoSize.touch).background(chosen.color, OnvoShape.lg))
                HexField(hex, Modifier.weight(1f)) { text ->
                    hex = text
                    colorOfHex(text)?.let { chosen = it.toHsv(chosen.hue) }
                }
                if (onPick != null) {
                    OnvoButton(tr("tools.draw.pick"), onPick, kind = ButtonKind.Secondary)
                }
            }
            OnvoButton(tr("tools.draw.useColor"), { onChoose(chosen.color) }, size = ButtonSize.Large, fullWidth = true)
        }
    }
}

/** Left to right gets stronger, bottom to top gets brighter, in both writing directions. */
@Composable
private fun ColorField(
    chosen: Hsv,
    onChange: (Hsv) -> Unit,
) {
    val label = tr("tools.draw.shade")
    val current by rememberUpdatedState(chosen)
    val edge = OnvoTheme.colors.artEdge
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(OnvoShape.lg)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                fun moveTo(place: Offset) = onChange(
                    current.copy(
                        saturation = (place.x / size.width).coerceIn(0f, 1f),
                        value = 1f - (place.y / size.height).coerceIn(0f, 1f),
                    ),
                )
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // The sheet must not move away under a finger that looks for a dark color.
                    down.consume()
                    moveTo(down.position)
                    drag(down.id) {
                        it.consume()
                        moveTo(it.position)
                    }
                }
            },
    ) {
        drawRect(Color.hsv(chosen.hue % 360f, 1f, 1f))
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black)))
        drawRect(edge, style = Stroke(1.dp.toPx()))
        val radius = 12.dp.toPx()
        val place =
            Offset(
                (chosen.saturation * size.width).coerceIn(radius, size.width - radius),
                ((1 - chosen.value) * size.height).coerceIn(radius, size.height - radius),
            )
        drawCircle(Color.Black.copy(alpha = 0.25f), radius + 1.dp.toPx(), place)
        drawCircle(Color.White, radius, place)
        drawCircle(chosen.color, radius - 3.dp.toPx(), place)
    }
}

@Composable
private fun HexField(
    text: String,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    val label = tr("tools.draw.hex")
    val style = OnvoTheme.type.label.copy(color = OnvoTheme.colors.text, textDirection = TextDirection.Ltr)
    BasicTextField(
        text,
        { new ->
            onChange(
                new
                    .removePrefix("#")
                    .filter { it.digitToIntOrNull(16) != null }
                    .take(6)
                    .uppercase(),
            )
        },
        modifier.semantics { contentDescription = label },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(OnvoTheme.colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        decorationBox = { field ->
            Row(
                Modifier
                    .heightIn(min = OnvoSize.touch)
                    .background(OnvoTheme.colors.fill, OnvoShape.lg)
                    .padding(horizontal = OnvoSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("#", style = style, color = OnvoTheme.colors.textTertiary)
                Box(Modifier.weight(1f)) { field() }
            }
        },
    )
}
