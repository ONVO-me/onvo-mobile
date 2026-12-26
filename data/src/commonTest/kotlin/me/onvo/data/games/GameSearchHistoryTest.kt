package me.onvo.data.games

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.GameSearchHistory

class GameSearchHistoryTest {
    private val settings = MapSettings()

    private fun history() = GameSearchHistoryImpl(KvStore(settings))

    @Test
    fun theLastWordsComeFirstAndOnlyOnce() {
        val history = history()
        for (word in listOf("rally", "moon", " Rally ")) history.remember(word)
        assertEquals(listOf("Rally", "moon"), history.words.value.toList())
    }

    @Test
    fun oldWordsMakeRoom() {
        val history = history()
        repeat(12) { history.remember("word $it") }
        assertEquals(GameSearchHistory.MOST, history.words.value.size)
        assertEquals("word 11", history.words.value.first())
    }

    @Test
    fun wordsSurviveARestartAndEndWithTheLogin() {
        history().run {
            remember("rally")
            remember("moon")
            forget("rally")
        }
        val next = history()
        assertEquals(listOf("moon"), next.words.value.toList())
        next.clearSession()
        assertEquals(emptyList(), history().words.value.toList())
    }

    @Test
    fun brokenStorageIsAnEmptyList() {
        settings.putString("games.searches", "{")
        assertEquals(emptyList(), history().words.value.toList())
    }
}
