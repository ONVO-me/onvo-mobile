package me.onvo.feature.membership.plan

import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.icons.OnvoIcon
import me.onvo.domain.membership.Membership
import me.onvo.navigation.MembershipTopic

/**
 * What a plan opens, one row each. [icon] is null for the badges, which show themselves.
 *
 * Building in the cloud is missing on purpose: this app has no cloud builder to open.
 */
enum class PlanFeature(
    val titleKey: String,
    val detailKey: String? = null,
    val icon: OnvoIcon? = null,
    val seal: BadgeArtwork? = null,
) {
    Badge("badge.plus", "membership.android.badgeText", seal = BadgeArtwork.Plus),
    Rooms("membership.plus.rooms", icon = OnvoIcon.Waveform),
    Stories("membership.plus.stories", icon = OnvoIcon.StoryAdd),
    Senders("membership.plus.senders", "premium.feature.senderHintDesc", OnvoIcon.Eye),
    Receipts("membership.plus.receipts", "premium.feature.readReceiptsDesc", OnvoIcon.CheckDouble),
    Unsend("membership.plus.unsend", "premium.feature.unsendDesc", OnvoIcon.Undo),
    Link("membership.plus.link", icon = OnvoIcon.Link),
    Cards("membership.plus.cards", icon = OnvoIcon.Sparkles),
    CreatorBadge("membership.creator.badge", seal = BadgeArtwork.Creator),
    Everything("membership.creator.everything", icon = OnvoIcon.Sparkles),
    ;

    companion object {
        /** What the person was after stands on top. */
        fun of(
            tier: Membership,
            first: PlanFeature? = null,
        ): List<PlanFeature> {
            val all =
                when (tier) {
                    Membership.Creator -> listOf(CreatorBadge, Everything)
                    Membership.Plus -> entries - CreatorBadge - Everything
                }
            return all.sortedByDescending { it == first }
        }

        fun of(topic: MembershipTopic?): PlanFeature? = when (topic) {
            MembershipTopic.Rooms, MembershipTopic.Voice -> Rooms
            MembershipTopic.Messages -> Senders
            MembershipTopic.Badge, MembershipTopic.Profile -> Badge
            MembershipTopic.Links -> Link
            MembershipTopic.Builder, null -> null
        }
    }
}
