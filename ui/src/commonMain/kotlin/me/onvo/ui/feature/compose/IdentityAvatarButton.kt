package me.onvo.ui.feature.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Haptics
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import org.koin.compose.koinInject

/**
 * Matches SwiftUI `.spring(response: 0.32, dampingFraction: 0.7)`:
 * omega = 2 * pi / 0.32 ~= 19.635, stiffness = omega^2 ~= 385.5f.
 */
private val IdentitySpringSpec = spring<Float>(
    dampingRatio = 0.7f,
    stiffness = 385.5f,
)

/**
 * Tappable avatar identity switch used in Ask, ThreadDetail reply, and Story comment composers.
 *
 * Keeps both identities mounted and crossfades via opacity + scale (0.7 <-> 1.0) with a
 * 0.32 / 0.7 spring so the loaded photo never re-flashes on toggle. Displays a brand swap badge
 * at the bottom-trailing corner (automatically mirrored by Compose's RTL-aware `offset`), and
 * fires a light haptic on toggle.
 */
@Composable
fun IdentityAvatarButton(
    isAnonymous: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
) {
    val statusRepository: StatusRepository = koinInject()
    val userRepository: UserRepository = koinInject()
    val haptics: Haptics = koinInject()

    val appStatus by statusRepository.status.collectAsStateWithLifecycle()
    val currentUser by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)

    val userAvatarUrl = appStatus?.user?.avatarUrl ?: currentUser?.user?.avatarUrl
    val userName = appStatus?.user?.displayName
        ?: appStatus?.user?.username
        ?: currentUser?.user?.fullName
        ?: currentUser?.user?.username
        ?: ""
    val anonAvatarUrl = appStatus?.guestAvatarUrl

    val namedAlpha by animateFloatAsState(
        targetValue = if (isAnonymous) 0f else 1f,
        animationSpec = IdentitySpringSpec,
        label = "identityNamedAlpha",
    )
    val namedScale by animateFloatAsState(
        targetValue = if (isAnonymous) 0.7f else 1f,
        animationSpec = IdentitySpringSpec,
        label = "identityNamedScale",
    )
    val anonAlpha by animateFloatAsState(
        targetValue = if (isAnonymous) 1f else 0f,
        animationSpec = IdentitySpringSpec,
        label = "identityAnonAlpha",
    )
    val anonScale by animateFloatAsState(
        targetValue = if (isAnonymous) 1f else 0.7f,
        animationSpec = IdentitySpringSpec,
        label = "identityAnonScale",
    )

    val labelText = tr(if (isAnonymous) "compose.anon" else "compose.named")
    val switchHint = tr("compose.switchIdentity")
    val guestName = tr("guest.name")
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Button
                contentDescription = labelText
                onClick(label = switchHint) {
                    haptics.light()
                    onToggle(!isAnonymous)
                    true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.light()
                    onToggle(!isAnonymous)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Avatar(
            url = userAvatarUrl,
            name = userName,
            size = size,
            isGuest = false,
            modifier = Modifier.graphicsLayer {
                alpha = namedAlpha
                scaleX = namedScale
                scaleY = namedScale
            },
        )
        Avatar(
            url = anonAvatarUrl,
            name = guestName,
            size = size,
            isGuest = anonAvatarUrl == null,
            modifier = Modifier.graphicsLayer {
                alpha = anonAlpha
                scaleX = anonScale
                scaleY = anonScale
            },
        )

        // Compose's `offset(x, y)` mirrors automatically in RTL (unlike SwiftUI `.offset`),
        // keeping the swap badge hanging cleanly off the bottom-end corner in both LTR and RTL.
        val badgeSize = size * 0.5f
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 3.dp, y = 3.dp)
                .size(badgeSize)
                .clip(CircleShape)
                .background(OnvoColor.brand, CircleShape)
                .border(width = 1.5.dp, color = OnvoColor.systemBackground, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.arrowRightArrowLeft,
                size = size * 0.3f,
                tint = Color.White,
                contentDescription = null,
            )
        }
    }
}
