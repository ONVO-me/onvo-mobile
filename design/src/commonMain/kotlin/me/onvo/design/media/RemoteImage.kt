package me.onvo.design.media

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.decode.DataSource
import coil3.size.Scale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/** Why there is no picture to show. */
enum class ImageAbsence { Loading, Missing }

/** What stands in for a picture while it loads, and when it never comes. */
@Immutable
sealed interface ImagePlaceholder {
    /** The quiet fill of fields and skeletons. */
    data object Neutral : ImagePlaceholder

    /** Nothing at all, for pictures over something that already is a placeholder. */
    data object None : ImagePlaceholder

    /** The dark color that belongs to a title, with its first letter when there is no picture. */
    data class Tone(
        val title: String,
        val showsInitial: Boolean = true,
    ) : ImagePlaceholder

    /** The smallest stored size of the same picture, blurred. */
    data object Blur : ImagePlaceholder

    /** Neutral, with a small mark once it is clear that the picture will not come. */
    data object Photo : ImagePlaceholder
}

/**
 * A picture from the network. It fills the space it is given and is decoded for that size.
 *
 * A picture that is in memory is there in the first frame. Only pictures that had to be loaded
 * fade in. Problems that pass are tried again while the picture is on screen.
 *
 * @param url as it came from the API: absolute, or relative to the web origin.
 * @param label what TalkBack says. Null for decoration.
 * @param isCritical shows without a fade: the one large picture a screen is about.
 */
@Composable
fun RemoteImage(
    url: String?,
    label: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: ImagePlaceholder = ImagePlaceholder.Neutral,
    isCritical: Boolean = false,
    alignment: Alignment = Alignment.Center,
    colorFilter: ColorFilter? = null,
    onLoaded: ((width: Int, height: Int) -> Unit)? = null,
) {
    RemoteImage(url, label, modifier, contentScale, isCritical, alignment, colorFilter, onLoaded) { absence ->
        PlaceholderArt(placeholder, absence, url)
    }
}

/**
 * The same with a placeholder of your own. It gets all of the space.
 *
 * @param isDetailed loads enough pixels for zooming in, instead of those for the size on screen.
 */
@Composable
fun RemoteImage(
    url: String?,
    label: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    isCritical: Boolean = false,
    alignment: Alignment = Alignment.Center,
    colorFilter: ColorFilter? = null,
    onLoaded: ((width: Int, height: Int) -> Unit)? = null,
    isDetailed: Boolean = false,
    placeholder: @Composable (ImageAbsence) -> Unit,
) {
    val address = remember(url, MediaUrl.webOrigin) { MediaUrl.resolve(url) }
    val spoken =
        if (label == null) {
            Modifier
        } else {
            Modifier.semantics {
                contentDescription = label
                role = Role.Image
            }
        }
    Box(modifier.clipToBounds().then(spoken), propagateMinConstraints = true) {
        if (address == null) {
            placeholder(ImageAbsence.Missing)
        } else {
            LoadingImage(address, contentScale, isCritical, alignment, colorFilter, onLoaded, isDetailed, placeholder)
        }
    }
}

@Composable
private fun LoadingImage(
    url: String,
    contentScale: ContentScale,
    isCritical: Boolean,
    alignment: Alignment,
    colorFilter: ColorFilter?,
    onLoaded: ((Int, Int) -> Unit)?,
    isDetailed: Boolean,
    placeholder: @Composable (ImageAbsence) -> Unit,
) {
    val context = LocalPlatformContext.current
    val isStill = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val arrival = remember(url) { ImageArrival(scope) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    val request =
        remember(url, context, isStill, isDetailed, attempt) {
            imageRequest(context, url)
                .apply {
                    if (isStill) still()
                    if (isDetailed) size(ImageTarget.DETAIL_PIXELS).scale(Scale.FIT)
                }.build()
        }

    if (arrival.showsPlaceholder) placeholder(if (arrival.isMissing) ImageAbsence.Missing else ImageAbsence.Loading)
    // A new request object is a new try for the same address.
    AsyncImage(
        model = request,
        contentDescription = null,
        imageLoader = remember(context) { OnvoImages.loader(context) },
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = arrival.alpha },
        onState = { state ->
            arrival.follow(state, fades = !isCritical)
            if (state is AsyncImagePainter.State.Success) onLoaded?.invoke(state.result.image.width, state.result.image.height)
        },
        alignment = alignment,
        contentScale = contentScale,
        colorFilter = colorFilter,
    )

    if (arrival.isMissing) {
        LaunchedEffect(request) {
            delay(OnvoImages.failures.retryDelay(MediaUrl.identity(url)) ?: OnvoImages.failures.retryDelay(url) ?: return@LaunchedEffect)
            attempt++
        }
    }
}

