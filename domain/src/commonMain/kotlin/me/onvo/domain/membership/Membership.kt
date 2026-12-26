package me.onvo.domain.membership

import kotlin.time.Instant

/** The paid tier of an account. */
enum class Membership { Plus, Creator }

/**
 * A paid plan as the server stores it. An ID this app does not know stays readable, so a new plan
 * never breaks an installed app.
 */
data class MembershipPlan(
    val id: String,
) {
    enum class Period { Monthly, Annual }

    /** Only the two Creator plans mean Creator. Everything else counts as Plus, as on the web. */
    val tier: Membership get() = if (this == CreatorMonthly || this == CreatorAnnual) Membership.Creator else Membership.Plus

    val period: Period?
        get() =
            when {
                id.endsWith("_annual") -> Period.Annual
                id.endsWith("_monthly") -> Period.Monthly
                else -> null
            }

    companion object {
        val PlusMonthly = MembershipPlan("plus_monthly")
        val PlusAnnual = MembershipPlan("plus_annual")
        val CreatorMonthly = MembershipPlan("creator_monthly")
        val CreatorAnnual = MembershipPlan("creator_annual")
    }
}

/** Who bills the plan, and so where somebody changes or ends it. */
enum class BillingSource {
    AppStore,
    GooglePlay,
    Web,

    /** Given by ONVO, or billed in a way this app does not know. */
    Other,
}

/** `GET subscriptions/me`: the plan of the account, whoever bills it. */
data class MembershipStatus(
    val plusActive: Boolean,
    /** Can stay filled after the access is over, so [tier] starts from [plusActive]. */
    val plan: MembershipPlan? = null,
    val state: String? = null,
    val source: BillingSource? = null,
    val currentPeriodEnd: Instant? = null,
    /** The latest order on the web, if there is one. */
    val payment: WebPayment? = null,
    val limits: MembershipLimits = MembershipLimits(),
    /** False as long as the server can not check purchases from Apple App Store. */
    val appleAvailable: Boolean = false,
    val applePlans: List<String> = emptyList(),
    /** False as long as the server can not check purchases from Google Play. */
    val googleAvailable: Boolean = false,
    val googlePlans: List<String> = emptyList(),
) {
    val tier: Membership? get() = if (plusActive) plan?.tier ?: Membership.Plus else null

    val end: PlanEnd?
        get() {
            val end = currentPeriodEnd
            if (tier == null || end == null) return null
            // The App Store does not tell the server when somebody turns the renewal off, so the
            // app only promises one that is certain.
            return if (source == BillingSource.Web && state == "active") PlanEnd.Renews(end) else PlanEnd.Until(end)
        }

    /** Closing an account never cancels a subscription, and that has to be said before. */
    val closingWarning: BillingSource?
        get() =
            source.takeIf {
                tier != null &&
                    state != "canceled" &&
                    (it == BillingSource.AppStore || it == BillingSource.GooglePlay || it == BillingSource.Web && state == "active")
            }
}

/** What happens at the end of the paid period. */
sealed interface PlanEnd {
    val at: Instant

    data class Renews(
        override val at: Instant,
    ) : PlanEnd

    data class Until(
        override val at: Instant,
    ) : PlanEnd
}

/** A payment on the web that is not done. */
enum class WebPayment {
    /** It failed and has to be updated there. */
    Due,

    /** It may still go through. Nobody has to pay again. */
    Waiting,
}

/** How many stories may run at once, and for how many days each. */
data class MembershipLimits(
    val stories: Int = 1,
    val storyDays: Int = 1,
) {
    companion object {
        /** What a plan gives, for the comparison. The running plan has its own numbers from the server. */
        fun of(tier: Membership?): MembershipLimits = if (tier ==
            null
        ) {
            MembershipLimits()
        } else {
            MembershipLimits(stories = 20, storyDays = 3)
        }
    }
}

/** Something that a plan adds. [textKey] says it to the person. */
enum class PlanBenefit(
    val textKey: String,
    val tier: Membership,
) {
    Rooms("membership.plus.rooms", Membership.Plus),
    Stories("membership.plus.stories", Membership.Plus),
    Senders("membership.plus.senders", Membership.Plus),
    Receipts("membership.plus.receipts", Membership.Plus),
    Unsend("membership.plus.unsend", Membership.Plus),
    LinkCard("membership.plus.link", Membership.Plus),
    ShareCards("membership.plus.cards", Membership.Plus),
    Badge("membership.creator.badge", Membership.Creator),
    CloudBuilder("membership.creator.cloud", Membership.Creator),
    Previews("membership.creator.preview", Membership.Creator),
    ;

    /** Creator includes everything in Plus. */
    fun isIn(tier: Membership?): Boolean = tier != null && tier >= this.tier

    companion object {
        /** What [tier] adds to the plan below it. */
        fun addedBy(tier: Membership): List<PlanBenefit> = entries.filter { it.tier == tier }
    }
}
