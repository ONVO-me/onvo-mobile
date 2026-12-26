package me.onvo.composeApp.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.BuildSection
import me.onvo.navigation.GamesSection
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason

/** Where taps and links lead, and that none gets lost. */
class OnvoRouterTest {
    private fun member(saved: ShellPlace? = null) = OnvoRouter(saved).apply { setAccount("1") }

    private fun guest() = OnvoRouter().apply { setAccount(null) }

    private fun OnvoRouter.routes(tab: AppTab = place.value.tab) = place.value.stackOf(tab).map { it.route }

    private fun OnvoRouter.sheets() = place.value.sheets.map { it.sheet }

    @Test
    fun everyTabKeepsItsOwnPages() {
        val router = member()
        router.open(Route.Search)
        router.select(AppTab.Games)
        router.open(Route.Game("mosslight"))
        router.select(AppTab.Home)
        assertEquals(listOf<Route>(Route.Search), router.routes())
        router.select(AppTab.Games)
        assertEquals(listOf<Route>(Route.Game("mosslight")), router.routes())
    }

    @Test
    fun aTapOnTheOpenTabGoesToItsRootAndThenToTheTop() = runTest(UnconfinedTestDispatcher()) {
        val router = member()
        var retaps = 0
        val home = backgroundScope.launch { router.retaps(AppTab.Home).collect { retaps += 1 } }
        router.open(Route.Search)
        router.open(Route.Profile("sam"))
        router.select(AppTab.Home)
        assertEquals(emptyList(), router.routes())
        assertEquals(0, retaps)
        router.select(AppTab.Home)
        assertEquals(1, retaps)
        router.select(AppTab.Games)
        router.select(AppTab.Games)
        assertEquals(1, retaps)
        home.cancel()
    }

    @Test
    fun aDoubleTapPushesOnce() {
        val router = member()
        router.open(Route.Thread("5"))
        router.open(Route.Thread("5"))
        assertEquals(1, router.routes().size)
    }

    @Test
    fun theSamePageTwiceInOneStackHasTwoStates() {
        val router = member()
        router.open(Route.Profile("sam"))
        router.open(Route.Thread("5"))
        router.open(Route.Profile("sam"))
        val (first, _, last) = router.place.value.stack
        assertNotEquals(first.id, last.id)
    }

    @Test
    fun backClosesTheSheetThenThePageThenGoesHomeThenLeaves() {
        val router = member()
        router.select(AppTab.Games)
        router.open(Route.Game("mosslight"))
        router.present(Sheet.MyLink)
        assertTrue(router.goBack())
        assertEquals(emptyList(), router.sheets())
        assertTrue(router.goBack())
        assertEquals(emptyList(), router.routes(AppTab.Games))
        assertEquals(AppTab.Games, router.tab.value)
        assertTrue(router.goBack())
        assertEquals(AppTab.Home, router.tab.value)
        assertFalse(router.goBack())
    }

    @Test
    fun sheetsStackAndClosingOneClosesWhatItOpened() {
        val router = member()
        router.present(Sheet.Story("1"))
        val story =
            router.place.value.sheets
                .single()
                .id
        router.present(Sheet.Membership())
        router.present(Sheet.MyLink)
        router.dismiss()
        assertEquals(listOf(Sheet.Story("1"), Sheet.Membership()), router.sheets())
        router.closed(story)
        assertEquals(emptyList(), router.sheets())
        router.closed(story)
    }

    @Test
    fun whatOpensMakesTheRunningGameSmall() {
        val router = member()
        var made = 0
        router.makeRoom = { made += 1 }
        router.open(Route.Search)
        router.present(Sheet.MyLink)
        router.open(Route.Bookmarks, AppTab.You)
        assertEquals(3, made)
        router.select(AppTab.Home)
        router.goBack()
        assertEquals(3, made)
    }

    // Members and guests

    @Test
    fun aGuestSignsInAndThenTheActionHappens() {
        val router = guest()
        router.open(Route.Game("mosslight"))
        router.present(Sheet.Story("1"))
        var done = 0
        router.asMember(SignInReason.React) { done += 1 }
        assertEquals(listOf(Sheet.Story("1"), Sheet.SignIn(SignInReason.React)), router.sheets())
        assertEquals(0, done)

        router.setAccount("1")
        assertEquals(1, done)
        assertEquals(listOf<Sheet>(Sheet.Story("1")), router.sheets())
        assertEquals(listOf<Route>(Route.Game("mosslight")), router.routes())
        router.setAccount("1")
        assertEquals(1, done)
    }

    @Test
    fun aGuestWhoClosedTheSignInGetsNoSurpriseLater() {
        val closings: List<(OnvoRouter) -> Unit> =
            listOf({ it.dismiss() }, { it.open(AppLink.Game("a")) }, { it.goBack() }, { it.open(Route.Search) })
        for (close in closings) {
            val router = guest()
            var done = false
            router.asMember(SignInReason.Follow) { done = true }
            close(router)
            router.setAccount("1")
            assertFalse(done)
        }
    }

