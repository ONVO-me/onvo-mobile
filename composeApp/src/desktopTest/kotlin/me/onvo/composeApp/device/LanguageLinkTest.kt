package me.onvo.composeApp.device

import com.russhwolf.settings.MapSettings
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import me.onvo.data.settings.KvStore
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.platform.system.AppLanguages

class LanguageLinkTest {
    private val inApp = MutableStateFlow(LanguagePreference.System)
    private var inSystem: String? = null
    private var isSupported = true
    private val told = mutableListOf<String>()

    private inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, method, _ -> error("Unexpected ${method.name}") } as T

    private val link =
        LanguageLink(
            languages =
                object : LanguageRepository {
                    override val current = inApp

                    override suspend fun set(language: LanguagePreference) {
                        inApp.value = language
                    }
                },
            system =
                object : AppLanguages {
                    override val isSupported get() = this@LanguageLinkTest.isSupported

                    override fun chosen() = inSystem

                    override fun choose(code: String?) {
                        inSystem = code
                    }

                    override fun ofDevice() = listOf("fr", "ar", "en")
                },
            preferences =
                object : PreferencesRepository by unused() {
                    override suspend fun setLanguage(language: String) {
                        told += language
                    }
                },
            memory =
                KvStore(MapSettings()),
        )

    @Test
    fun anOlderChoiceInTheAppReachesTheSystemOnce() = runTest {
        inApp.value = LanguagePreference.Arabic
        link.follow()
        assertEquals("ar", inSystem)
        inSystem = null
        link.follow()
        assertEquals(LanguagePreference.System, inApp.value, "Afterwards the system may take it back")
    }

    @Test
    fun aChoiceInTheSystemReachesTheAppAndTheServer() = runTest {
        link.follow()
        inSystem = "en"
        link.follow()
        assertEquals(LanguagePreference.English, inApp.value)
        inSystem = null
        link.follow()
        assertEquals(LanguagePreference.System, inApp.value)
        assertEquals(listOf("en", "ar"), told)
    }

    @Test
    fun aChoiceInTheAppIsNotUndone() = runTest {
        link.follow()
        // What the page in the app does.
        inApp.value = LanguagePreference.Arabic
        inSystem = "ar"
        link.follow()
        assertEquals(LanguagePreference.Arabic, inApp.value)
        assertEquals(emptyList(), told)
    }

    @Test
    fun olderSystemsHaveNothingToSay() = runTest {
        isSupported = false
        inApp.value = LanguagePreference.Arabic
        link.follow()
        assertEquals(LanguagePreference.Arabic, inApp.value)
    }
}
