package me.onvo.core.text

import kotlinx.serialization.json.Json

/** The JVM source set, which Android uses as well. */
internal actual fun loadStringTable(areas: List<String>): StringTable {
    fun read(name: String): String? =
        Strings::class.java.getResourceAsStream("/onvo/strings/$name")?.use { it.readBytes().decodeToString() }

    val words =
        listOf("en", "ar").associateWith { language ->
            read("$language.json")?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty().toMutableMap()
        }
    for (area in areas) {
        val texts = read("app/$area.json")?.let { Json.decodeFromString<Map<String, Map<String, String>>>(it) } ?: continue
        for ((key, versions) in texts) {
            for ((language, text) in versions) words[language]?.put(key, text)
        }
    }
    return StringTable(words)
}