    @Test
    fun askingTwiceShowsOneSignInWithTheNewestReason() {
        val router = guest()
        router.asMember(SignInReason.Follow) {}
        router.asMember(SignInReason.Rate) {}
        assertEquals(listOf<Sheet>(Sheet.SignIn(SignInReason.Rate)), router.sheets())
    }

    @Test
    fun anotherAccountStartsFresh() {
        val router = member()
        router.open(AppLink.Library(AppLink.LibraryShelf.Played))
        router.open(Route.Direct("sam"), AppTab.Inbox)
        router.present(Sheet.MyLink)
        router.remix.put("mosslight")
        val used = router.place.value.nextId
        router.setAccount("2")
        assertEquals(ShellPlace(account = "2", visit = 1, nextId = used), router.place.value)
        assertNull(router.remix.value.value)

        router.open(Route.Search)
        router.setAccount(null)
        assertEquals(emptyList(), router.routes())
        assertFalse(router.isMember.value)
    }

    // Links

    @Test
    fun aLinkWaitsWhileTheShellIsReplaced() {
        val router = member()
        router.receive(AppLink.Game("mosslight"))
        assertTrue(router.hasWaiting)
        router.ready()
        assertFalse(router.hasWaiting)
        assertEquals(listOf<Route>(Route.Game("mosslight")), router.routes(AppTab.Games))

        // The next shell is there before the last one has gone.
        router.ready()
        router.notReady()
        router.receive(AppLink.Game("nightfall"))
        assertFalse(router.hasWaiting)

        // The other way round the link waits for a moment.
        router.notReady()
        router.receive(AppLink.Shelf(AppLink.InboxShelf.Archive))
        assertTrue(router.hasWaiting)
        router.ready()
        assertEquals(AppTab.Inbox, router.tab.value)
        assertEquals(listOf<Route>(Route.InboxShelf(AppLink.InboxShelf.Archive)), router.routes())
    }

    @Test
    fun aLinkForMembersWaitsForTheSignIn() {
        val router = guest()
        router.ready()
        router.receive(AppLink.Direct("sam"))
        assertEquals(listOf<Sheet>(Sheet.SignIn(SignInReason.Messages)), router.sheets())
        assertEquals(AppTab.Home, router.tab.value)
        router.setAccount("1")
        assertEquals(listOf<Route>(Route.Direct("sam")), router.routes(AppTab.Inbox))
        assertEquals(AppTab.Inbox, router.tab.value)
    }

    @Test
    fun aLinkClosesTheSheetsThatWereOpen() {
        val router = member()
        router.open(Route.Search)
        router.present(Sheet.MyLink)
        router.open(AppLink.Room("mosslight", "0123456789abcdef0123"))
        assertEquals(listOf<Sheet>(Sheet.RoomPreview("mosslight", "0123456789abcdef0123")), router.sheets())
        // Behind it stays whatever the person was doing.
        assertEquals(listOf<Route>(Route.Search), router.routes())
        router.open(AppLink.Thread("5"))
        assertEquals(emptyList(), router.sheets())
        assertEquals(listOf<Route>(Route.Thread("5")), router.routes())
    }

    @Test
    fun roomsOfSeveralGames() {
        val router = member()
        router.open(AppLink.Rooms(listOf("a", "b")))
        assertEquals(GamesSection.Rooms, router.gamesSection.value)
        assertEquals(listOf("a", "b"), router.roomGames.value.value)
        router.open(AppLink.Rooms(listOf("a")))
        assertNull(router.roomGames.value.value)
        assertEquals(listOf<Route>(Route.Rooms("a")), router.routes(AppTab.Games))
    }

    @Test
    fun repliesOfAGameLeadBackToTheGame() {
        val router = member()
        router.open(AppLink.GameReplies("mosslight", "7"))
        assertEquals(listOf(Route.Game("mosslight"), Route.GameReplies("mosslight", "7")), router.routes(AppTab.Games))
    }

    @Test
    fun aRemixOpensTheStartOfBuild() {
        val router = member()
        router.show(BuildSection.Projects)
        router.open(AppLink.Remix("mosslight"))
        assertEquals(AppTab.Build, router.tab.value)
        assertEquals(BuildSection.Create, router.buildSection.value)
        assertEquals("mosslight", router.remix.take())
        assertNull(router.remix.take())
    }

    @Test
    fun addressesOfOthersOpenInTheBrowser() {
        val outside = mutableListOf<String>()
        val router = OnvoRouter(links = { if ("onvo" in it) AppLink.Game("a") else null })
        router.outside = { outside += it }
        router.setAccount("1")
        router.openUrl("https://example.org")
        router.openUrl("https://onvo.example/games/a")
        assertEquals(listOf("https://example.org"), outside)
        assertEquals(listOf<Route>(Route.Game("a")), router.routes())
    }

