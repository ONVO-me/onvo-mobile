package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoTheme

/** The three shapes of game art, as width divided by height. */
object CoverAspect {
    /** Cards, grids and lists of games. */
    const val Wide = 16f / 9f

    /** The featured hero. */
    const val Hero = 4f / 5f

    /** Rows. */
    const val Square = 1f
}

enum class CoverFit {
    /** Fills the shape and cuts what does not fit. */
    Fill,

    /** Shows all of the art, with a blurred copy behind it. For art of another shape. */
    BlurredEdges,
}

/** The faint inner edge that separates art from a background of the same tone. */
@Composable
fun Modifier.artEdge(shape: Shape): Modifier = border(0.5.dp, OnvoTheme.colors.artEdge, shape)

@Composable
fun Modifier.artEdge(radius: Dp): Modifier = artEdge(RoundedCornerShape(radius))

/**
 * Game art with the faint edge that every cover has. It takes the width it is given and derives its
 * height. Without art it shows the first letter of the title on a dark tone that belongs to it.
 *
 * @param title the name of the game, for the placeholder. The cover itself is silent for TalkBack:
 *   the title stands next to it.
 * @param modifier comes before the clip, so `Modifier.coverSource(…)` of the navigation belongs here.
 * @param overlay progress, a live mark or a badge on top of the art, inside its corners.
 */
@Composable
fun CoverImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    aspect: Float = CoverAspect.Wide,
    radius: Dp = OnvoRadius.xl,
    fit: CoverFit = CoverFit.Fill,
    isCritical: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(radius)
    Box(modifier.aspectRatio(aspect).clip(shape)) {
        if (fit == CoverFit.BlurredEdges) {
            CoverBackdrop(url, title, Modifier.matchParentSize())
            RemoteImage(url, null, Modifier.matchParentSize(), ContentScale.Fit, ImagePlaceholder.Tone(title), isCritical)
        } else {
            RemoteImage(url, null, Modifier.matchParentSize(), ContentScale.Crop, ImagePlaceholder.Tone(title), isCritical)
        }
        Box(Modifier.matchParentSize().artEdge(shape))
        overlay?.invoke(this)
    }
}

/** The cover of a game in one of the shapes of [CoverAspect]. */
@Composable
fun GameCover(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    aspect: Float = CoverAspect.Wide,
    radius: Dp = OnvoRadius.xl,
    isCritical: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) = CoverImage(url, title, modifier, aspect, radius, CoverFit.Fill, isCritical, overlay)

/**
 * A soft, dark copy of a cover to put behind it: the player's loading screen, a page header, art
 * that does not fill its frame. Fills the space it is given.
 */
@Composable
fun CoverBackdrop(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    blur: Dp = 28.dp,
    shade: Float = 0.32f,
) {
    Box(
        modifier.fillMaxSize().clipToBounds().drawWithContent {
            drawContent()
            drawRect(Color.Black, alpha = shade)
        },
    ) {
        BlurredArt(url, title, Modifier.matchParentSize(), blur)
    }
}

/** Without it a large cover without art is a flat, dead area. */
private val LightFromAbove = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0f)))

/** What a cover looks like without art. It is dark in both themes, like most game art. */
@Composable
fun CoverPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
    showsInitial: Boolean = true,
) {
    val initial = if (showsInitial) CoverTone.initial(title) else null
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(CoverTone.of(title).color)
            .background(LightFromAbove)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (initial != null) {
            val side = minOf(maxWidth, maxHeight).let { if (it == Dp.Infinity) 48.dp else it }
            Text(
                initial,
                color = Color.White.copy(alpha = 0.34f),
                style =
                    OnvoTheme.type.title.copy(
                        fontSize = with(LocalDensity.current) { (side * 0.42f).toSp() },
                        lineHeight = with(LocalDensity.current) { (side * 0.5f).toSp() },
                    ),
            )
        }
    }
}

/** A blur hides all detail, so a thumbnail is enough. Where the system cannot blur, the thumbnail is stretched. */
@Composable
private fun BlurredArt(
    url: String?,
    title: String,
    modifier: Modifier,
    blur: Dp,
) {
    RemoteImage(
        url = MediaUrl.resolve(url)?.let { MediaUrl.preview(it) ?: it },
        label = null,
        // Hides the edges, where the blur runs out of picture.
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = 1.15f
                    scaleY = 1.15f
                }.blur(blur),
        placeholder = ImagePlaceholder.Tone(title, showsInitial = false),
    )
}
