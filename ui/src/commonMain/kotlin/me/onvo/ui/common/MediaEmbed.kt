package me.onvo.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import me.onvo.ui.image.resolveOnvoImageUrl
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

/**
 * Renders an attached post / inbox / DM media item (mirroring iOS `MediaEmbed.swift`):
 * - Catalog embed (`movie`, `song`, `music` with [catalogTitle]) -> [CatalogLabel]
 * - Video (`video*`) -> pooled [VideoPlayerSurface] (fixes iOS `AVPlayer`-in-`body` bug)
 * - Image / drawing -> fixed-height Coil 3 image with skeleton placeholder + recoverable retry on error
 * - Rich-link fallback -> compact media chip
 */
@Composable
fun MediaEmbed(
    url: String?,
    type: String?,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 360.dp,
    catalogTitle: String? = null,
    catalogSubtitle: String? = null,
    catalogArtworkUrl: String? = null,
    externalUrl: String? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    onClickImage: ((String) -> Unit)? = null,
) {
    val normalizedType = type?.lowercase().orEmpty()
    val resolvedUrl = remember(url) { resolveOnvoImageUrl(url) }
    val isCatalog =
        catalogTitle != null &&
            (normalizedType == "movie" || normalizedType == "song" || normalizedType == "music")
    val isVideo = normalizedType.startsWith("video")
    val isImageOrVideo =
        normalizedType.startsWith("image") ||
            isVideo ||
            normalizedType == "draw" ||
            normalizedType == "drawing" ||
            (url != null && (url.startsWith("http") || url.startsWith("data:")))

    when {
        isCatalog -> {
            val safeExternal =
                externalUrl?.takeIf { it.startsWith("https://open.spotify.com/") || it.startsWith("https://") }
            CatalogLabel(
                title = catalogTitle ?: tr("notif.unavailable"),
                subtitle = catalogSubtitle,
                artworkUrl = catalogArtworkUrl,
                modifier =
                    modifier.then(
                        if (safeExternal != null && onOpenUrl != null) {
                            Modifier.clickable(role = Role.Button) { onOpenUrl(safeExternal) }
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        resolvedUrl != null && isImageOrVideo -> {
            val shape = RoundedCornerShape(OnvoRadius.lg)
            Box(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .height(if (isVideo) maxHeight * 0.7f else maxHeight)
                        .clip(shape)
                        .border(width = 1.dp, color = OnvoColor.primary.copy(alpha = 0.06f), shape = shape),
            ) {
                if (isVideo) {
                    VideoPlayerSurface(
                        url = resolvedUrl,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    RecoverableMediaImage(
                        url = resolvedUrl,
                        onClick = onClickImage?.let { cb -> { cb(resolvedUrl) } },
                    )
                }
            }
        }

        !type.isNullOrBlank() -> {
            val icon =
                when (normalizedType) {
                    "music",
                    "song" -> Icons.Rounded.MusicNote
                    "movie" -> Icons.Rounded.Movie
                    "draw",
                    "drawing" -> Icons.Rounded.Draw
                    else -> Icons.Rounded.AttachFile
                }
            val labelText = type.replaceFirstChar { it.uppercaseChar() }
            Row(
                modifier =
                    modifier
                        .clip(CircleShape)
                        .background(OnvoColor.tertiarySystemFill)
                        .then(
                            if (resolvedUrl != null && onOpenUrl != null) {
                                Modifier.clickable(role = Role.Button) { onOpenUrl(resolvedUrl) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = OnvoColor.secondaryLabel,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = labelText,
                    style = OnvoFont.caption1.copy(fontWeight = FontWeight.Medium),
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun RecoverableMediaImage(
    url: String,
    onClick: (() -> Unit)?,
) {
    var retryNonce by remember(url) { mutableIntStateOf(0) }
    var isLoading by remember(url, retryNonce) { mutableStateOf(true) }
    var isFailed by remember(url, retryNonce) { mutableStateOf(false) }

    val model = remember(url, retryNonce) { if (retryNonce == 0) url else "$url#retry=$retryNonce" }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .then(
                    if (onClick != null && !isFailed) {
                        Modifier.clickable(role = Role.Image, onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading && !isFailed) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(OnvoColor.secondarySystemFill)
                        .skeleton(),
            )
        }
        if (!isFailed) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            isLoading = false
                            isFailed = false
                        }
                        is AsyncImagePainter.State.Error -> {
                            isLoading = false
                            isFailed = true
                        }
                        else -> isLoading = true
                    }
                },
            )
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(OnvoColor.secondarySystemFill)
                        .clickable(role = Role.Button) {
                            isFailed = false
                            isLoading = true
                            retryNonce++
                        },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = OnvoColor.secondaryLabel,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.height(OnvoSpacing.xs))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = OnvoColor.brand,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = tr("common.retry"),
                        style = OnvoFont.footnote.copy(fontWeight = FontWeight.Medium),
                        color = OnvoColor.brand,
                    )
                }
            }
        }
    }
}

/**
 * Compact catalog attachment card for movies, TV shows, and songs (mirroring iOS `CatalogLabel`).
 */
@Composable
fun CatalogLabel(
    title: String,
    subtitle: String? = null,
    artworkUrl: String? = null,
    modifier: Modifier = Modifier,
) {
    val safeArtwork = artworkUrl?.takeIf { it.startsWith("https://") }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.lg))
                .background(OnvoColor.tertiarySystemFill)
                .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (safeArtwork != null) {
            AsyncImage(
                model = safeArtwork,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OnvoColor.secondaryLabel.copy(alpha = 0.10f)),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold).autoDirection(),
                color = OnvoColor.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = OnvoFont.footnote.autoDirection(),
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Quoted post embed card mirroring iOS `QuotedPost`.
 */
@Composable
fun QuotedPostCard(
    authorName: String?,
    authorUsername: String?,
    authorAvatarUrl: String?,
    isAnonymous: Boolean,
    body: String?,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(OnvoRadius.lg)
    val guestName = tr("guest.name")
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .border(width = 1.dp, color = OnvoColor.primary.copy(alpha = 0.12f), shape = shape)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(
                url = if (isAnonymous) null else authorAvatarUrl,
                name = if (isAnonymous) guestName else (authorName ?: authorUsername.orEmpty()),
                size = 20.dp,
                isGuest = isAnonymous,
            )
            if (isAnonymous) {
                Text(
                    text = guestName,
                    style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                    maxLines = 1,
                )
            } else {
                if (!authorName.isNullOrBlank()) {
                    Text(
                        text = authorName,
                        style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!authorUsername.isNullOrBlank()) {
                    Text(
                        text = "@$authorUsername",
                        style = OnvoFont.caption2,
                        color = OnvoColor.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (!body.isNullOrBlank()) {
            Text(
                text = body,
                style = OnvoFont.subheadline.autoDirection(),
                color = OnvoColor.secondaryLabel,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