    @Test
    fun anAddressInATextLeadsBackToTheText() {
        val links =
            mapOf(
                "game" to AppLink.Game("a"),
                "rooms" to AppLink.Rooms(listOf("a")),
                "allRooms" to AppLink.Rooms(),
                "room" to AppLink.Room("a", "r"),
            )
        val router = OnvoRouter(links = links::get).apply { setAccount("1") }
        router.select(AppTab.Inbox)
        router.open(Route.Direct("sam"))
        router.openUrl("game")
        router.openUrl("rooms")
        assertEquals(AppTab.Inbox, router.tab.value)
        assertEquals(listOf(Route.Direct("sam"), Route.Game("a"), Route.Rooms("a")), router.routes())
        router.back()
        router.back()
        assertEquals(listOf<Route>(Route.Direct("sam")), router.routes())
        router.openUrl("room")
        assertEquals(listOf<Sheet>(Sheet.RoomPreview("a", "r")), router.sheets())
        router.openUrl("allRooms")
        assertEquals(AppTab.Games, router.tab.value)
    }

    // Coming back after the end of the process

    @Test
    fun thePlaceSurvivesTheProcess() {
        val router = member()
        router.open(AppLink.Library(AppLink.LibraryShelf.Played))
        router.open(Route.Game("mosslight"), cover = "library/mosslight")
        router.present(Sheet.CreateRoom("mosslight"))
        router.present(Sheet.ResetPassword("secret"))
        val text = router.place.value.encoded()
        assertFalse("secret" in text)

        val back = member(ShellPlace.decoded(text))
        assertEquals(AppTab.Games, back.tab.value)
        assertEquals(AppLink.LibraryShelf.Played, back.libraryShelf.value)
        assertEquals(
            "library/mosslight",
            back.place.value.stack
                .single()
                .cover,
        )
        assertEquals(listOf<Sheet>(Sheet.CreateRoom("mosslight")), back.sheets())
        // Somebody else is signed in by now.
        val other = OnvoRouter(ShellPlace.decoded(text)).apply { setAccount("2") }
        assertEquals(emptyList(), other.routes(AppTab.Games))
        assertNull(ShellPlace.decoded("""{"tab":"Radio"}"""))
    }

    @Test
    fun aPartOfThePlaceIsAStateOfItsOwn() = runTest(UnconfinedTestDispatcher()) {
        val router = member()
        val seen = mutableListOf<AppTab>()
        backgroundScope.launch { router.tab.collect { seen += it } }
        router.open(Route.Search)
        router.select(AppTab.Inbox)
        assertEquals(listOf(AppTab.Home, AppTab.Inbox), seen)
        assertEquals(AppTab.Inbox, router.tab.first())
    }

    @Test
    fun aWideWindowKeepsTheListBesideWhatWasChosen() = runTest(UnconfinedTestDispatcher()) {
        val router = member().apply { setWide(true) }
        router.select(AppTab.Inbox)
        router.choose(Route.Direct("sam"))
        router.choose(Route.Group("7"))
        assertEquals(listOf<Route>(Route.Group("7")), router.routes())
        assertEquals<Route?>(Route.Group("7"), router.chosen.first())

        // Another list takes the place of the list, and the chat stays.
        router.open(Route.InboxShelf(AppLink.InboxShelf.Archive))
        router.open(Route.Profile("sam"))
        assertEquals(listOf(Route.InboxShelf(AppLink.InboxShelf.Archive), Route.Group("7"), Route.Profile("sam")), router.routes())
        router.select(AppTab.Inbox)
        router.select(AppTab.Inbox)
        assertEquals(listOf<Route>(Route.Group("7")), router.routes())

        // Elsewhere, and in a narrow window, it is a step like every other.
        router.setWide(false)
        router.choose(Route.Direct("sam"))
        assertEquals(listOf(Route.Group("7"), Route.Direct("sam")), router.routes())
        assertNull(router.chosen.first())
    }

    @Test
    fun theProjectComesBackWithItsList() {
        val router = member().apply { setWide(true) }
        router.show(BuildSection.Projects)
        router.select(AppTab.Build)
        router.choose(Route.Project("mosslight"))
        router.show(BuildSection.Create)
        assertEquals(emptyList(), router.routes())
        router.show(BuildSection.Projects)
        assertEquals(listOf<Route>(Route.Project("mosslight")), router.routes())
    }

    @Test
    fun anEmptyListGetsTheWholePage() {
        val router = member().apply { setWide(true) }
        router.select(AppTab.Inbox)
        router.tellEmpty(AppTab.Inbox, true)
        assertFalse(router.place.value.splits(AppTab.Inbox))
        // A link opened a chat there: the empty list explains itself beside it.
        router.open(AppLink.Direct("sam"))
        assertTrue(router.place.value.splits(AppTab.Inbox))
        router.back()
        router.tellEmpty(AppTab.Inbox, false)
        assertTrue(router.place.value.splits(AppTab.Inbox))
    }
}