/** The way of one picture from "not there" to "shown". */
@Stable
private class ImageArrival(
    private val scope: CoroutineScope,
) {
    private val fade = Animatable(1f)
    private var isShown by mutableStateOf(false)
    var isMissing by mutableStateOf(false)
        private set

    val alpha: Float get() = fade.value
    val showsPlaceholder: Boolean get() = !isShown

    /** Runs before the frame is drawn, so a picture from memory never blinks. */
    fun follow(
        state: AsyncImagePainter.State,
        fades: Boolean,
    ) {
        when (state) {
            // A smaller size from memory stands in while the sharp one loads.
            is AsyncImagePainter.State.Loading -> if (state.painter != null) isShown = true
            is AsyncImagePainter.State.Success -> {
                isMissing = false
                if (isShown) return
                if (!fades || state.result.dataSource == DataSource.MEMORY_CACHE) isShown = true else fadeIn()
            }
            // A blurry picture is better than none.
            is AsyncImagePainter.State.Error -> if (!isShown) isMissing = true
            AsyncImagePainter.State.Empty -> Unit
        }
    }

    private fun fadeIn() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            fade.snapTo(0f)
            fade.animateTo(1f, OnvoMotion.fade())
            isShown = true
        }
    }
}

@Composable
internal fun PlaceholderArt(
    placeholder: ImagePlaceholder,
    absence: ImageAbsence,
    url: String?,
) {
    when (placeholder) {
        ImagePlaceholder.None -> Unit
        ImagePlaceholder.Neutral -> NeutralPlaceholder()
        ImagePlaceholder.Photo -> MissingPicture(absence)
        is ImagePlaceholder.Tone ->
            CoverPlaceholder(placeholder.title, showsInitial = placeholder.showsInitial && absence == ImageAbsence.Missing)
        ImagePlaceholder.Blur -> {
            val preview = remember(url) { MediaUrl.resolve(url)?.let(MediaUrl::preview) }
            if (preview == null || absence == ImageAbsence.Missing) {
                MissingPicture(absence)
            } else {
                BlurredPreview(preview)
            }
        }
    }
}

@Composable
private fun BlurredPreview(url: String) {
    val context = LocalPlatformContext.current
    NeutralPlaceholder()
    AsyncImage(
        // The name of the exact size: the smallest file is wanted, whatever the space.
        model = remember(url, context) { imageRequest(context, url).size(PREVIEW_PIXELS).build() },
        contentDescription = null,
        imageLoader = remember(context) { OnvoImages.loader(context) },
        modifier = Modifier.fillMaxSize().blur(12.dp),
        contentScale = ContentScale.Crop,
    )
}

private const val PREVIEW_PIXELS = 96

@Composable
internal fun NeutralPlaceholder(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(OnvoTheme.colors.fill))
}

/** Keeps the place of a picture, with a small mark once it is clear that it will not come. */
@Composable
internal fun MissingPicture(
    absence: ImageAbsence,
    tint: Color = OnvoTheme.colors.textTertiary,
) {
    Box(Modifier.fillMaxSize().background(OnvoTheme.colors.fill), contentAlignment = Alignment.Center) {
        if (absence == ImageAbsence.Missing) Icon(OnvoIcon.Image, null, size = 26.dp, tint = tint)
    }
}

/** A picture of this device. Addresses from the server must not come here: they could open any file. */
@Composable
internal fun LocalImage(
    uri: String,
    label: String?,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    val spoken =
        if (label == null) {
            Modifier
        } else {
            Modifier.semantics {
                contentDescription = label
                role = Role.Image
            }
        }
    Box(modifier.clipToBounds().then(spoken), propagateMinConstraints = true) {
        LoadingImage(uri, contentScale, isCritical = false, Alignment.Center, null, null, isDetailed = false) { MissingPicture(it) }
    }
}
