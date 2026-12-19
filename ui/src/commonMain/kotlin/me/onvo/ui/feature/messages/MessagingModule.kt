package me.onvo.ui.feature.messages

import me.onvo.presentation.feature.dms.DirectMessagesUnreadStore
import me.onvo.presentation.feature.dms.DirectMessagesViewModel
import me.onvo.presentation.feature.dms.DirectThreadViewModel
import me.onvo.presentation.feature.messages.InboxViewModel
import me.onvo.presentation.feature.messages.SenderInfoViewModel
import me.onvo.presentation.feature.notifications.NotificationsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin module for all messaging surfaces (Inbox Q&A, SenderInfo, DMs, Notifications).
 * Included by `@shell` in `composeApp/di/AppModules.kt`.
 */
val messagingFeatureModule = module {
    single { DirectMessagesUnreadStore(repository = get(), dispatchers = get()) }
    viewModel { DirectMessagesViewModel(repository = get(), unreadStore = get(), dispatchers = get()) }
    viewModel { DirectThreadViewModel(repository = get(), unreadStore = get(), dispatchers = get()) }
    viewModel {
        InboxViewModel(
            messagingRepository = get(),
            questionActions = get(),
            blockingRepository = get(),
            statusRepository = get(),
            dmUnreadStore = get(),
            dispatchers = get(),
        )
    }
    viewModel { SenderInfoViewModel(questionActions = get(), dispatchers = get()) }
    viewModel {
        NotificationsViewModel(
            repository = get(),
            dispatchers = get(),
            userRepository = get(),
            blockingRepository = get(),
            settingsRepository = get(),
            statusRepository = get(),
            appEvents = get(),
            interactions = get(),
        )
    }
}
