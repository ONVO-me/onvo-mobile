package me.onvo.feature.rooms.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.rooms.NewRoomForm
import me.onvo.domain.rooms.NewRoomForm.Visibility
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomFilter
import me.onvo.domain.rooms.RoomProblem
import me.onvo.feature.rooms.create.CountryChoice
import me.onvo.feature.rooms.create.CreateContract
import me.onvo.feature.rooms.create.CreateScreen
import me.onvo.feature.rooms.directory.DirectoryContract
import me.onvo.feature.rooms.directory.DirectoryScreen
import me.onvo.feature.rooms.directory.GameFilterContent
import me.onvo.feature.rooms.directory.LinkSheetContent
import me.onvo.feature.rooms.parts.LinkState
import me.onvo.feature.rooms.preview.PreviewContract
import me.onvo.feature.rooms.preview.PreviewScreen
import me.onvo.feature.rooms.report.ReportContract
import me.onvo.feature.rooms.report.ReportScreen
import me.onvo.feature.rooms.support.FakeRooms
import me.onvo.feature.rooms.support.RoomSamples
import me.onvo.feature.rooms.support.offline
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Every screen of the rooms in its states. The pictures land in `build/shots`. */
class RoomShots {
    private val dark = listOf(ShotSpec())
    private val large = ShotSpec(fontScale = 2f)

    private fun page(
        name: String,
        specs: List<ShotSpec>,
        content: @Composable () -> Unit,
    ) {
        shoot(name, specs, theme = { spec, body -> OnvoTheme(spec.isDark, spec.language) { body() } }) {
            Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { content() }
        }
    }

    /** The body of a sheet at the bottom of a page, as wide and as high as a sheet can be. */
    private fun sheet(
        name: String,
        specs: List<ShotSpec>,
        isTall: Boolean = false,
        content: @Composable ColumnScope.() -> Unit,
    ) = page(name, specs) {
        Box(Modifier.fillMaxSize()) {
            Column(sheetPlace(isTall), content = content)
        }
    }

    @Composable
    private fun BoxScope.sheetPlace(isTall: Boolean) = Modifier
        .align(Alignment.BottomCenter)
        .widthIn(max = 640.dp)
        .fillMaxWidth()
        .then(if (isTall) Modifier.fillMaxHeight(0.94f) else Modifier.padding(top = 48.dp))
        .clip(OnvoShape.sheet)
        .background(OnvoTheme.colors.sheet)

    // The directory

    private val items = RoomSamples.items.toImmutableList()
    private val directory = DirectoryContract.State(phase = DirectoryContract.Phase.Loaded, rooms = items, found = items.size)

    private fun directory(
        name: String,
        state: DirectoryContract.State,
        specs: List<ShotSpec> = dark,
    ) = page("directory-$name", specs) { DirectoryScreen(state, {}, {}, {}) }

    @Test
    fun `directory with rooms`() {
        directory("cards", directory, standardShots + extremeShots)
        directory("rows", directory.copy(showsRows = true), standardShots)
        directory("arrivals", directory.copy(arrivals = 3, games = persistentListOf(RoomSamples.games[0])))
        directory("stale", directory.copy(isStale = true))
        directory("offline", directory.copy(isOnline = false))
    }

    @Test
    fun `directory without rooms`() {
        val none = DirectoryContract.State(phase = DirectoryContract.Phase.Loaded, hosts = RoomSamples.games.take(6).toImmutableList())
        directory("empty", none, standardShots + large)
        directory("empty-guest", none.copy(isMember = false))
        directory("loading", DirectoryContract.State())
        directory("no-network", DirectoryContract.State(phase = DirectoryContract.Phase.Failed(offline), isOnline = false))
        directory("nothing-found", none.copy(found = 12, hasMore = false, filter = RoomFilter(text = "zzz")))
    }

    @Test
    fun `choosing games`() {
        val found = PagedState(RoomSamples.games.toImmutableList(), PagedPhase.Loaded)
        sheet("filter-games", standardShots + large, isTall = true) {
            GameFilterContent(RoomSamples.games.take(2), "", found, {}, {}, {}, {})
        }
    }

    @Test
    fun `joining by a link`() {
        fun link(
            name: String,
            result: LinkState.Result,
        ) = sheet("link-$name", dark) {
            LinkSheetContent(LinkState("https://onvo.me/games/rally", result), {}, {}, {}, {}, "Create room")
        }
        sheet("link-empty", standardShots) { LinkSheetContent(LinkState(), {}, {}, {}, {}, "Create room") }
        link("invalid", LinkState.Result.Invalid)
        link("found", LinkState.Result.Found(RoomSamples.games[0]))
    }

    // One room

    private val room = RoomSamples.rooms[0]
    private val preview =
        PreviewContract.State(
            roomId = room.id,
            game = RoomSamples.games[0],
            room = room,
            action = RoomAction.Join(asGuest = false),
            isMember = true,
        )

    private fun preview(
        name: String,
        state: PreviewContract.State,
        specs: List<ShotSpec> = dark,
    ) = sheet("preview-$name", specs) { PreviewScreen(state, {}, {}, {}) }

    private fun soon(): Instant = Clock.System.now() + 42.seconds

