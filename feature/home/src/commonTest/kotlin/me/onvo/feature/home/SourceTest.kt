package me.onvo.feature.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.feature.home.feed.startingWith

class SourceTest {
    @Test
    fun `the page that is there is used once`() = runTest {
        val asked = mutableListOf<String?>()
        val source =
            PageSource<Int> { cursor ->
                asked += cursor
                AppResult.success(Page(listOf(asked.size), next = "b"))
            }.startingWith(Page(listOf(9), next = "a"))

        suspend fun load(cursor: String?) = (source.load(cursor) as AppResult.Success).value.items.single()
        assertEquals(9, load(null))
        assertEquals(1, load("a"))
        assertEquals(2, load(null), "a refresh asks again")
        assertEquals(listOf("a", null), asked)
    }
}
