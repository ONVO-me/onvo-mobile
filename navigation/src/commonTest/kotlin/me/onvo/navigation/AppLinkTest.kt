package me.onvo.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLinkTest {
    private val site = "https://onvo.me"
    private val room = "0123456789abcdef0123"
    private val shared = "link_0123456789abcdef0123456789abcdef01234567"

    private fun link(text: String): AppLink? = AppLink.parse(text, site)

    /** Reads every path of the site and compares it with what it should open. */
    private fun check(vararg pairs: Pair<String, AppLink>) {
        for ((path, expected) in pairs) assertEquals(expected, link("$site/$path"), path)
    }

    @Test
    fun games() = check(
        "games" to AppLink.Store(),
        "games/category/racing" to AppLink.Store("racing"),
        "games?category=racing" to AppLink.Store("racing"),
        "games/mosslight" to AppLink.Game("mosslight"),
        "games/mosslight?createRoom=1" to AppLink.CreateRoom("mosslight"),
        "games/mosslight/play" to AppLink.Play("mosslight"),
        "games/share/$shared" to AppLink.Play(shared),
        "games/$shared/play" to AppLink.Play(shared),
        "games/mosslight/preview/12" to AppLink.Preview("mosslight", 12),
        "games?view=library&shelf=played" to AppLink.Library(AppLink.LibraryShelf.Played),
        "library/played" to AppLink.Library(AppLink.LibraryShelf.Played),
        "library" to AppLink.Library(),
    )

    @Test
    fun rooms() = check(
        "games/mosslight/rooms/$room" to AppLink.Room("mosslight", room),
        "game/mosslight?join=$room" to AppLink.Room("mosslight", room),
        "rooms" to AppLink.Rooms(),
        "rooms/game/mosslight,nightfall" to AppLink.Rooms(listOf("mosslight", "nightfall")),
        // A room ID that is not one falls back to the rooms of the game, never to a join.
        "games/mosslight/rooms/ABC" to AppLink.Rooms(listOf("mosslight")),
        "game/mosslight?join=../../x" to AppLink.Play("mosslight"),
    )

    @Test
    fun peopleAndPosts() {
        check(
            "" to AppLink.Home(),
            "@lina" to AppLink.Profile("lina"),
            "lina/msg/42" to AppLink.Thread("42"),
            "timeline/42" to AppLink.Thread("42"),
            "home?filter=following" to AppLink.Home(AppLink.HomeFeed.Following),
            "stories/9" to AppLink.Story("9"),
            "@terms" to AppLink.Profile("terms"),
            "maya#message" to AppLink.Ask("maya"),
            "maya?story=42" to AppLink.Story("42", owner = "maya"),
            "maya?story=x" to AppLink.Profile("maya"),
            "maya/games" to AppLink.Profile("maya", AppLink.ProfileSection.Games),
            "@licenses" to AppLink.Profile("licenses"),
            "saved" to AppLink.Bookmarks,
            "id" to AppLink.MyLink,
        )
        assertEquals(AppLink.Profile("lina", AppLink.ProfileSection.Games), link("https://www.onvo.me/lina/games"))
    }

    @Test
    fun theAddressOfAReply() = check(
        "maya/msg/42#reply-7" to AppLink.Thread("42", "7"),
        "thread/42#reply-7" to AppLink.Thread("42", "7"),
        "timeline/42#reply-7" to AppLink.Thread("42", "7"),
        "thread/42#reply-x" to AppLink.Thread("42"),
        "thread/42#top" to AppLink.Thread("42"),
    )

    @Test
    fun inboxAndSettings() {
        check(
            "inbox/direct/lina" to AppLink.Direct("lina"),
            "inbox/groups/7" to AppLink.Group("7"),
            "inbox/anonymous/7" to AppLink.Question("7"),
            "inbox" to AppLink.Inbox,
            "settings/mcp" to AppLink.Settings(AppLink.SettingsSection.Agents),
            "settings/premium" to AppLink.Settings(AppLink.SettingsSection.Membership),
            "settings" to AppLink.Settings(),
            "settings/mcp?request=r1" to AppLink.AgentRequest("r1"),
        )
        assertEquals(AppLink.Shelf(AppLink.InboxShelf.Archive), link("onvo://inbox/archive"))
        assertEquals(AppLink.Shelf(AppLink.InboxShelf.Sent), link("onvo://inbox/sent"))
        assertEquals(AppLink.Inbox, link("onvo://inbox/else"))
    }

    /** These parts end up in addresses of the server. */
    @Test
    fun partsThatLeadElsewhere() = check(
        "discover/music" to AppLink.FeedCategory("music"),
        "discover/..%2Fusers" to AppLink.Home(),
        "settings/mcp?request=..%2Fusers" to AppLink.Settings(AppLink.SettingsSection.Agents),
        "settings/mcp?request=" + "a".repeat(129) to AppLink.Settings(AppLink.SettingsSection.Agents),
        "inbox/direct/@.." to AppLink.Inbox,
    )

    @Test
    fun projectsAndPlans() = check(
        "my-games?project=mosslight&tab=link" to AppLink.Project("mosslight", AppLink.ProjectSection.Link),
        "my-games?project=mosslight" to AppLink.Project("mosslight"),
        "my-games?create=1" to AppLink.Build,
        "my-games/drafts" to AppLink.Projects(AppLink.ProjectFilter.Drafts),
        "studio?remix=mosslight" to AppLink.Remix("mosslight"),
        "studio/remix/mosslight" to AppLink.Remix("mosslight"),
        "studio?game=mosslight" to AppLink.Project("mosslight"),
        "pricing" to AppLink.Membership(),
        "pricing?upgrade=creator" to AppLink.Membership(AppLink.Plan.Creator),
    )

    @Test
    fun mailsOfTheAccount() = check(
        "reset-password?token=abc" to AppLink.ResetPassword("abc"),
        "reset-password" to AppLink.SignIn,
        "verify-email?token=abc" to AppLink.VerifyEmail("abc"),
        "login" to AppLink.SignIn,
    )

    @Test
    fun ourOwnScheme() {
        assertEquals(AppLink.Game("mosslight"), link("onvo://games/mosslight"))
        assertEquals(AppLink.Profile("lina"), link("onvo://@lina"))
        assertEquals(AppLink.Page("https://onvo.me/terms"), link("onvo://terms"))
    }

    @Test
    fun pagesWithoutAScreen() {
        for (path in listOf("terms", "privacy", "safety", "blog/news", "docs", "llms.txt", "lina/unknown", "games/Not_A_Game", "licenses")) {
            assertEquals(AppLink.Page("$site/$path"), link("$site/$path"), path)
        }
        val consent = "https://onvo.me/authorize?client_id=tv"
        assertEquals(AppLink.Authorize(consent), link(consent))
    }

    @Test
    fun foreignAddresses() {
        for (
        text in
        listOf(
            "https://example.com/games/mosslight",
            "https://onvo.me.example.com/games/mosslight",
            "https://onvo.me:8443/games/mosslight",
            "https://onvo.me@example.com/games/mosslight",
            "https://example.com\\@onvo.me/games/mosslight",
            "javascript:alert(1)",
            "file:///games/mosslight",
            "intent://games/mosslight#Intent;end",
            "",
        )
        ) {
            assertNull(link(text), text)
        }
    }

    /** What the app shares opens the same screen again. */
    @Test
    fun sharedAddressesComeBack() {
        val address = PublicAddress("$site/")
        val links =
            listOf(
                AppLink.Thread("42", "7"),
                AppLink.Story("42", owner = "maya"),
                AppLink.Story("42"),
                AppLink.Profile("maya", AppLink.ProfileSection.Replies),
                AppLink.Ask("maya"),
                AppLink.FeedCategory("music"),
                AppLink.Store(),
                AppLink.Store("racing"),
                AppLink.Game("mosslight"),
                AppLink.Play("mosslight"),
                AppLink.Play(shared),
                AppLink.Room("mosslight", room),
                AppLink.Rooms(),
                AppLink.Rooms(listOf("a", "b")),
                AppLink.Membership(),
                AppLink.Page("$site/terms"),
            )
        for (link in links) assertEquals(link, address.read(address.of(link).orEmpty()), "$link")
        assertEquals("https://onvo.me/maya/msg/42#reply-7", address.post("42", owner = "maya", reply = "7"))
        assertEquals(AppLink.Game("mosslight"), address.read(address.game("mosslight", invites = true)))
        assertEquals("onvo.me/maya", PublicAddress.short(address.profile("maya")))
        assertNull(address.of(AppLink.Inbox))
    }
}
