package me.onvo.shared.people

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.stories.StoriesRepository
import me.onvo.shared.people.report.ReportSubject
import me.onvo.shared.people.report.ReportViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** What the faces, buttons and sheets of this module take from Koin. The people feature brings it into the app. */
val peopleModule =
    module {
        single {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            PeopleServices(get(), get(), get(), get<StoriesRepository>().tray, get(), scope)
        }
        viewModel { parameters ->
            val games = get<GamesRepository>()
            ReportViewModel(parameters.get<ReportSubject>(), parameters.getOrNull(), get(), games::report, get(), get(), get())
        }
    }
