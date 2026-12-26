package me.onvo.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class StringTableTest {
    @Test
    fun `reads both languages and the words of the native apps`() {
        assertEquals("Network error.", Strings.text("toast.networkError", "en"))
        assertEquals(true, Strings.table.has("shell.tab.games", "ar"))
    }

    @Test
    fun `arabic has six forms and two of them share a text`() {
        assertEquals(PluralCategory.Few, PluralCategory.of(5, "ar"))
        assertEquals(PluralCategory.Many, PluralCategory.of(11, "ar"))
        assertEquals(PluralCategory.Other, PluralCategory.of(100, "ar"))
        assertEquals(PluralCategory.Other, PluralCategory.of(2, "en"))
    }

    @Test
    fun `fills each place once and isolates names that run the other way`() {
        assertEquals("Play {b}", StringTable.fill("Play {a}", mapOf("a" to "{b}", "b" to "x"), "en"))
        assertEquals("\u2068مها\u2069 joined", StringTable.fill("{name} joined", mapOf("name" to "مها"), "en"))
        assertEquals("\u2066@maya\u2069 انضم", StringTable.fill("@{name} انضم", mapOf("name" to "maya"), "ar"))
    }
}
