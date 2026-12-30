@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

package me.onvo.core.text

import kotlin.native.runtime.GC
import kotlinx.cinterop.autoreleasepool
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
            NSFileManager.defaultManager.fileExistsAtPath("$prefix/en.json") ||
                NSFileManager.defaultManager.fileExistsAtPath("$prefix/locales/en/shared.json")
        } ?: discoverStringsPrefix(resourceRoot)

    fun read(name: String): String? {
        if (discoveredPrefix != null) {
            return NSString.stringWithContentsOfFile("$discoveredPrefix/$name", NSUTF8StringEncoding, null)
        }
        for (prefix in staticPrefixes) {
            NSString.stringWithContentsOfFile("$prefix/$name", NSUTF8StringEncoding, null)?.let { return it }
        }
        return null
    }

    val legacyLock = TableLock()
    var legacyAreas: MutableMap<String, Map<String, String>>? = null

    fun takeLegacyArea(language: String): Map<String, String>? = legacyLock.withLock {
        val cache =
            legacyAreas ?: run {
                val out = linkedMapOf<String, MutableMap<String, String>>()
                for (area in areas) {
                    autoreleasepool {
                        val texts = read("app/$area.json")?.let { Json.decodeFromString<Map<String, Map<String, String>>>(it) }
                        if (texts != null) {
                            for ((key, versions) in texts) {
                                for ((lang, text) in versions) {
                                    out.getOrPut(lang) { linkedMapOf() }[key] = text
                                }
                            }
                        }
                    }
                }
                out.mapValues { it.value.toMap() }.toMutableMap().also { legacyAreas = it }
            }
        cache.remove(language)
    }

    fun loadLocale(
        language: String,
        scheduleGc: Boolean,
    ): Map<String, String> {
        val merged = linkedMapOf<String, String>()
        if (language == AppLocale.ENGLISH || language == AppLocale.ARABIC) {
            autoreleasepool {
                read("$language.json")?.let { merged.putAll(Json.decodeFromString<Map<String, String>>(it)) }
            }
            takeLegacyArea(language)?.let { merged.putAll(it) }
        }
        for (table in AppLocale.localeTables) {
            autoreleasepool {
                read("locales/$language/$table.json")?.let {
                    merged.putAll(Json.decodeFromString<Map<String, String>>(it))
                }
            }
        }
        if (scheduleGc) GC.schedule()
        return merged
    }

    // Preload English fallback only at startup (matching Swift `L.swift`); other locales load lazily on demand.
    val preloaded = mapOf(AppLocale.ENGLISH to loadLocale(AppLocale.ENGLISH, scheduleGc = false))
    return StringTable(preloaded, loader = { lang -> loadLocale(lang, scheduleGc = true) })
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
