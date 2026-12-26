@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.core.text

import kotlinx.serialization.json.Json
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

internal actual fun loadStringTable(areas: List<String>): StringTable {
    val resourceRoot = NSBundle.mainBundle.resourcePath.orEmpty()
    val staticPrefixes =
        listOf(
            "$resourceRoot/compose-resources/composeResources/me.onvo.design.resources/files/onvo/strings",
            "$resourceRoot/composeResources/me.onvo.design.resources/files/onvo/strings",
            "$resourceRoot/compose-resources/files/onvo/strings",
            "$resourceRoot/onvo/strings",
        )
    val discoveredPrefix =
        staticPrefixes.firstOrNull { prefix ->
            NSFileManager.defaultManager.fileExistsAtPath("$prefix/en.json")
        } ?: discoverStringsPrefix(resourceRoot)

    fun read(name: String): String? {
        if (discoveredPrefix != null) {
            NSString.stringWithContentsOfFile("$discoveredPrefix/$name", NSUTF8StringEncoding, null)?.let { return it }
        }
        for (prefix in staticPrefixes) {
            NSString.stringWithContentsOfFile("$prefix/$name", NSUTF8StringEncoding, null)?.let { return it }
        }
        return null
    }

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

private fun discoverStringsPrefix(root: String): String? {
    if (root.isEmpty()) return null
    val enumerator = NSFileManager.defaultManager.enumeratorAtPath(root) ?: return null
    while (true) {
        val entry = enumerator.nextObject() as? String ?: break
        if (entry.endsWith("onvo/strings/en.json")) {
            val dir = entry.removeSuffix("/en.json")
            return "$root/$dir"
        }
    }
    return null
}
