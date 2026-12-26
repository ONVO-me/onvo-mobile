package me.onvo.upload.files

import me.onvo.domain.games.GameLimits

/** A first name for a game that arrives as files. */
object GameNames {
    private val endings = setOf("zip", "html", "htm", "js", "mjs")

    /** Names that tools and tutorials leave behind. */
    private val generic =
        setOf(
            "index",
            "game",
            "dist",
            "build",
            "export",
            "archive",
            "bundle",
            "out",
            "www",
            "web",
            "docs",
            "public",
            "document",
            "untitled",
            "untitled document",
            "new project",
            "my game",
            "vite app",
            "react app",
            "webgl",
            "phaser game",
            "phaser",
            "three.js",
            "canvas",
            "html5 game",
        )
    private val engine = Regex("^(unity (web|webgl) player|godot|gamemaker)\\s*[|:-]\\s*", RegexOption.IGNORE_CASE)

    /** The title of the page says more than the name of a file. Empty when neither says something. */
    fun suggestion(
        fileName: String,
        pageTitle: String? = null,
    ): String {
        val title = pageTitle?.replace(engine, "")?.trim().orEmpty()
        return meaningful(title).ifEmpty { fromFile(fileName) }
    }

    private fun fromFile(fileName: String): String {
        val plain = if (fileName.substringAfterLast('.', "").lowercase() in endings) fileName.substringBeforeLast('.') else fileName
        return meaningful(plain.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString(" "))
    }

    private fun meaningful(title: String): String {
        if (title.lowercase() in generic) return ""
        if (title.length <= GameLimits.title) return title
        // Never half of a letter.
        val end = if (title[GameLimits.title - 1].isHighSurrogate()) GameLimits.title - 1 else GameLimits.title
        return title.substring(0, end).trim()
    }
}
