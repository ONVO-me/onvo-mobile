package me.onvo.ui.image

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import me.onvo.ui.theme.OnvoColor

private const val ONVO_WEB_BASE = "https://onvo.me"

/** Resolves relative server image paths against `https://onvo.me` (mirroring iOS `OnvoConfig.webBaseURL`). */
fun resolveOnvoImageUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("data:")) {
        return trimmed
    }
    return if (trimmed.startsWith("/")) "$ONVO_WEB_BASE$trimmed" else "$ONVO_WEB_BASE/$trimmed"
}

/**
 * Shared Coil 3 cached image composable backed by [ConfigureOnvoImageLoader] (64 MB mem / 256 MB disk).
 * Shows a clean placeholder fill while loading instead of a jarring spinner.
 */
@Composable
fun OnvoAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: Color? = null,
    onError: (() -> Unit)? = null,
) {
    val resolvedUrl = remember(url) { resolveOnvoImageUrl(url) }
    val placeholderColor = placeholder ?: OnvoColor.secondarySystemFill
    var showPlaceholder by remember(resolvedUrl) { mutableStateOf(true) }

    Box(
        modifier =
            modifier.then(
                if (showPlaceholder) Modifier.background(placeholderColor) else Modifier,
            ),
    ) {
        if (resolvedUrl != null) {
            AsyncImage(
                model = resolvedUrl,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> showPlaceholder = false
                        is AsyncImagePainter.State.Error -> {
                            showPlaceholder = true
                            onError?.invoke()
                        }
                        else -> showPlaceholder = true
                    }
                },
            )
        }
    }
}
