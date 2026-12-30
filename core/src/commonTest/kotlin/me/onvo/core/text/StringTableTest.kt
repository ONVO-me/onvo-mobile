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

    @Test
    fun `supports all 30 upstream locales, RTL flags, and script font selection`() {
        assertEquals(30, AppLocale.all.size)
        for (rtl in listOf("ar", "fa", "he", "ur")) {
            assertEquals(true, AppLocale.isRtl(rtl), "expected $rtl to be RTL")
        }
        assertEquals(false, AppLocale.isRtl("en"))
        assertEquals(false, AppLocale.isRtl("ja"))
        assertEquals("zh-Hans", AppLocale.normalize("zh_CN"))
        assertEquals("zh-Hant", AppLocale.normalize("zh-TW"))
        assertEquals(true, AppLocale.usesArabicFont("ar"))
        assertEquals(true, AppLocale.usesArabicFont("fa"))
        assertEquals(false, AppLocale.usesArabicFont("en"))
        assertEquals(PluralCategory.Other, PluralCategory.of(5, "ja"))
        assertEquals(PluralCategory.Few, PluralCategory.of(3, "ru"))
        assertEquals(PluralCategory.Many, PluralCategory.of(5, "ru"))
    }

    @Test
    fun `english plural fallback uses singular form before other`() {
        val table =
            StringTable(
                words =
                    mapOf(
                        "en" to mapOf("item.one" to "1 item", "item.other" to "{count} items"),
                        "fr" to emptyMap(),
                    ),
            )
        assertEquals("1 item", table.plural("item", 1, "fr"))
        assertEquals("{count} items", table.plural("item", 3, "fr"))
    }

    @Test
    fun `all 30 locales resolve critical player, membership, crew, and studio keys`() {
        val requiredKeys =
            listOf(
                "player.load.service",
                "player.dock.people",
                "player.room.readyCount",
                "membership.action.signIn",
                "membership.other.title",
                "membership.error.restoreNone",
                "membership.error.restoreNoneAndroid",
                "alerts.text.crewInvite",
                "alerts.text.crewJoined",
                "studio.insights.habits",
                "studio.insights.from.store",
                "studio.insights.from.search",
                "inbox.more",
                "dm.send",
            )
        for (locale in AppLocale.all) {
            for (key in requiredKeys) {
                val resolved = Strings.text(key, locale.code)
                assertEquals(
                    true,
                    resolved != key && resolved.isNotBlank(),
                    "Expected non-key translation for '$key' in locale '${locale.code}', got '$resolved'",
                )
            }
            val giftMonth = Strings.plural("gift.length.month", 3, locale.code)
            assertEquals(true, giftMonth != "gift.length.month" && "{count}" !in giftMonth)
            val giftYear = Strings.plural("gift.length.year", 1, locale.code)
            assertEquals(true, giftYear != "gift.length.year")
        }
    }
}
