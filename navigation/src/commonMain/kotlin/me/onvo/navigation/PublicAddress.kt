package me.onvo.navigation

import me.onvo.core.net.WebAddress

/**
 * The addresses that people share. Every one of them opens the right screen again through
 * `AppLink.parse`, and works in a browser for people without the app.
 */
class PublicAddress(
    site: String,
) {
    /** Without a slash at the end. */
    val site: String = site.trimEnd('/')

    /** Reads an address of this site. */
    fun read(url: String): AppLink? = AppLink.parse(url, site)

    fun page(path: String): String = "$site/" + path.trimStart('/')

    fun profile(username: String): String = address(username)

    /** The profile with its box for anonymous messages open. */
    fun ask(username: String): String = profile(username) + "#message"

    /** Without the name of its author, the address goes through a page that knows it. */
    fun post(
        id: String,
        owner: String? = null,
        reply: String? = null,
    ): String {
        val post = if (owner.isNullOrEmpty()) address("thread", id) else address(owner, "msg", id)
        return if (reply == null) post else "$post#reply-$reply"
    }

    fun story(
        id: String,
        owner: String,
    ): String = profile(owner) + "?story=" + WebAddress.encode(id)

    /** Also for a private `link_…` game. [invites] shows "Play with me" on the page. */
    fun game(
        id: String,
        invites: Boolean = false,
    ): String = when {
        id.startsWith(PRIVATE_LINK) -> address("games", "share", id)
        invites -> address("games", id) + "?invite=1"
        else -> address("games", id)
    }

    fun room(
        game: String,
        id: String,
    ): String = address("games", game, "rooms", id)

    fun personalLink(
        game: String,
        id: String,
    ): String = address("g", game, "i", id)

    /** The address of the screen behind a link. Null for screens that only belong to the viewer. */
    fun of(link: AppLink): String? = when (link) {
        is AppLink.Thread -> post(link.post, reply = link.message)
        is AppLink.Story -> link.owner?.let { story(link.id, it) } ?: address("stories", link.id)
        is AppLink.Profile -> profile(link.handle) + link.section?.let { "/" + it.name.lowercase() }.orEmpty()
        is AppLink.Ask -> ask(link.handle)
        is AppLink.FeedCategory -> address("discover", link.slug)
        is AppLink.Store -> link.category?.let { address("games", "category", it) } ?: address("games")
        is AppLink.Game -> game(link.id)
        is AppLink.GameReplies -> game(link.id)
        is AppLink.Play -> if (link.id.startsWith(PRIVATE_LINK)) game(link.id) else address("games", link.id, "play")
        is AppLink.PersonalLink -> personalLink(link.game, link.id)
        is AppLink.Room -> room(link.game, link.id)
        is AppLink.Rooms -> if (link.games.isEmpty()) address("rooms") else "$site/rooms/game/" + link.games.joinToString(",")
        is AppLink.Membership -> address("pricing")
        is AppLink.Page -> link.url
        else -> null
    }

    private fun address(vararg parts: String): String = site + parts.joinToString("") { "/" + WebAddress.encode(it) }

    companion object {
        /** Games that only open for people who have their address. */
        const val PRIVATE_LINK = "link_"

        /** Without the scheme, as people write it: onvo.me/maya. */
        fun short(address: String): String = address.substringAfter("://")
    }
}
