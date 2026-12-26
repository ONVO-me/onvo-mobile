package me.onvo.design.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

@Composable
internal fun ViewerPage(
    item: MediaItem,
    position: Int,
    count: Int,
    isCurrent: Boolean,
    showsControls: Boolean,
    pull: PullListener,
    onTap: () -> Unit,
    onAspect: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zoom = remember(item.id) { ZoomState() }
    // A page that was left starts at its normal size the next time.
    LaunchedEffect(isCurrent) { if (!isCurrent) zoom.reset() }
    val label = item.label ?: tr(if (item.isVideo) "media.video" else "media.photo")
    val place = tr("media.position", "n" to position + 1, "total" to count)
    val described =
        modifier.fillMaxSize().semantics {
            contentDescription = label
            role = Role.Image
            if (count > 1) stateDescription = place
        }
    if (item.isVideo) {
        ViewerVideo(item, isCurrent, showsControls, pull, onTap, onAspect, described)
        return
    }
    ZoomableBox(zoom, pull, onTap, described) {
        RemoteImage(
            url = item.url,
            label = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            isDetailed = true,
            onLoaded = { width, height ->
                if (width > 0 && height > 0) {
                    zoom.aspect = width.toFloat() / height
                    onAspect(zoom.aspect)
                }
            },
        ) { absence -> if (absence == ImageAbsence.Loading) Waiting() else Gone() }
    }
}

/** A spinner that only slow pictures show. */
@Composable
private fun Waiting() {
    var isLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        isLong = true
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (isLong) Spinner(size = 28.dp, color = Color.White)
    }
}

@Composable
internal fun Gone(text: String = tr("media.unavailable")) {
    val tint = OnvoTheme.colors.textSecondary
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(OnvoIcon.Image, null, size = 36.dp, tint = tint)
        Text(text, style = OnvoTheme.type.callout, color = tint)
    }
}
