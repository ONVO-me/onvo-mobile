package me.onvo.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import me.onvo.ui.image.resolveOnvoImageUrl
import me.onvo.ui.theme.OnvoColor

/**
 * Circular avatar mirroring iOS `Avatar.swift`:
 * - Anonymous guests render a distinct theater-masks glyph on `tertiarySystemFill`.
 * - Real users load [url] via Coil 3; on failure, retries [fallbackUrl] once (e.g. when a
 *   `*_large` variant 404s) before showing the neutral person silhouette.
 * - Loading shows a clean `secondarySystemFill` fill (no spinner).
 */
@Composable
fun Avatar(
    url: String?,
    name: String,
    size: Dp = 40.dp,
    isGuest: Boolean = false,
    fallbackUrl: String? = null,
    modifier: Modifier = Modifier,
) {
    var useFallback by remember(url, fallbackUrl) { mutableStateOf(false) }
    var failed by remember(url, fallbackUrl) { mutableStateOf(false) }
    var loading by remember(url, fallbackUrl) { mutableStateOf(true) }

    val activeUrl =
        remember(url, fallbackUrl, useFallback) {
            resolveOnvoImageUrl(if (useFallback) fallbackUrl else url)
        }

    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .border(width = 1.dp, color = OnvoColor.primary.copy(alpha = 0.06f), shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isGuest -> GuestAvatarGlyph(size = size)
            activeUrl == null || failed -> PlaceholderAvatarGlyph(size = size)
            else -> {
                if (loading) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(OnvoColor.secondarySystemFill),
                    )
                }
                AsyncImage(
                    model = activeUrl,
                    contentDescription = name.ifBlank { null },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onState = { state ->
                        when (state) {
                            is AsyncImagePainter.State.Success -> {
                                loading = false
                                failed = false
                            }
                            is AsyncImagePainter.State.Error -> {
                                if (!useFallback && !fallbackUrl.isNullOrBlank() && fallbackUrl != url) {
                                    useFallback = true
                                    loading = true
                                } else {
                                    loading = false
                                    failed = true
                                }
                            }
                            else -> loading = true
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaceholderAvatarGlyph(size: Dp) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(OnvoColor.tertiarySystemFill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.AccountCircle,
            contentDescription = null,
            tint = OnvoColor.tertiaryLabel,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun GuestAvatarGlyph(size: Dp) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(OnvoColor.tertiarySystemFill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.TheaterComedy,
            contentDescription = null,
            tint = OnvoColor.secondaryLabel,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}