    @Test
    fun `one room`() {
        preview("open", preview, standardShots + extremeShots)
        preview("anonymous", preview.copy(isAnonymous = true, nickname = "Mira"))
        preview("guest", preview.copy(isMember = false, action = RoomAction.Join(asGuest = true)), listOf(ShotSpec(isDark = false)))
        preview("approval", preview.copy(room = RoomSamples.rooms[1], action = RoomAction.Request), listOf(ShotSpec(language = "ar")))
        preview("code", preview.copy(room = RoomSamples.rooms[2], code = "abcd"))
        preview(
            "wrong-code",
            preview.copy(room = RoomSamples.rooms[2], code = "wrong", hasWrongCode = true, refusal = "player.error.bad_code"),
        )
        preview("country", preview.copy(refusal = "player.error.country_restricted", missesCountry = true))
    }

    @Test
    fun `a room nobody can enter`() {
        preview("full", preview.copy(room = RoomSamples.rooms[4], action = RoomAction.Full))
        preview("locked", preview.copy(room = RoomSamples.rooms[5], action = RoomAction.Locked))
        preview("host-away", preview.copy(action = RoomAction.HostAway(soon())))
        preview("blocked", preview.copy(blockedUntil = soon()))
        preview(
            "gone",
            preview.copy(isGone = true, action = RoomAction.Gone, others = items.take(3).toImmutableList()),
            standardShots + large,
        )
        preview("loading", preview.copy(room = null, action = null))
        preview("offline", preview.copy(problem = RoomProblem.Offline, isOnline = false))
        preview("members-only", preview.copy(room = null, needsAccount = true, action = RoomAction.SignIn, isMember = false))
    }

    @Test
    fun `on the way in`() {
        preview("entering", preview.copy(entry = RoomEntryStatus.Entering(creating = false)))
        preview("waiting-for-host", preview.copy(entry = RoomEntryStatus.AwaitingApproval(soon())), standardShots)
        preview("in-line", preview.copy(entry = RoomEntryStatus.Queued(4)))
    }

    // A new room

    private val game = RoomSamples.games[0]
    private val create =
        CreateContract.State(
            phase = CreateContract.Phase.Ready(game),
            form = NewRoomForm.of(game),
            benefits = FakeRooms.free,
        )

    private fun create(
        name: String,
        state: CreateContract.State,
        specs: List<ShotSpec> = dark,
    ) = sheet("create-$name", specs, isTall = true) { CreateScreen(state, {}, {}, {}, {}) }

    private fun CreateContract.State.form(change: NewRoomForm.() -> NewRoomForm) = copy(form = form?.change())

    /** Tall enough to see the whole form at once. */
    private val whole = listOf(ShotSpec(height = 1_900), ShotSpec(height = 2_000, language = "ar", isDark = false))

    @Test
    fun `a new room`() {
        create("form", create, standardShots + extremeShots)
        create(
            "code",
            create
                .copy(showsMore = true, benefits = FakeRooms.plus)
                .form { copy(visibility = Visibility.Code, code = "s3cret", anonymous = true, countries = persistentListOf("JO", "DE")) },
            whole,
        )
        create("public", create.copy(showsOnProfile = false, showsMore = true).form { copy(visibility = Visibility.Listed) }, whole)
        create("no-name", create.form { rename("") })
        create("refused", create.copy(refusal = "player.error.lab_full"))
        create("opening", create.copy(entry = RoomEntryStatus.Entering(creating = true)))
        create("guest", create.copy(isMember = false))
        create("loading", create.copy(phase = CreateContract.Phase.Loading))
    }

    @Test
    fun `the limit of the plan`() {
        val rooms =
            listOf("Friday laps", "بناة الهدوء")
                .mapIndexed { index, name ->
                    OpenedRoom("$index", game.id, name, Instant.fromEpochSeconds(0))
                }.toImmutableList()
        create("limit", create.copy(hosted = CreateContract.Hosted(rooms, isLoading = false, ending = persistentSetOf("1"))), standardShots)
    }

    @Test
    fun `choosing the game of a new room`() {
        val chooser =
            CreateContract.Chooser(
                found = PagedState(RoomSamples.games.toImmutableList(), PagedPhase.Loaded),
                recent = RoomSamples.games.take(4).toImmutableList(),
                saved =
                    RoomSamples.games
                        .drop(4)
                        .take(3)
                        .toImmutableList(),
            )
        val state = CreateContract.State(chooser = chooser)
        create("chooser", state, standardShots + large)
        create("chooser-solo", state.copy(chooser = chooser.copy(isSolo = true)))
        create("chooser-none", state.copy(chooser = CreateContract.Chooser(text = "zzz", found = PagedState(phase = PagedPhase.Loaded))))
        create("chooser-loading", CreateContract.State())
    }

    @Test
    fun `choosing countries`() = sheet("countries", standardShots + large, isTall = true) {
        CountryChoice(listOf("JO", "SA", "EG"), "DE") {}
    }

    @Test
    fun `reporting a room`() {
        sheet("report", standardShots) { ReportScreen(ReportContract.State(text = "Spam in the name"), "Friday laps", {}) }
        sheet("report-failed", listOf(ShotSpec(fontScale = 2f))) {
            ReportScreen(ReportContract.State(text = "Spam in the name", hasFailed = true), "Friday laps", {})
        }
    }
}
