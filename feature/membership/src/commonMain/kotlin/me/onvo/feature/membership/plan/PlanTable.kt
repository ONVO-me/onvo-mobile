package me.onvo.feature.membership.plan

import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipLimits
import me.onvo.feature.membership.plan.PlanRow.Cell

/** One line of the comparison, for Free, Plus and Creator in this order. */
data class PlanRow(
    val titleKey: String,
    val free: Cell,
    val plus: Cell,
    val creator: Cell = plus,
) {
    sealed interface Cell {
        data object No : Cell

        data object Yes : Cell

        data class Amount(
            val value: Int,
        ) : Cell

        data class Words(
            val key: String,
        ) : Cell

        data class Seal(
            val tier: Membership,
        ) : Cell
    }

    fun cell(tier: Membership?): Cell = when (tier) {
        null -> free
        Membership.Plus -> plus
        Membership.Creator -> creator
    }
}

object PlanTable {
    /** What the server gives each plan: `room-policy.ts` for rooms, `subscriptions/me` for stories. */
    val rows: List<PlanRow> =
        run {
            val free = MembershipLimits.of(null)
            val plus = MembershipLimits.of(Membership.Plus)
            listOf(
                PlanRow(
                    "membership.table.badge",
                    Cell.No,
                    Cell.Seal(Membership.Plus),
                    Cell.Seal(Membership.Creator),
                ),
                PlanRow("membership.table.voice", Cell.No, Cell.Yes),
                PlanRow(
                    "membership.table.roomTime",
                    Cell.Words("membership.table.limited"),
                    Cell.Words("membership.table.unlimited"),
                ),
                PlanRow("membership.table.stories", Cell.Amount(free.stories), Cell.Amount(plus.stories)),
                PlanRow("membership.table.storyDays", Cell.Amount(free.storyDays), Cell.Amount(plus.storyDays)),
                PlanRow("membership.plus.senders", Cell.No, Cell.Yes),
                PlanRow("membership.table.receipts", Cell.No, Cell.Yes),
                PlanRow("membership.plus.unsend", Cell.No, Cell.Yes),
                PlanRow("membership.table.link", Cell.No, Cell.Yes),
                PlanRow("membership.table.cards", Cell.No, Cell.Yes),
            )
        }
}
