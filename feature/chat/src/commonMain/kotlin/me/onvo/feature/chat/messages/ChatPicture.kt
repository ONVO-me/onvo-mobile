package me.onvo.feature.chat.messages

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatImage
import me.onvo.domain.chats.QueuedPicture

/**
 * Photo bubble inside a DM or group chat: clamped `244x316dp` frame matching iOS `ChatPicture`,
 * 30dp blur cover for stranger photos until tapped, local optimistic preview with spinner while sending.
 */
@Composable
internal fun ChatPicture(
    image: ChatImage,
    isMine: Boolean,
    isStranger: Boolean,
    isSending: Boolean,
    shape: Shape,
    loadLocalBytes: suspend (String) -> ByteArray?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var revealed by rememberSaveable(image.url, image.localFile) { mutableStateOf(false) }
    val hidden = isStranger && !isMine && !revealed
    val localBitmap by produceState<ImageBitmap?>(null, image.localFile) {
        val file = image.localFile ?: return@produceState
        val bytes = loadLocalBytes(file) ?: return@produceState
        value = withContext(Dispatchers.Default) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
    }
    val ratio = image.bubbleRatio
    Box(
        modifier
            .widthIn(min = 128.dp, max = 244.dp)
            .heightIn(min = 110.dp, max = 316.dp)
            .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
            .clip(shape)
            .background(OnvoTheme.colors.fill)
            .pressable(
                onClick = {
                    if (hidden) {
                        revealed = true
                    } else {
                        val target = image.largeUrl.ifBlank { image.url }
                        if (target.isNotBlank()) onOpen(target)
                    }
                },
                label = tr(if (hidden) "inbox.photo.reveal" else "inbox.message.photo"),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val mediaModifier = if (hidden) Modifier.fillMaxSize().blur(30.dp) else Modifier.fillMaxSize()
        when {
            localBitmap != null -> Image(localBitmap!!, null, mediaModifier, contentScale = ContentScale.Crop)
            image.url.isNotBlank() -> RemoteImage(image.url, null, mediaModifier, contentScale = ContentScale.Crop)
        }
        if (hidden) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(OnvoSpacing.md),
                ) {
                    Icon(OnvoIcon.EyeOff, null, size = 24.dp, tint = Color.White)
                    Text(
                        tr("inbox.photo.hidden"),
                        style = OnvoTheme.type.caption,
                        color = Color.White,
                    )
                }
            }
        } else if (isSending) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
            ) {
                Spinner(color = Color.White)
            }
        }
    }
}

/** Horizontal 72dp thumbnail strip of attached photos inside the composer before sending. */
@Composable
internal fun AttachedPictures(
    pictures: List<QueuedPicture>,
    isLoading: Boolean,
    loadLocalBytes: suspend (String) -> ByteArray?,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pictures.isEmpty() && !isLoading) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        items(pictures, key = { it.file }) { pic ->
            val bitmap by produceState<ImageBitmap?>(null, pic.file) {
                val bytes = loadLocalBytes(pic.file) ?: return@produceState
                value = withContext(Dispatchers.Default) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
            }
            Box(Modifier.size(72.dp)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(OnvoRadius.md))
                        .background(OnvoTheme.colors.fill),
                ) {
                    bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(22.dp)
                        .background(Color.Black.copy(alpha = 0.68f), CircleShape)
                        .pressable(onClick = { onRemove(pic.file) }, label = tr("replyModal.removeMedia"), shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OnvoIcon.Close, null, size = 12.dp, tint = Color.White)
                }
            }
        }
        if (isLoading) {
            item(key = "loading-pic") {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(OnvoRadius.md))
                        .background(OnvoTheme.colors.fill),
                    contentAlignment = Alignment.Center,
                ) {
                    Spinner(color = OnvoTheme.colors.textSecondary)
                }
            }
        }
    }
}
