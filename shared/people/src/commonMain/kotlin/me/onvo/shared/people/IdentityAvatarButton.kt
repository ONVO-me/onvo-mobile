package me.onvo.shared.people

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author

/**
 * The own face as the switch between writing under one's name and writing as a guest. It turns into
 * the mask, and the field beside it says in words what that means.
 */
@Composable
fun IdentityAvatarButton(
    me: Author?,
    isAnonymous: Boolean,
    onChange: (isAnonymous: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val colors = OnvoTheme.colors
    val mask by animateFloatAsState(if (isAnonymous) 1f else 0f, OnvoMotion.control())
    val name = tr("feed.thread.replyAs")
    val state = tr(if (isAnonymous) "compose.anon" else "compose.named")
    Box(
        modifier
            .defaultMinSize(OnvoSize.touch, OnvoSize.touch)
            .pressable(
                onClick = { onChange(!isAnonymous) },
                label = tr("compose.switchIdentity"),
                haptic = Haptic.Tap,
            ).semantics {
                contentDescription = name
                stateDescription = state
            },
        Alignment.Center,
    ) {
        Box(Modifier.clearAndSetSemantics {}) {
            // Both faces stay, so that the photo is there at once on the way back.
            Avatar(me?.avatarUrl, me?.name.orEmpty(), Modifier.shown { 1f - mask }, size)
            Avatar(null, "", Modifier.shown { mask }, size, isGuest = true)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .background(colors.canvas, CircleShape)
                    .padding(2.dp)
                    .size(size * 0.46f)
                    .background(colors.action, CircleShape),
                Alignment.Center,
            ) { Icon(OnvoIcon.Shuffle, null, size = size * 0.3f, tint = colors.onAction) }
        }
    }
}

private fun Modifier.shown(share: () -> Float) = graphicsLayer {
    val part = share().coerceIn(0f, 1f)
    alpha = part
    scaleX = 0.7f + 0.3f * part
    scaleY = scaleX
}
