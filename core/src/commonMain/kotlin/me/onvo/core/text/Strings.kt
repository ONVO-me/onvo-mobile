package me.onvo.core.text

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The words of the app for code without a composition: view models, notifications, services.
 * Screens use `tr()` from `:design`, which follows a change of the language.
 */
object Strings {
    /**
     * Files under `app/` in the string resources. Each area belongs to one part of the app, and
     * an area without a file has no texts of its own.
     */
    val areas =
        listOf(
            "android-agents",
            "android-agents-membership",
            "android-auth",
            "android-cards-shared",
            "android-chat",
            "android-compose",
            "android-data-account",
            "android-data-chats",
            "android-data-core",
            "android-data-games",
            "android-data-social",
            "android-design-core",
            "android-design-glass",
            "android-design-media",
            "android-design-parts",
            "android-extras",
            "android-games",
            "android-games-data",
            "android-games-page",
            "android-games-store",
            "android-home",
            "android-inbox",
            "android-membership",
            "android-notifications",
            "android-people",
            "android-people-shared",
            "android-play-files",
            "android-play-room",
            "android-play-session",
            "android-player",
            "android-player-host",
            "android-posts-shared",
            "android-profile",
            "android-projects",
            "android-questions",
            "android-rooms",
            "android-search",
            "android-settings",
            "android-share",
            "android-shell",
            "android-stories",
            "android-studio",
            "android-thread",
            "android-tools-shared",
            "components",
            "feed",
            "games",
            "inbox",
            "legacy",
            "links",
            "media",
            "membership",
            "player-ui",
            "profile",
            "rooms",
            "settings-auth",
            "shell",
            "stories",
            "studio",
        )

    private val current = MutableStateFlow("en")

    /** Normalized language code across all 30 supported locales (e.g. "en", "ar", "pt-BR", "zh-Hans"). */
    val language: StateFlow<String> = current

    val table: StringTable by lazy { loadStringTable(areas) }

    /** Warms the string table for [language] off the main thread during app startup. */
    fun preload(language: String = current.value) {
        table.has("app.name", AppLocale.normalize(language))
    }

    fun setLanguage(language: String) {
        current.value = AppLocale.normalize(language)
    }

    fun text(
        key: String,
        vararg values: Pair<String, Any?>,
    ): String = text(key, current.value, values.toMap())

    fun text(
        key: String,
        language: String,
        values: Map<String, Any?> = emptyMap(),
    ): String = StringTable.fill(table.text(key, language), values, language)

    /** `{count}` in the text is the number. */
    fun plural(
        key: String,
        count: Int,
        vararg values: Pair<String, Any?>,
    ): String = plural(key, count, current.value, values.toMap())

    fun plural(
        key: String,
        count: Int,
        language: String,
        values: Map<String, Any?> = emptyMap(),
    ): String = StringTable.fill(table.plural(key, count, language), mapOf("count" to count) + values, language)
}

/** Reads the string files that are packed with the app. Takes some milliseconds, so start it early. */
internal expect fun loadStringTable(areas: List<String>): StringTable
