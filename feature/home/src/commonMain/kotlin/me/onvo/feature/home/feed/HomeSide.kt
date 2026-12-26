package me.onvo.feature.home.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SectionHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.people.list.SuggestedPeopleSheet

/**
 * What stands between the posts on a phone, beside them where a tablet has the space: open rooms
 * and people to follow.
 */
@Composable
internal fun HomeSide(
    suggested: SuggestedPeople?,
    padding: PaddingValues,
) {
    var showsEverybody by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(HomeSide.width)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(vertical = OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        SlotContent(Slot.OpenRooms)
        if (suggested != null) {
            Column(Modifier.padding(horizontal = OnvoSpacing.page)) {
                SectionHeader(tr(suggested.titleKey), actionTitle = tr("people.seeAll"), onAction = { showsEverybody = true })
                for (person in suggested.people.take(6)) PersonRow(person) { FollowButton(person) }
            }
        }
    }
    if (showsEverybody && suggested != null) SuggestedPeopleSheet(suggested) { showsEverybody = false }
}

internal object HomeSide {
    val width = 340.dp

    /** The posts keep their full column next to it. */
    val minimumPage = OnvoSize.readable + width + OnvoSpacing.xl
}
