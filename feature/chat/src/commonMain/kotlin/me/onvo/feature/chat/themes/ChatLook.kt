package me.onvo.feature.chat.themes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.design.media.PhotoTone
import me.onvo.design.media.PhotoTones
import me.onvo.design.media.RemoteImage
import me.onvo.design.theme.OnvoTheme
import me.onvo.design.theme.parseHexColor
import me.onvo.domain.chats.ChatBackground
import me.onvo.domain.chats.ChatSkin

/** Every color of a conversation and the optional wallpaper image drawn behind it. */
@Immutable
data class ChatLook(
    val mine: List<Color>,
    val onMine: Color,
    val onMineSecondary: Color,
    val theirs: Color,
    val onTheirs: Color,
    val accent: Color,
    val quiet: Color,
    val ground: Color,
    val pictureUrl: String? = null,
    val isOnPicture: Boolean = false,
) {
    val mineBrush: Brush
        get() = if (mine.size <= 1) Brush.verticalGradient(listOf(mine.first(), mine.first())) else Brush.verticalGradient(mine)

    companion object {
        @Composable
        fun of(
            skin: ChatSkin?,
            background: ChatBackground? = null,
            localPhotoBytes: ByteArray? = null,
        ): ChatLook {
            val colors = OnvoTheme.colors
            val dark = colors.isDark
            val default =
                ChatLook(
                    mine = listOf(colors.action),
                    onMine = colors.onAction,
                    onMineSecondary = colors.onActionSecondary,
                    theirs = colors.bubble,
                    onTheirs = colors.text,
                    accent = colors.accent,
                    quiet = colors.textTertiary,
                    ground = colors.canvas,
                )

            // Local picked photo preview (before upload completes).
            if (localPhotoBytes != null) {
                val context = LocalPlatformContext.current
                val tones by produceState<List<PhotoTone>?>(null, localPhotoBytes, context) {
                    value = PhotoTones.fromBytes(context, localPhotoBytes)
                }
                return fromPhotoTones(tones, default, dark)
            }

            // Custom server photo wallpaper takes precedence over named themes.
            val side = background?.side(dark) ?: skin?.side(dark) ?: return default
            return fromSide(side, default)
        }

        private fun fromSide(
            side: ChatSkin.Side,
            default: ChatLook,
        ): ChatLook {
            val mineColors = side.mine.mapNotNull(::parseHexColor).ifEmpty { default.mine }
            val onMine = parseHexColor(side.onMine) ?: default.onMine
            val theirs = parseHexColor(side.theirs) ?: default.theirs
            val onTheirs = parseHexColor(side.onTheirs) ?: default.onTheirs
            val accent = parseHexColor(side.accent) ?: default.accent
            val quiet = parseHexColor(side.quiet) ?: default.quiet
            val ground = parseHexColor(side.ground) ?: default.ground
            val pictureUrl = side.image?.url?.takeIf { it.isNotBlank() }
            return ChatLook(
                mine = mineColors,
                onMine = onMine,
                onMineSecondary = onMine.copy(alpha = 0.76f),
                theirs = theirs,
                onTheirs = onTheirs,
                accent = accent,
                quiet = quiet,
                ground = ground,
                pictureUrl = pictureUrl,
                isOnPicture = pictureUrl != null,
            )
        }

        /**
         * Derives a WCAG-legible outgoing bubble color from a local photo's sampled tones,
         * matching iOS `ChatLook.fromPhoto` (`isYellow` band `0.115..0.265` -> dark ink,
         * otherwise darken until `wcagContrastToWhite >= 4.6`).
         */
        private fun fromPhotoTones(
            tones: List<PhotoTone>?,
            default: ChatLook,
            isDark: Boolean,
        ): ChatLook {
            val base =
                tones?.maxByOrNull { it.saturation * (0.4 + it.brightness * 0.6) }
                    ?: return default.copy(
                        theirs = if (isDark) Color(0xD91A1A1E) else Color(0xEBFFFFFF),
                        ground = Color.Black,
                        isOnPicture = true,
                    )
            val isYellow = base.hue in 0.115..0.265 && base.saturation >= 0.25
            val bubble: Color
            val onMine: Color
            if (isYellow) {
                bubble = PhotoTone.hsvToColor(base.hue, base.saturation.coerceIn(0.65, 0.92), 0.94)
                onMine = Color(0xFF1A1500)
            } else {
                val sat = base.saturation.coerceIn(0.45, 0.85)
                var v = base.brightness.coerceIn(0.28, 0.82)
                var rgb = PhotoTone.hsvToRgb(base.hue, sat, v)
                while (v > 0.20 && PhotoTone.wcagContrastToWhite(rgb.first, rgb.second, rgb.third) < 4.6) {
                    v -= 0.03
                    rgb = PhotoTone.hsvToRgb(base.hue, sat, v)
                }
                bubble = Color(rgb.first.toFloat(), rgb.second.toFloat(), rgb.third.toFloat(), 1f)
                onMine = Color.White
            }
            return ChatLook(
                mine = listOf(bubble),
                onMine = onMine,
                onMineSecondary = onMine.copy(alpha = 0.78f),
                theirs = if (isDark) Color(0xD91A1A1E) else Color(0xEBFFFFFF),
                onTheirs = if (isDark) Color.White else Color(0xFF111111),
                accent = bubble,
                quiet = Color.White.copy(alpha = 0.75f),
                ground = Color.Black,
                isOnPicture = true,
            )
        }
    }
}

val LocalChatLook = compositionLocalOf<ChatLook?> { null }
val LocalIsOnChatPicture = compositionLocalOf { false }

@Composable
fun ProvideChatLook(
    skin: ChatSkin?,
    background: ChatBackground? = null,
    localPhotoBytes: ByteArray? = null,
    content: @Composable () -> Unit,
) {
    val look = ChatLook.of(skin, background, localPhotoBytes)
    CompositionLocalProvider(
        LocalChatLook provides look,
        LocalIsOnChatPicture provides look.isOnPicture,
        content = content,
    )
}

/** Conversation wallpaper: solid color, server photo, or picked local photo with contrast scrim. */
@Composable
fun ChatGround(
    look: ChatLook,
    modifier: Modifier = Modifier,
    localPhotoBytes: ByteArray? = null,
) {
    val isDark = OnvoTheme.colors.isDark
    Box(modifier.background(look.ground)) {
        if (localPhotoBytes != null) {
            val bitmap by produceState<ImageBitmap?>(null, localPhotoBytes) {
                value = withContext(Dispatchers.Default) { runCatching { localPhotoBytes.decodeToImageBitmap() }.getOrNull() }
            }
            bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isDark) 0.28f else 0.12f)))
        } else if (look.pictureUrl != null) {
            RemoteImage(look.pictureUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isDark) 0.24f else 0.10f)))
        }
    }
}
