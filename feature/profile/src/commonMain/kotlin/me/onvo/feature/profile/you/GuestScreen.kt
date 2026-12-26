package me.onvo.feature.profile.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.shared.posts.list.readable

/** The You tab of somebody who looks around without an account. */
@Composable
internal fun GuestScreen(
    onSignIn: () -> Unit,
    onOpen: (YouPlace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    OnvoPage(modifier, topBar = { OnvoTopBar(tr("shell.tab.you"), state = rememberTopBarState(scroll)) }) { padding ->
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(bottom = OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(tr("shell.guest.profile.title"), art = EmptyArt.Profile, message = tr("shell.guest.profile.message")) {
                OnvoButton(tr("shell.guest.signIn"), onSignIn)
            }
            GroupedSection(Modifier.readable().padding(horizontal = OnvoSpacing.page)) {
                for (place in YouPlace.guests) {
                    ActionRow(tr(place.title), { onOpen(place) }, icon = place.icon, accessory = RowAccessory.Chevron)
                }
            }
        }
    }
}
