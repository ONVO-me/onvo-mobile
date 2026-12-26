package me.onvo.domain.account

/** What to call a session in the list of devices. */
object DeviceNames {
    enum class Kind { Phone, Tablet, Computer, Other }

    /** @property name "Pixel 9", "Chrome · macOS". Null: use the translated word for [kind]. */
    data class Label(
        val kind: Kind,
        val name: String?,
    )

    fun label(
        platform: String?,
        model: String?,
        manufacturer: String? = null,
    ): Label {
        val text = model.orEmpty().trim()
        if (text.startsWith("Mozilla/")) return browser(text)
        return when (platform) {
            "ios" -> {
                val name =
                    iPhones[text] ?: when {
                        ',' in text -> if (text.startsWith("iPad")) "iPad" else "iPhone"
                        else -> text.ifEmpty { "iPhone" }
                    }
                Label(if (name.startsWith("iPad")) Kind.Tablet else Kind.Phone, name)
            }
            "android" -> Label(Kind.Phone, android(text, manufacturer.orEmpty().trim()))
            "web" -> Label(Kind.Computer, text.ifEmpty { null })
            else -> Label(Kind.Other, text.ifEmpty { null })
        }
    }

    /** A bare "SM-S928B" says little, so the maker stands in front when the model does not name it. */
    private fun android(
        model: String,
        manufacturer: String,
    ): String? = when {
        model.isEmpty() -> null
        manufacturer.isEmpty() || manufacturer.equals("Google", ignoreCase = true) -> model
        model.startsWith(manufacturer, ignoreCase = true) -> model
        else -> manufacturer.replaceFirstChar(Char::uppercaseChar) + " " + model
    }

    private val systems =
        listOf(
            Triple("iPhone", "iPhone", Kind.Phone),
            Triple("iPad", "iPad", Kind.Tablet),
            Triple("Android", "Android", Kind.Phone),
            Triple("Macintosh", "macOS", Kind.Computer),
            Triple("Windows", "Windows", Kind.Computer),
            Triple("Linux", "Linux", Kind.Computer),
        )

    /**
     * The web stores only the first 100 characters of its user agent, which often cuts the
     * browser's own token. Match what is left of it.
     */
    private fun browser(agent: String): Label {
        val system = systems.firstOrNull { it.first in agent }
        val tail = agent.substringAfter("like Gecko) ", "")

        fun cut(token: String) = tail.isNotEmpty() && (tail.startsWith(token) || token.startsWith(tail))
        val name =
            when {
                "Edg" in agent -> "Edge"
                "Firefox" in agent || cut("FxiOS") -> "Firefox"
                cut("Chrome") || cut("CriOS") -> "Chrome"
                cut("Version") || "Safari" in agent -> "Safari"
                else -> null
            }
        return Label(system?.third ?: Kind.Computer, listOfNotNull(name, system?.second).joinToString(" · ").ifEmpty { null })
    }

    /** iPhones that can run the app. Anything newer reads "iPhone". */
    private val iPhones =
        mapOf(
            "iPhone11,2" to "iPhone XS",
            "iPhone11,4" to "iPhone XS Max",
            "iPhone11,6" to "iPhone XS Max",
            "iPhone11,8" to "iPhone XR",
            "iPhone12,1" to "iPhone 11",
            "iPhone12,3" to "iPhone 11 Pro",
            "iPhone12,5" to "iPhone 11 Pro Max",
            "iPhone12,8" to "iPhone SE",
            "iPhone13,1" to "iPhone 12 mini",
            "iPhone13,2" to "iPhone 12",
            "iPhone13,3" to "iPhone 12 Pro",
            "iPhone13,4" to "iPhone 12 Pro Max",
            "iPhone14,4" to "iPhone 13 mini",
            "iPhone14,5" to "iPhone 13",
            "iPhone14,2" to "iPhone 13 Pro",
            "iPhone14,3" to "iPhone 13 Pro Max",
            "iPhone14,6" to "iPhone SE",
            "iPhone14,7" to "iPhone 14",
            "iPhone14,8" to "iPhone 14 Plus",
            "iPhone15,2" to "iPhone 14 Pro",
            "iPhone15,3" to "iPhone 14 Pro Max",
            "iPhone15,4" to "iPhone 15",
            "iPhone15,5" to "iPhone 15 Plus",
            "iPhone16,1" to "iPhone 15 Pro",
            "iPhone16,2" to "iPhone 15 Pro Max",
            "iPhone17,3" to "iPhone 16",
            "iPhone17,4" to "iPhone 16 Plus",
            "iPhone17,1" to "iPhone 16 Pro",
            "iPhone17,2" to "iPhone 16 Pro Max",
            "iPhone17,5" to "iPhone 16e",
            "iPhone18,3" to "iPhone 17",
            "iPhone18,1" to "iPhone 17 Pro",
            "iPhone18,2" to "iPhone 17 Pro Max",
            "iPhone18,4" to "iPhone Air",
        )
}
