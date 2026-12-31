package me.onvo.feature.membership

import androidx.compose.runtime.Composable
import me.onvo.domain.membership.Membership
import me.onvo.feature.membership.gift.GiftArrivalSheetRoot
import me.onvo.feature.membership.gift.GiftSheetRoot
import me.onvo.feature.membership.link.LinkCardViewModel
import me.onvo.feature.membership.plan.MembershipFocus
import me.onvo.feature.membership.plan.MembershipSectionRoot
import me.onvo.feature.membership.plan.MembershipSheetRoot
import me.onvo.feature.membership.plan.MembershipViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.Slot
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The plan of the account and what the plans give. Nothing is sold in this app. */
object MembershipFeature : Feature {
    override val modules =
        listOf(
            module {
                viewModel { (focus: MembershipFocus) -> MembershipViewModel(focus, get(), get(), get(), getOrNull()) }
                viewModel { LinkCardViewModel(get(), get(), get()) }
            },
        )

    override fun SheetScope.sheets() {
        sheet<Sheet.Membership> { MembershipSheetRoot(MembershipFocus(it.plan?.tier, it.topic)) }
        sheet<Sheet.Gift> { sheet ->
            val navigator = LocalNavigator.current
            GiftSheetRoot(
                userId = sheet.userId,
                username = sheet.username,
                displayName = sheet.displayName,
                avatarUrl = sheet.avatarUrl,
                isForRoom = sheet.isForRoom,
                onDismiss = navigator::dismiss,
            )
        }
        sheet<Sheet.GiftArrival> { sheet ->
            val navigator = LocalNavigator.current
            GiftArrivalSheetRoot(sheet.order, navigator::dismiss)
        }
    }

    override val slots =
        mapOf<Slot, @Composable () -> Unit>(
            Slot.SettingsMembership to { MembershipSectionRoot() },
            Slot.ClosingPlanNote to { ClosingPlanNote() },
        )

    private val AppLink.Plan.tier: Membership
        get() =
            when (this) {
                AppLink.Plan.Plus -> Membership.Plus
                AppLink.Plan.Creator -> Membership.Creator
            }
}
