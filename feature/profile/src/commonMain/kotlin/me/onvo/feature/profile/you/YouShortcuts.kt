package me.onvo.feature.profile.you

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.profile.bleeds

/** The ways from the own profile to everything else, in one line below its buttons. */
@Composable
internal fun YouShortcuts(
    onOpen: (YouPlace) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .bleeds(OnvoSpacing.page)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page - 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (place in YouPlace.shortcuts) Tile(place.icon, tr(place.title)) { onOpen(place) }
        Tile(OnvoIcon.Menu, tr("you.more"), onMenu)
    }
}

@Composable
private fun Tile(
    icon: OnvoIcon,
    title: String,
    onClick: () -> Unit,
) {
    val width = (84.dp * LocalDensity.current.fontScale).coerceIn(84.dp, 150.dp)
    Column(
        Modifier.width(width).pressable(onClick = onClick, shape = OnvoShape.xl).padding(vertical = 4.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp).background(OnvoTheme.colors.fill, OnvoShape.xl), contentAlignment = Alignment.Center) {
            Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.text)
        }
        Text(
            title,
            color = OnvoTheme.colors.textSecondary,
            style = OnvoTheme.type.caption,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
