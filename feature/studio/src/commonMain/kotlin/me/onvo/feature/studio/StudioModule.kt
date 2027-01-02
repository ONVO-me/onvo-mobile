package me.onvo.feature.studio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.domain.session.SessionScopedCache
import me.onvo.feature.studio.chat.BuildDesk
import me.onvo.feature.studio.connect.BuilderConnectViewModel
import me.onvo.feature.studio.create.CreateViewModel
import me.onvo.feature.studio.fresh.NewGameViewModel
import me.onvo.feature.studio.handoff.HandoffDesk
import me.onvo.feature.studio.handoff.HandoffViewModel
import me.onvo.feature.studio.importing.ImportViewModel
import me.onvo.feature.studio.importing.ProjectChoiceViewModel
import me.onvo.feature.studio.plan.PlanViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.binds
import org.koin.dsl.module

internal val studioModule =
    module {
        single { HandoffDesk() }
        single {
            val scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)
            BuildDesk(
                builder = get(),
                chatClient = get(),
                session = get(),
                scope = scope,
            )
        } binds arrayOf(BuildDesk::class, BuildSessionsLookup::class, SessionScopedCache::class)
        viewModel { BuilderConnectViewModel(get()) }
        viewModel { CreateViewModel(get(), get()) }
        viewModel { PlanViewModel(get(), get(), get()) }
        viewModel { NewGameViewModel(get()) }
        viewModel { ProjectChoiceViewModel(get()) }
        viewModel { ImportViewModel(it.get(), get(), get(), get()) }
        viewModel { HandoffViewModel(it.get(), get(), get()) }
    }

/** The [me.onvo.upload.GameUploads] of this system. */
internal expect val studioPlatformModule: Module
