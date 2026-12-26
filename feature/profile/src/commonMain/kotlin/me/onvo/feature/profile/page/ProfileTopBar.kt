package me.onvo.feature.profile.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

internal val ProfileBarHeight = 56.dp

/**
 * The bar of a profile. Over the art only its buttons float. Once the page is under it, it becomes one
 * surface of glass, together with the tabs when those have arrived below it.
 *
 * @param isCovering content is under the bar.
 * @param name shown once the person has scrolled away. Null before.
 */
@Composable
internal fun ProfileTopBar(
    isCovering: Boolean,
    name: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    tabs: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.(IconButtonSurface) -> Unit = {},
) {
    val shade by animateFloatAsState(if (isCovering) 1f else 0f, OnvoMotion.fade())
    val surface = if (isCovering) IconButtonSurface.Plain else IconButtonSurface.Glass
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = shade }.glass(shape = RectangleShape))
        Column {
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .height(ProfileBarHeight)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    IconButton(OnvoIcon.ArrowLeft, tr("common.back"), onBack, surface = surface)
                } else {
                    Spacer(Modifier.width(4.dp))
                }
                Box(Modifier.weight(1f)) {
                    // Not the one of the row around it.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !name.isNullOrEmpty(),
                        enter = fadeIn(OnvoMotion.fade()),
                        exit = fadeOut(OnvoMotion.fade()),
                    ) {
                        Text(
                            name.orEmpty(),
                            // The heading of the page says the same.
                            Modifier.clearAndSetSemantics {},
                            color = OnvoTheme.colors.text,
                            style = OnvoTheme.type.headline,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                actions(surface)
            }
            tabs?.invoke()
        }
    }
}

/** The ways out of the own profile. */
@Composable
internal fun OwnBarActions(
    surface: IconButtonSurface,
    unread: Int,
) {
    val navigator = LocalNavigator.current
    IconButton(OnvoIcon.QrCode, tr("mylink.title"), { navigator.present(Sheet.MyLink) }, surface = surface)
    IconButton(
        OnvoIcon.Bell,
        tr("shell.nav.notifications"),
        { navigator.open(Route.Notifications) },
        surface = surface,
        badge = unread,
    )
    IconButton(OnvoIcon.Settings, tr("settings.title"), { navigator.open(Route.Settings()) }, surface = surface)
}
