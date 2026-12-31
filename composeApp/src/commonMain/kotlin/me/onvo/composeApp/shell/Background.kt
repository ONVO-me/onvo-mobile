package me.onvo.composeApp.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.text.Strings
import me.onvo.data.account.LoginTokens
import me.onvo.data.session.AccountServices
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.feature.notifications.NotificationsFeature
import org.koin.core.Koin

/**
 * What runs for as long as the process lives, also when a push has started it and no screen is
 * there. Alerts are written in the language of the app, which otherwise only a screen would set.
 */
fun Koin.startBackground(deviceLanguage: () -> String) {
    val dispatchers = get<DispatcherProvider>()
    val bgScope = CoroutineScope(SupervisorJob() + dispatchers.default)
    val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Warm session services off the synchronous startKoin critical path while keeping auth/push hot.
    bgScope.launch {
        get<LoginTokens>()
        get<AccountServices>()
    }

    mainScope.launch {
        val languages = get<LanguageRepository>()
        Strings.setLanguage(languages.current.first().resolved(deviceLanguage()))
        NotificationsFeature.start(this@startBackground)
    }

    // Flush any queued chat/question outboxes after frame 1 paints so Application.onCreate stays fast.
    bgScope.launch {
        delay(OUTBOX_WARMUP_DELAY_MS)
        get<ChatsRepository>()
        get<QuestionsRepository>()
    }
}

private const val OUTBOX_WARMUP_DELAY_MS = 350L
