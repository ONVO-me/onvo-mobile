package me.onvo.core.text

import kotlin.concurrent.Volatile
import kotlin.math.abs

/**
 * The CLDR plural forms of all 30 app languages, matching `apps/ios/Sources/Localization/PluralCategory.swift`.
 * `Other` also covers zero where a language has no dedicated form.
 */
enum class PluralCategory {
    One,
    Two,
    Few,
    Many,
    Other,
    ;

    companion object {
        fun of(
            count: Int,
            language: String,
        ): PluralCategory {
            val n = abs(count)
            val tens = n % 100
            val ones = n % 10
            return when (language.substringBefore('-').lowercase()) {
                // No plural distinction.
                "id", "ja", "ko", "ms", "th", "vi", "zh" -> Other
                // Zero counts like one.
                "bn", "fa", "fr", "hi", "pt" -> if (n <= 1) One else Other
                "ar" ->
                    when {
                        n == 1 -> One
                        n == 2 -> Two
                        tens in 3..10 -> Few
                        tens in 11..99 -> Many
                        else -> Other
                    }
                "cs", "sk" ->
                    when {
                        n == 1 -> One
                        n in 2..4 -> Few
                        else -> Other
                    }
                "fil" -> if (ones == 4 || ones == 6 || ones == 9) Other else One
                "pl" ->
                    when {
                        n == 1 -> One
                        ones in 2..4 && tens !in 12..14 -> Few
                        else -> Many
                    }
                "ro" ->
                    when {
                        n == 1 -> One
                        n == 0 || tens in 1..19 -> Few
                        else -> Other
                    }
                "ru", "uk" ->
                    when {
                        ones == 1 && tens != 11 -> One
                        ones in 2..4 && tens !in 12..14 -> Few
                        else -> Many
                    }
                else -> if (n == 1) One else Other
            }
        }
    }
}

/**
 * The app's words in up to 30 languages, without any interface code around them.
 *
 * Preloaded tables are held in [words]; additional languages can be loaded lazily through [loader]
 * on first access so cold launch stays fast while all 30 languages resolve cleanly.
 */
class StringTable(
    words: Map<String, Map<String, String>>,
    private val loader: ((String) -> Map<String, String>)? = null,
) {
    @Volatile
    private var cache: Map<String, Map<String, String>> = words
    private val cacheLock = TableLock()

    private fun dict(language: String): Map<String, String> {
        cache[language]?.let { return it }
        val norm = AppLocale.normalize(language)
        cache[norm]?.let { return it }
        return cacheLock.withLock {
            cache[norm]?.let { return@withLock it }
            val loaded = loader?.invoke(norm).orEmpty()
            cache = cache + (norm to loaded)
            loaded
        }
    }

    /** The text for a key, in English when the language has none, otherwise the key itself. */
    fun text(
        key: String,
        language: String,
    ): String = dict(language)[key] ?: dict(AppLocale.ENGLISH)[key] ?: key

    fun has(
        key: String,
        language: String,
    ): Boolean = dict(language).containsKey(key)

    /** The form of [key] that fits a number: `key.one`, `key.few` and so on, else `key.other`. */
    fun plural(
        key: String,
        count: Int,
        language: String,
    ): String {
        val form = key + "." + PluralCategory.of(count, language).name.lowercase()
        val langDict = dict(language)
        val enDict by lazy { dict(AppLocale.ENGLISH) }
        val enForm = key + "." + PluralCategory.of(count, AppLocale.ENGLISH).name.lowercase()
        return langDict[form]
            ?: langDict["$key.other"]
            ?: enDict[enForm]
            ?: enDict["$key.other"]
            ?: text(key, language)
    }

    companion object {
        /**
         * Puts values into `{name}` places. Each place is filled once, so a game called
         * "{count}" stays what it is.
         */
        fun fill(
            template: String,
            values: Map<String, Any?>,
            language: String,
        ): String {
            if (values.isEmpty() || '{' !in template) return template
            val result = StringBuilder()
            var rest = 0
            while (true) {
                val open = template.indexOf('{', rest)
                val close = if (open < 0) -1 else template.indexOf('}', open + 1)
                if (close < 0) break
                result.append(template, rest, open)
                val name = template.substring(open + 1, close)
                if (name in values) {
                    val value = values[name].toString()
                    // The sign belongs to the name. Left outside, it would stand on its other side.
                    if (result.endsWith("@")) {
                        result.setLength(result.length - 1)
                        result.append(handle(value, language))
                    } else {
                        result.append(isolated(value, language))
                    }
                    rest = close + 1
                } else {
                    result.append('{')
                    rest = open + 1
                }
            }
            return result.append(template, rest, template.length).toString()
        }

        /**
         * A name that runs against the language gets its own direction, so the punctuation around
         * it stays in place. Nothing is added when both run the same way.
         */
        fun isolated(
            value: String,
            language: String,
        ): String {
            val isRtl = WritingDirection.ofFirstLetter(value) ?: return value
            return if (isRtl == AppLocale.isRtl(language)) value else "\u2068$value\u2069"
        }

        /** A user name with its @. One without letters runs from left to right as well. */
        fun handle(
            name: String,
            language: String,
        ): String {
            val isRtl = WritingDirection.ofFirstLetter(name) ?: false
            if (isRtl == AppLocale.isRtl(language)) return "@$name"
            return (if (isRtl) "\u2067@" else "\u2066@") + name + "\u2069"
        }
    }
}

object WritingDirection {
    /** True for right to left, null when the text has no letters. */
    fun ofFirstLetter(text: String): Boolean? {
        for (char in text) {
            if (!char.isLetter()) continue
            return char.code in 0x0590..0x08FF || char.code in 0xFB1D..0xFDFF || char.code in 0xFE70..0xFEFF
        }
        return null
    }
}
