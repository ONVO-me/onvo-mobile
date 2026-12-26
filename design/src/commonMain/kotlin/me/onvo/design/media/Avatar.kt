package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoTheme

/**
 * A round face. Without a photo it shows the first letter of the name; people who ask anonymously
 * wear a mask.
 *
 * [size] is the size of the whole view. A ring takes its space from the face, so people with and
 * without a story line up. TalkBack skips the face, because the name stands next to it: a row has
 * to say in words what the ring and the live dot mean.
 *
 * @param fallbackUrl shown when [url] does not load.
 * @param isLive the person is in a game or room right now.
 * @param label what TalkBack says when the face alone is a button. Without it, [name].
 */
@Composable
fun Avatar(
    url: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    isGuest: Boolean = false,
    ring: StoryRingState = StoryRingState.None,
    isLive: Boolean = false,
    fallbackUrl: String? = null,
    label: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val face = remember(url, fallbackUrl, name, isGuest, MediaUrl.webOrigin) { AvatarFace.of(url, fallbackUrl, name, isGuest) }
    val faceSize = if (ring == StoryRingState.None) size else size - storyRingInset(size) * 2
    val behavior =
        if (onClick == null) {
            Modifier.clearAndSetSemantics {}
        } else {
            Modifier.pressable(onClick, shape = CircleShape).semantics { contentDescription = label ?: name }
        }
    Box(modifier.size(size).then(behavior), contentAlignment = Alignment.Center) {
        Box(Modifier.size(faceSize).clip(CircleShape)) {
            AvatarArt(face, name, faceSize)
            Box(Modifier.fillMaxSize().artEdge(CircleShape))
        }
        StoryRing(ring, size)
        if (ring == StoryRingState.Own) {
            AddStoryMark((size * 0.34f).coerceAtLeast(16.dp), Modifier.align(Alignment.BottomEnd))
        } else if (isLive) {
            LiveMark((size * 0.24f).coerceAtLeast(8.dp), Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun AvatarArt(
    face: AvatarFace,
    name: String,
    size: Dp,
) {
    when (face) {
        is AvatarFace.Picture ->
            RemoteImage(face.url, null, Modifier.fillMaxSize()) { absence ->
                when {
                    absence == ImageAbsence.Loading -> NeutralPlaceholder()
                    face.fallback == null -> LetterFace(name, size)
                    else ->
                        RemoteImage(face.fallback, null, Modifier.fillMaxSize()) {
                            if (it == ImageAbsence.Loading) NeutralPlaceholder() else LetterFace(name, size)
                        }
                }
            }
        is AvatarFace.Initial, AvatarFace.Person -> LetterFace(name, size)
        AvatarFace.Guest ->
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5B616E), Color(0xFF3A3F49)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(OnvoIcon.Incognito, null, isSolid = true, size = size * 0.56f, tint = Color.White.copy(alpha = 0.92f))
            }
    }
}

@Composable
private fun LetterFace(
    name: String,
    size: Dp,
) {
    val colors = OnvoTheme.colors
    Box(
        // The soft tone is see-through in the dark; faces in a stack must cover each other.
        Modifier.fillMaxSize().background(colors.canvas).background(colors.accentSoft),
        contentAlignment = Alignment.Center,
    ) {
        when (val face = AvatarFace.without(name)) {
            // The letter grows with the face, not with the text size of the system.
            is AvatarFace.Initial ->
                with(LocalDensity.current) {
                    Text(
                        face.letter,
                        color = colors.text,
                        maxLines = 1,
                        style = OnvoTheme.type.label.copy(fontSize = (size * 0.42f).toSp(), lineHeight = (size * 0.5f).toSp()),
                    )
                }
            else -> Icon(OnvoIcon.Person, null, isSolid = true, size = size * 0.52f, tint = colors.text)
        }
    }
}

/** Separates a mark or a face from what is behind it. */
internal fun Modifier.rim(
    color: Color,
    width: Dp = 2.dp,
): Modifier = drawBehind { drawCircle(color, radius = size.minDimension / 2 + width.toPx()) }

@Composable
private fun AddStoryMark(
    size: Dp,
    modifier: Modifier,
) {
    Box(
        modifier.size(size).rim(OnvoTheme.colors.canvas).background(OnvoTheme.colors.action, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OnvoIcon.Plus, null, size = size * 0.7f, tint = OnvoTheme.colors.onAction)
    }
}

@Composable
private fun LiveMark(
    size: Dp,
    modifier: Modifier,
) {
    Box(modifier.size(size).rim(OnvoTheme.colors.canvas).background(OnvoTheme.colors.ring, CircleShape))
}
