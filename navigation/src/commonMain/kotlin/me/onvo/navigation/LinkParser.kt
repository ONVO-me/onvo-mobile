package me.onvo.navigation

import me.onvo.core.net.WebAddress

/** What this address points at. Null when it is not one of ours. */
fun AppLink.Companion.parse(
    url: String,
    site: String,
): AppLink? {
    val own = WebAddress.parse(site) ?: return null
    val address = WebAddress.parse(url) ?: return null
    return LinkParser(address, own).link()
}

/** Reads `https://onvo.me/games/x` and `onvo://games/x` the same way. */
private class LinkParser(
    private val url: WebAddress,
    private val site: WebAddress,
) {
    private val query = url.query

    fun link(): AppLink? {
        val path = path() ?: return null
        val first = path.firstOrNull() ?: return AppLink.Home()
        val rest = path.drop(1)
        return known(first, rest) ?: member(first, rest) ?: AppLink.Page(webAddress(path))
    }

    private fun path(): List<String>? = when {
        url.scheme == "onvo" -> if (url.host.isEmpty()) url.path else listOf(WebAddress.decode(url.host)) + url.path
        url.isOn(site) -> url.path
        else -> null
    }

    /** The page on the site, also for an `onvo://` address. */
    private fun webAddress(path: List<String>): String {
        if (url.scheme != "onvo") return url.toString()
        val page = site.toString().trimEnd('/') + "/" + path.joinToString("/", transform = WebAddress::encode)
        return if (url.rawQuery == null) page else page + "?" + url.rawQuery
    }

    // Pages with a name of their own

    private fun known(
        first: String,
        rest: List<String>,
    ): AppLink? {
        val next = rest.firstOrNull()
        return when (first.lowercase()) {
            "home", "timeline", "posts" ->
                when {
                    next != null && isNumber(next) -> AppLink.Thread(next, reply())
                    next == "following" || (next == null && query["filter"] == "following") -> AppLink.Home(AppLink.HomeFeed.Following)
                    next == "games" || (next == null && query["filter"] == "games") -> AppLink.Home(AppLink.HomeFeed.Games)
                    next == null && query["post"] != null -> AppLink.NewPost(query["post"].orEmpty().take(1000))
                    next == null && query["story"] == "new" -> AppLink.NewStory
                    next != null -> null
                    else -> AppLink.Home()
                }
            "thread" -> next?.takeIf(::isNumber)?.let { AppLink.Thread(it, reply()) }
            "stories" -> next?.takeIf(::isNumber)?.let { AppLink.Story(it) }
            "discover" -> next?.takeIf(::isSlug)?.let(AppLink::FeedCategory) ?: AppLink.Home()
            "bookmarks", "saved" -> AppLink.Bookmarks
            "notifications" -> AppLink.Notifications
            "id" -> AppLink.MyLink
            "profile" -> next?.let(::handle)?.let { AppLink.Profile(it) }
            "games" -> games(rest)
            "g", "game" ->
                if (rest.size == 3 && rest[1] == "i" && isGame(rest[0]) && isPersonalLink(rest[2])) {
                    AppLink.PersonalLink(rest[0], rest[2])
                } else if (next == null) {
                    games(rest)
                } else {
                    play(next)
                }
            "rooms" ->
                if (next == "game" && rest.size > 1) {
                    AppLink.Rooms(rest[1].split(',').filter(::isGame))
                } else {
                    AppLink.Rooms()
                }
            "library" -> AppLink.Library(shelf(next))
            "studio" -> studio(rest)
            "my-games" -> projects(next)
            "pricing" -> AppLink.Membership(named<AppLink.Plan>(query["upgrade"]))
            "inbox" -> inbox(rest)
            "settings" -> settings(next)
            "login", "signup", "forgot-password" -> AppLink.SignIn
            "reset-password" -> query["token"]?.let(AppLink::ResetPassword) ?: AppLink.SignIn
            "verify-email" -> AppLink.VerifyEmail(query["token"].orEmpty())
            "authorize" -> AppLink.Authorize(webAddress(listOf(first) + rest))
            else -> null
        }
    }

    private fun settings(next: String?): AppLink {
        if (next == "profile" && url.fragment == "looks") return AppLink.Looks
        if (next == "premium" && url.fragment == "ring") return AppLink.Ring
        val request = query["request"]
        if (next == "mcp" && request != null && isRequest(request)) return AppLink.AgentRequest(request)
        return AppLink.Settings(AppLink.SettingsSection.entries.firstOrNull { it.slug == next })
    }

    private fun studio(rest: List<String>): AppLink {
        val remix = if (rest.firstOrNull() == "remix") rest.getOrNull(1) else query["remix"]
        if (remix != null && isGame(remix)) return AppLink.Remix(remix)
        val game = query["game"]
        return if (game != null && isGame(game)) AppLink.Project(game) else AppLink.Build
    }

    private fun projects(next: String?): AppLink {
        if (query["create"] == "1") return AppLink.Build
        val game = query["project"]
        if (game != null && isGame(game)) return AppLink.Project(game, named<AppLink.ProjectSection>(query["tab"]))
        return AppLink.Projects(named<AppLink.ProjectFilter>(next) ?: AppLink.ProjectFilter.All)
    }

    private fun games(rest: List<String>): AppLink? {
        val first = rest.firstOrNull() ?: return gamesPage()
        val second = rest.getOrNull(1)
        when (first) {
            "category" -> return AppLink.Store(second)
            "library" -> return AppLink.Library(shelf(second))
            "mine" -> return AppLink.Projects()
            "share" -> return second?.let(::play)
        }
        if (!isGame(first)) return null
        return when (second) {
            null -> if (query["createRoom"] == "1") AppLink.CreateRoom(first) else AppLink.Game(first)
            "play" -> play(first)
            "rooms" -> rest.getOrNull(2)?.takeIf(::isRoom)?.let { AppLink.Room(first, it) } ?: AppLink.Rooms(listOf(first))
            "preview" ->
                rest
                    .getOrNull(2)
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { AppLink.Preview(first, it) }
            else -> AppLink.Game(first)
        }
    }

    private fun gamesPage(): AppLink = when (query["view"]) {
        "rooms" -> AppLink.Rooms()
        "library" -> AppLink.Library(shelf(query["shelf"]))
        "create" -> AppLink.Build
        "studio" -> AppLink.Projects()
        else -> AppLink.Store(query["category"])
    }

    private fun play(game: String): AppLink? {
        if (!isGame(game)) return null
        val room = query["join"]
        return if (room != null && isRoom(room)) AppLink.Room(game, room) else AppLink.Play(game)
    }

    private fun inbox(rest: List<String>): AppLink {
        named<AppLink.InboxShelf>(rest.firstOrNull())?.let { return AppLink.Shelf(it) }
        val id = rest.getOrNull(1) ?: return AppLink.Inbox
        return when (rest[0]) {
            "direct" -> handle(id)?.let(AppLink::Direct)
            "groups" -> id.takeIf(::isNumber)?.let(AppLink::Group)
            "anonymous" -> id.takeIf(::isNumber)?.let(AppLink::Question)
            else -> null
        } ?: AppLink.Inbox
    }

    // onvo.me/name

    private fun member(
        first: String,
        rest: List<String>,
    ): AppLink? {
        val name = handle(first) ?: return null
        return when (val section = rest.firstOrNull()) {
            null -> {
                val story = query["story"]
                when {
                    story != null && isNumber(story) -> AppLink.Story(story, owner = name)
                    url.fragment == "message" -> AppLink.Ask(name)
                    else -> AppLink.Profile(name)
                }
            }
            "msg" -> rest.getOrNull(1)?.takeIf(::isNumber)?.let { AppLink.Thread(it, reply()) }
            else -> named<AppLink.ProfileSection>(section)?.let { AppLink.Profile(name, it) }
        }
    }

    /** A member's name without its @, or null when it can not be one. */
    private fun handle(raw: String): String? {
        val isExplicit = raw.startsWith('@')
        val name = if (isExplicit) raw.drop(1) else raw
        if (name.length !in 1..60 || name.any { it !in NAME_CHARACTERS } || name.all { it == '.' }) return null
        if (isExplicit) return name
        val lower = name.lowercase()
        // robots.txt, llms.txt and other files. Older names may contain a dot.
        return if (lower in reserved || fileEndings.any(lower::endsWith)) null else name
    }

    // Parts

    private fun shelf(name: String?) = named<AppLink.LibraryShelf>(name) ?: AppLink.LibraryShelf.Saved

    /** `#reply-42` names one reply in the thread. */
    private fun reply(): String? = url.fragment
        ?.takeIf { it.startsWith("reply-") }
        ?.removePrefix("reply-")
        ?.takeIf(::isNumber)

    private fun isNumber(text: String) = text.length in 1..19 && text.all { it in '0'..'9' } && text[0] != '0'

    private fun isGame(text: String) =
        text.length in 1..63 && isLowerAlphanumeric(text[0]) && text.all { isLowerAlphanumeric(it) || it == '-' || it == '_' }

    /** The ID of a request becomes a part of an address of the server, so nothing else passes. */
    private fun isRequest(text: String) = text.length <= 128 && isSlug(text)

    private fun isSlug(text: String) = text.isNotEmpty() && text.all { isLowerAlphanumeric(it) || it in 'A'..'Z' || it == '-' || it == '_' }

    private fun isRoom(text: String) = text.length == 20 && text.all { it in '0'..'9' || it in 'a'..'f' }

    private fun isPersonalLink(text: String) = text.length == 32 && text.all { it in '0'..'9' || it in 'a'..'f' }

    private fun isLowerAlphanumeric(char: Char) = char in 'a'..'z' || char in '0'..'9'

    /** The words of addresses are the names of the entries in lower case. */
    private inline fun <reified T : Enum<T>> named(word: String?): T? = enumValues<T>().firstOrNull { it.name.lowercase() == word }

    private companion object {
        const val NAME_CHARACTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_.-"
        val fileEndings = listOf(".txt", ".xml", ".json", ".ico", ".png", ".svg", ".js", ".md", ".html")

        /** Names that belong to the site. A member can not have them. */
        val reserved =
            (
                "_next about api app ar art ask assets authorize blog bookmarks dashboard dashboard-preview design discover docs " +
                    "docs-raw en events features film flags fonts forgot-password g game games home icons id inbox join library licenses login " +
                    "logout my-games notifications oauth oauth-callback people posts pricing privacy profile providers reset-password " +
                    "rooms safety search settings share showcase signup snap-redirect social stills studio terms thread timeline ui v3 " +
                    "verify-code verify-email"
            ).split(' ').toSet()
    }
}
