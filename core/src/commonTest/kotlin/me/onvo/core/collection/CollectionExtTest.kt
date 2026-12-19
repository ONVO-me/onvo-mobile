package me.onvo.core.collection

import kotlin.test.Test
import kotlin.test.assertEquals

class CollectionExtTest {
    private data class Item(val id: String, val label: String)

    @Test
    fun appendDeduplicatedPreservesOrderAndDropsDuplicates() {
        val page1 = listOf(Item("1", "a"), Item("2", "b"))
        val page2 = listOf(Item("2", "b-dup"), Item("3", "c"), Item("3", "c-dup"), Item("4", "d"))
        val merged = page1.appendDeduplicated(page2) { it.id }
        assertEquals(listOf("1", "2", "3", "4"), merged.map { it.id })
        assertEquals("b", merged[1].label)
    }

    @Test
    fun addAllDeduplicatedMutatesInPlace() {
        val items = mutableListOf(Item("1", "a"))
        items.addAllDeduplicated(listOf(Item("1", "dup"), Item("2", "b"), Item("2", "dup2"))) { it.id }
        assertEquals(listOf("1", "2"), items.map { it.id })
    }
}
