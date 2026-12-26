package me.onvo.feature.people

import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.people.follows.FollowsRoot
import me.onvo.feature.people.follows.FollowsSide
import me.onvo.feature.people.follows.FollowsViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.shared.people.peopleModule
import me.onvo.shared.people.report.ReportSheet
import me.onvo.shared.people.report.ReportSubject
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Followers, following and the report sheet. */
object PeopleFeature : Feature {
    override val modules =
        listOf(
            peopleModule,
            module {
                viewModel { (username: String, side: FollowsSide) -> FollowsViewModel(username, side, get(), get(), get()) }
            },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Followers> { FollowsRoot(it.username, FollowsSide.Followers) }
        entry<Route.Following> { FollowsRoot(it.username, FollowsSide.Following) }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.Report>(SheetStyle.Fitted) { ReportSheet(ReportSubject.of(it)) }
    }
}
