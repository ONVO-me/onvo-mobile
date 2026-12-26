package me.onvo.design.media

/** Turns media addresses from API responses into complete ones, and knows which sizes the CDN keeps. */
object MediaUrl {
    /** Where relative addresses such as `/mark.svg` live. The app sets it at its start; until then they lead nowhere. */
    var webOrigin: String = ""

    /**
     * Addresses are absolute, inline (`data:`) or relative to the web origin. Null for anything else:
     * an address from the server never opens a file or a script.
     */
    fun resolve(
        raw: String?,
        origin: String = webOrigin,
    ): String? {
        val address = raw?.trim().orEmpty()
        if (address.isEmpty() || address.any { it.code < 0x20 }) return null
        val scheme = schemeOf(address)
        return when {
            scheme == "https" || scheme == "http" -> address.takeIf { it.substringAfter("://", "").substringBefore('/').isNotEmpty() }
            scheme == "data" -> address
            scheme != null -> null
            address.startsWith("//") -> "https:$address"
            origin.isEmpty() -> null
            else -> origin.trimEnd('/') + "/" + address.trimStart('/')
        }
    }

    /** The stored size that is just large enough for [target], or the address itself. */
    fun rendition(
        url: String,
        target: ImageTarget,
    ): String {
        val family = familyOf(url) ?: return url
        val best = family.firstOrNull { target.isCovered(it.width, it.height) } ?: family.last()
        return withFolder(url, best.folder)
    }

    /** The smallest stored size, to stand in while a large one loads. Null when there is only one. */
    fun preview(url: String): String? = familyOf(url)?.let { withFolder(url, it.first().folder) }

    /** One name for all stored sizes of a picture. It is the address of the largest. */
    fun identity(url: String): String = familyOf(url)?.let { withFolder(url, it.last().folder) } ?: url

    /** Every stored size of a picture, the largest first. */
    internal fun renditions(url: String): List<String> = familyOf(url)?.asReversed()?.map { withFolder(url, it.folder) } ?: listOf(url)

    private fun schemeOf(address: String): String? {
        val end = address.indexOf(':')
        if (end <= 0) return null
        val scheme = address.substring(0, end)
        return scheme.lowercase().takeIf { name -> name.all { it in 'a'..'z' || it in '0'..'9' || it in "+-." } }
    }

    /** The CDN names a size with the folder that holds the file: `…/game_full/<file>.webp`. */
    private class Rendition(
        val folder: String,
        val width: Int,
        val height: Int,
    )

    /**
     * Sizes with the same framing, smallest first. They match `variantsFor` in the upload service of
     * the API. Story thumbnails are missing on purpose: they are cropped differently.
     */
    private val families =
        listOf(
            listOf(Rendition("game_thumb", 480, 270), Rendition("game_card", 896, 504), Rendition("game_full", 1600, 900)),
            listOf(Rendition("header_compact", 880, 264), Rendition("header", 1920, 576)),
            listOf(Rendition("profile", 192, 192), Rendition("profile_large", 512, 512)),
        )

    private fun familyOf(url: String): List<Rendition>? {
        val folder = folderRange(url)?.let(url::substring) ?: return null
        return families.firstOrNull { family -> family.any { it.folder == folder } }
    }

    /** Where the name of the folder that holds the file stands in the address. */
    private fun folderRange(url: String): IntRange? {
        if (!url.startsWith("http", ignoreCase = true)) return null
        val pathEnd = url.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) url.length else it }
        val pathStart = url.indexOf('/', startIndex = url.indexOf("://") + 3)
        if (pathStart < 0) return null
        val fileSlash = url.lastIndexOf('/', pathEnd - 1)
        val folderSlash = url.lastIndexOf('/', fileSlash - 1)
        return if (folderSlash < pathStart || fileSlash <= folderSlash + 1) null else folderSlash + 1 until fileSlash
    }

    private fun withFolder(
        url: String,
        name: String,
    ): String = folderRange(url)?.let { url.replaceRange(it, name) } ?: url
}
