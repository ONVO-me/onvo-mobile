package me.onvo.composeApp.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.onvo.core.text.Strings
import me.onvo.domain.repository.LanguageRepository
import me.onvo.feature.notifications.NotificationsFeature
import org.koin.core.Koin

/**
 * What runs for as long as the process lives, also when a push has started it and no screen is
 * there. Alerts are written in the language of the app, which otherwise only a screen would set.
 */
fun Koin.startBackground(deviceLanguage: () -> String) {
    val languages = get<LanguageRepository>()
    CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
        Strings.setLanguage(languages.current.first().resolved(deviceLanguage()))
        NotificationsFeature.start(this@startBackground)
    }
}
