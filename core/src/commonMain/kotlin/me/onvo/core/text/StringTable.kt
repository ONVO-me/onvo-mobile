package me.onvo.core.text

/** The CLDR plural forms of the two app languages. `Other` also covers zero. */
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
        ): PluralCategory = when {
            language != "ar" -> if (count == 1) One else Other
            count == 1 -> One
            count == 2 -> Two
            count % 100 in 3..10 -> Few
            count % 100 in 11..99 -> Many
            else -> Other
        }
    }
}

/**
 * The app's words in both languages, without any interface code around them.
 *
 * `en.json` and `ar.json` come from the web dictionaries. `app/<area>.json` holds what only the
 * native apps say, or say differently, as `{"key": {"en": "…", "ar": "…"}}`. Those win.
 */
class StringTable(
    private val words: Map<String, Map<String, String>>,
) {
    /** The text for a key, in English when the language has none, otherwise the key itself. */
    fun text(
        key: String,
        language: String,
    ): String = words[language]?.get(key) ?: words["en"]?.get(key) ?: key

    fun has(
        key: String,
        language: String,
    ): Boolean = words[language]?.containsKey(key) == true

    /** The form of [key] that fits a number: `key.one`, `key.few` and so on, else `key.other`. */
    fun plural(
        key: String,
        count: Int,
        language: String,
    ): String {
        val form = key + "." + PluralCategory.of(count, language).name.lowercase()
        return words[language]?.get(form) ?: words[language]?.get("$key.other") ?: words["en"]?.get("$key.other") ?: text(key, language)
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
            return if (isRtl == (language == "ar")) value else "\u2068$value\u2069"
        }

        /** A user name with its @. One without letters runs from left to right as well. */
        fun handle(
            name: String,
            language: String,
        ): String {
            val isRtl = WritingDirection.ofFirstLetter(name) ?: false
            if (isRtl == (language == "ar")) return "@$name"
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
