package me.onvo.feature.stories.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.FlowLayout
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.ContentText
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.stories.logic.StoryTag
import me.onvo.feature.stories.logic.StoryText

/**
 * The caption, large when it is short. A long one scrolls instead of covering the picture.
 *
 * @param isAlone nothing else is on the card, so the words are the story.
 */
@Composable
internal fun StoryWords(
    words: StoryText,
    isAlone: Boolean,
    onPerson: (String) -> Unit,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (words.text.isNotEmpty()) {
            val scroll = rememberScrollState()
            // About seven lines. What fits is a plain text, so that taps reach the picture under it.
            val tallest = 210.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
            val isLong = scroll.maxValue in 1..<Int.MAX_VALUE
            ContentText(
                words.text,
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (isAlone) tallest * 2 else tallest)
                    .then(if (isLong) Modifier.fadedEnd { scroll.canScrollForward } else Modifier)
                    .verticalScroll(scroll, enabled = isLong),
                style = storyStyle(words.text, isAlone),
                color = Color.White,
                linkColor = OnvoTheme.colors.action,
                onMention = onPerson,
                onLink = onLink,
            )
        }
        if (words.tags.isNotEmpty()) {
            FlowLayout(alignment = Alignment.CenterHorizontally) {
                for (tag in words.tags) {
                    TagButton(tag) { if (tag is StoryTag.Person) onPerson(tag.username) else onLink(tag.raw) }
                }
            }
        }
    }
}

@Composable
private fun storyStyle(
    text: String,
    isAlone: Boolean,
): TextStyle {
    val type = OnvoTheme.type
    val style =
        when {
            text.length < 60 -> if (isAlone) type.largeTitle else type.title
            text.length < 140 -> type.title2
            else -> type.headline
        }
    return style.copy(
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        shadow = Shadow(Color.Black.copy(alpha = 0.5f), blurRadius = 16f),
    )
}

/** Shows that there is more below. */
private fun Modifier.fadedEnd(isCut: () -> Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (isCut()) drawRect(Brush.verticalGradient(0.8f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** Somebody or a page that the author put on the picture. */
@Composable
private fun TagButton(
    tag: StoryTag,
    onClick: () -> Unit,
) {
    val title = if (tag is StoryTag.Link) tag.host else tag.raw
    Row(
        Modifier
            .pressable(onClick = onClick)
            .heightIn(min = 40.dp)
            .widthIn(max = 240.dp)
            .background(Color.Black.copy(alpha = 0.5f), OnvoShape.pill)
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), OnvoShape.pill)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (tag is StoryTag.Link) OnvoIcon.Link else OnvoIcon.Person, null, size = 17.dp, tint = Color.White)
        Label(title, color = Color.White)
    }
}
