package me.onvo.shared.people.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.core.error.PlanReason
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason

/**
 * The one way to say that something needs a plan. A tap opens the plans on top, so the person
 * comes back to exactly this place.
 *
 *     MembershipGate(MembershipTopic.Messages)        a card in place of the locked content
 *     MembershipMark(MembershipTopic.Voice)           a small mark at the end of a row
 *
 * Show it before the tap, never after a failed action, and only without a plan
 * (`SessionStore.state.member?.permissions?.isPlus` is false).
 */
@Composable
fun MembershipGate(
    topic: MembershipTopic,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val colors = OnvoTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .pressable({ navigator.presentPlans(topic) }, label = tr("membership.gate.open"))
            .semantics(mergeDescendants = true) {}
            .background(colors.fill, OnvoShape.xl)
            .heightIn(min = 64.dp)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BadgeSeal(if (topic == MembershipTopic.Builder) BadgeArtwork.Creator else BadgeArtwork.Plus, size = 34.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr(topic.titleKey), style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.text)
            Text(tr(topic.planKey), style = OnvoTheme.type.meta, color = colors.textSecondary)
        }
        Icon(OnvoIcon.ChevronRight, label = null, size = 18.dp, tint = colors.textTertiary)
    }
}

@Composable
fun MembershipMark(
    topic: MembershipTopic,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val isCreator = topic == MembershipTopic.Builder
    Row(
        modifier
            .pressable({ navigator.presentPlans(topic) }, label = tr("membership.gate.open"))
            // The mark is small, the place to tap is not.
            .padding(vertical = 10.dp)
            .background(OnvoTheme.colors.fill, OnvoShape.pill)
            .heightIn(min = 28.dp)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BadgeSeal(if (isCreator) BadgeArtwork.Creator else BadgeArtwork.Plus, size = 16.dp)
        Text(
            tr(if (isCreator) "membership.plan.creator" else "membership.plan.plus"),
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.text,
        )
    }
}

/** Opens the plans. A guest signs in first and then sees them. For menus, where no gate fits. */
fun Navigator.presentPlans(topic: MembershipTopic?) = asMember(SignInReason.Plans) { present(Sheet.Membership(topic = topic)) }

private val MembershipTopic.titleKey: String
    get() =
        when (this) {
            MembershipTopic.Rooms, MembershipTopic.Voice -> "membership.plus.rooms"
            MembershipTopic.Messages, MembershipTopic.Themes -> "membership.plus.senders"
            MembershipTopic.Photos -> "membership.plus.photos"
            MembershipTopic.Restore -> "membership.plus.unsend"
            MembershipTopic.Stories -> "membership.plus.stories"
            MembershipTopic.Badge, MembershipTopic.Profile, MembershipTopic.Crew -> "badge.plus"
            MembershipTopic.Links -> "membership.plus.link"
            MembershipTopic.Builder, MembershipTopic.Remix -> "membership.creator.badge"
        }

private val MembershipTopic.planKey: String
    get() = if (this == MembershipTopic.Builder || this == MembershipTopic.Remix) "membership.gate.creator" else "membership.locked.hint"

/**
 * Explains why the server refused an upload: `error.planReason` is [PlanReason.Storage] or
 * [PlanReason.MonthlyUploads]. Members already have the larger limit and are told what helps.
 */
@Composable
fun UploadLimitDialog(
    reason: PlanReason,
    hasPlus: Boolean,
    onDismiss: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val isMonth = reason == PlanReason.MonthlyUploads
    ConfirmDialog(
        title = tr(if (isMonth) "membership.storage.month" else "membership.storage.full"),
        message =
            tr(
                when {
                    !hasPlus -> "membership.storage.plus"
                    isMonth -> "membership.storage.wait"
                    else -> "membership.storage.free"
                },
            ),
        confirmTitle = tr(if (hasPlus) "common.done" else "membership.action.explorePlus"),
        onConfirm = {
            onDismiss()
            if (!hasPlus) navigator.presentPlans(null)
        },
        onDismiss = onDismiss,
    )
}
