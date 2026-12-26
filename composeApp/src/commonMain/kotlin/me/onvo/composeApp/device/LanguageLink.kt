package me.onvo.composeApp.device

import kotlinx.coroutines.flow.first
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.data.settings.KvStore
import me.onvo.platform.system.AppLanguages

/**
 * One language in two places: the settings of ONVO, and since Android 13 the page of the app in the
 * settings of the system. A choice in either of them counts for both.
 */
class LanguageLink(
    private val languages: LanguageRepository,
    private val system: AppLanguages,
    private val preferences: PreferencesRepository,
    private val memory: KvStore,
) {
    /** To be called whenever the app comes to the front, because the other place may have changed. */
    suspend fun follow() {
        if (!system.isSupported) return
        val chosen = system.chosen().orEmpty()
        val seen = memory.getString(SEEN)
        val inApp = languages.current.first()
        if (seen == null && chosen.isEmpty() && inApp != LanguagePreference.System) {
            // The choice is older than the page of the system.
            system.choose(inApp.code)
            memory.putString(SEEN, inApp.code)
            return
        }
        if (seen == chosen) return
        memory.putString(SEEN, chosen)
        val choice = LanguagePreference.entries.firstOrNull { it.code == chosen } ?: LanguagePreference.System
        if (choice == inApp) return
        languages.set(choice)
        val spoken = choice.code.ifEmpty { if (system.ofDevice().firstOrNull { it == "ar" || it == "en" } == "ar") "ar" else "en" }
        preferences.setLanguage(spoken)
    }

    private companion object {
        /** What the system said last. Missing until the two were linked for the first time. */
        const val SEEN = "language.system"
    }
}
