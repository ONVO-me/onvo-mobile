package me.onvo.data.build

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.serialization.json.JsonNull
import me.onvo.data.account.FakeServer
import me.onvo.data.account.data
import me.onvo.data.account.failed
import me.onvo.data.account.fixture
import me.onvo.data.account.lost
import me.onvo.data.account.ok
import me.onvo.data.account.refusal
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImage
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.build.UpdateNotice
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GameText
import me.onvo.domain.session.SessionGeneration

@OptIn(ExperimentalCoroutinesApi::class)
class BuildRepositoryTest {
    private var account: String? = "7"
    private val folder = Path(Files.createTempDirectory("onvo-plan").toString())

    private fun TestScope.plans() = PlanKeeper(folder, StandardTestDispatcher(testScheduler), { account })

    private fun TestScope.build(server: FakeServer) = BuildRepositoryImpl(server.api, plans(), backgroundScope)

    private val reef = "games/reef-relay"

    @Test
    fun projectsAreRead() = runTest {
        val server = FakeServer(this).apply { on("GET games/mine", fixture("games/mine")) }
        val build = build(server)
        val projects = build.projects(isPublished = true).load(null).ok().items
        assertTrue(projects.isNotEmpty())
        assertEquals("published", server.calls.single().query["state"])
        assertEquals(projects.first(), build.peek(projects.first().id))
        server.on("GET $reef/draft", fixture("games/draft-play-link"))
        val project = build.project("reef-relay").ok()
        assertEquals(Project.Status.Link(1, behind = false), project.status)
        assertEquals(false, project.isListingChanged)
    }

    @Test
    fun anEditSendsOnlyWhatChanged() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET $reef/draft", fixture("games/draft-play-link"))
                on("PATCH $reef", fixture("games/draft-play-link"))
            }
        val build = build(server)
        val base = build.project("reef-relay").ok()
        assertEquals(base, build.update(GameEdit(base)).ok())
        assertEquals(emptyList(), server.sent("PATCH $reef"), "the server refuses an edit that changes nothing")
        build.update(GameEdit(base, base.listing.copy(capacity = 6), listOf(GameImage.Uploaded("f1"), GameImage.Existing(0)))).ok()
        assertEquals(
            """{"expected_update":"${base.updatedAt}","capacity":6,"gallery":[{"file_id":"f1"},{"existing":0}]}""",
            server.bodies("PATCH $reef").single(),
        )
        build.update(GameEdit(base, base.listing.copy(defaultLocale = "ar", translations = persistentMapOf("en" to GameText("Reef", "Pearls"))))).ok()
        val moved = server.sent("PATCH $reef").last().body
        assertEquals(setOf("expected_update", "title", "description", "translations", "default_locale"), moved.keys)
    }

    @Test
    fun aWriteKeepsTheLinkAndMarksTheListing() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET $reef/draft", fixture("games/draft-play-link"))
                on(
                    "PATCH $reef",
                    data("""{"game":"reef-relay","title":"New","online":true,"capacity":4,"latest":1,"updated_at":"2026-12-25T10:00:00Z"}"""),
                )
            }
        val build = build(server)
        val base = build.project("reef-relay").ok()
        val saved = build.update(GameEdit(base, base.listing.copy(title = "New"))).ok()
        assertEquals("New", saved.title)
        assertEquals(base.link, saved.link)
        assertEquals(true, saved.isListingChanged)
        assertEquals(saved, build.peek("reef-relay"))
    }

    @Test
    fun creatingTwiceMakesOneGame() = runTest {
        val game = NewGame(GameManifest(title = "Boats", capacity = 1), id = "boats")
        val made = data("""{"game":"boats","title":"Boats","online":false,"capacity":1,"latest":0,"updated_at":"2026-12-25T10:00:00Z"}""")
        val server = FakeServer(this)
        val build = build(server)
        // The first request arrived, its answer did not.
        server.on("POST games", lost)
        server.on("GET games/boats/draft", made)
        assertEquals("boats", build.create(game).ok().id)
        // It never arrived.
        server.on("GET games/boats/draft", refusal(404))
        server.on("POST games") { if (server.sent("POST games").size == 2) lost else made }
        assertEquals("boats", build.create(game).ok().id)
        assertEquals(3, server.sent("POST games").size)
        // The name belongs to somebody else.
        server.on("POST games", refusal(409, "This game ID is already registered."))
        assertEquals(ProjectFailure.Exists, ProjectFailure.of(build.create(game).failed()))
    }

    @Test
    fun anArchiveBecomesABuild() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET games/coastline/draft", fixture("games/draft-changed"))
                on("POST games/coastline/builds/upload", data("""{"upload_id":"u1","upload_token":"secret","upload_url":"https://cdn.oblien.com/api/uploads"}"""))
            }
        val build = build(server)
        val archive = ArchiveDeclaration(listOf(GamePackage.File("index.html", 12)), 200, "aa", "bb")
        val permit = build.requestUpload("coastline", archive).ok()
        assertEquals("u1" to "secret", permit.uploadId to permit.token)
        assertEquals("UploadPermit", permit.toString())
        val declaration = """"files":[{"path":"index.html","bytes":12}],"size":200,"sha256":"aa","key_sha256":"bb""""
        assertEquals("{$declaration}", server.bodies("POST games/coastline/builds/upload").single())
        val project = build.project("coastline").ok()
        server.on(
            "POST games/coastline/builds",
            data("""{"game":"coastline","version":${project.latest + 1},"sha256":"cc","title":"Any title","online":true,"capacity":4}"""),
        )
        val arrived = async(start = CoroutineStart.UNDISPATCHED) { build.arrivals.first() }
        val made = build.commitUpload("coastline", archive, "key", permit.uploadId).ok()
        assertEquals("""{"upload":{$declaration,"upload_id":"u1","key":"key"}}""", server.bodies("POST games/coastline/builds").single())
        assertEquals("coastline", arrived.await())
        assertEquals(made.version, build.peek("coastline")?.latest)
        assertEquals(false, build.peek("coastline")?.isListingChanged)
    }

    @Test
    fun theWayIntoTheStore() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET games/tidekeeper/draft", fixture("games/draft"))
                on("GET games/tidekeeper/impact", fixture("games/impact"))
            }
        val build = build(server)
        val project = build.project("tidekeeper").ok()
        build.impact("tidekeeper").ok()
        server.on("POST games/tidekeeper/review", data("""{"version":${project.latest},"decision":"approved","issues":[]}"""))
        assertEquals(GameReview.Decision.Approved, build.review(project.latest, "tidekeeper").ok().decision)
        assertEquals(GameReview.Decision.Approved, build.peek("tidekeeper")?.review?.decision)
        server.on("POST games/tidekeeper/publish", refusal(409, "The live release changed."))
        assertEquals(ProjectFailure.LiveChanged, ProjectFailure.of(build.publish(1, "tidekeeper", expecting = null).failed()))
        val body = server.sent("POST games/tidekeeper/publish").single().body
        assertIs<JsonNull>(body["expectedLive"], "leaving it out would switch the check off")
        build.publish(2, "tidekeeper", expecting = 1, notice = UpdateNotice.Reload)
        assertEquals("""{"version":2,"expectedLive":1,"onUpdate":"reload"}""", server.bodies("POST games/tidekeeper/publish").last())
    }

    @Test
    fun thePrivateLink() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET games/tidekeeper/draft", fixture("games/draft"))
                on("POST games/tidekeeper/play-link", fixture("games/write-play-link"))
            }
        val build = build(server)
        build.project("tidekeeper").ok()
        val link = build.setPlayLink(1, "tidekeeper").ok()
        assertEquals(link, build.peek("tidekeeper")?.link)
        build.removePlayLink("tidekeeper").ok()
        assertNull(build.peek("tidekeeper")?.link)
    }

    @Test
    fun versionsOfAnAgentAreNoticed() = runTest {
        var latest: Int? = null
        val server =
            FakeServer(this).apply {
                on("GET games/boats/draft") {
                    latest?.let { data("""{"game":"boats","title":"Boats","online":false,"capacity":1,"latest":$it,"updated_at":"x"}""") } ?: refusal(404)
                }
            }
        val build = build(server)
        val seen = mutableListOf<Int>()
        val watch = launch { build.newVersions("boats").take(2).toList(seen) }
        advanceTimeBy(4_000)
        latest = 0
        advanceTimeBy(4_000)
        assertEquals(emptyList(), seen, "a project without a build is not news")
        latest = 1
        advanceTimeBy(4_000)
        server.on("GET games/boats/draft", lost)
        advanceTimeBy(4_000)
        server.on("GET games/boats/draft", data("""{"game":"boats","title":"Boats","online":false,"capacity":1,"latest":3,"updated_at":"x"}"""))
        advanceTimeBy(4_000)
        assertEquals(listOf(1, 3), seen)
        assertTrue(watch.isCompleted)
    }

    @Test
    fun aVersionThatCameBeforeTheWatchIsNotMissed() = runTest {
        val server = FakeServer(this).apply { on("GET games/coastline/draft", fixture("games/draft-changed")) }
        val build = build(server)
        val known = build.project("coastline").ok().latest
        server.on(
            "GET games/coastline/draft",
            data("""{"game":"coastline","title":"Coast","online":false,"capacity":1,"latest":${known + 1},"updated_at":"x"}"""),
        )
        assertEquals(known + 1, build.newVersions("coastline").first())
    }

    @Test
    fun theNextAccountSeesNoProjects() = runTest {
        val server = FakeServer(this).apply { on("GET games/tidekeeper/draft", fixture("games/draft")) }
        val build = build(server)
        build.project("tidekeeper").ok()
        assertNotNull(build.peek("tidekeeper"))
        build.clearSession()
        assertNull(build.peek("tidekeeper"))
        SessionGeneration.advance()
    }

    @Test
    fun thePlanStaysOnThisPhoneForOneAccount() = runTest {
        val plan =
            GamePlan(idea = "Boats", hasPicture = true, saves = GamePlan.Saves.Cloud, reference = GamePlan.Reference("last-turn", "Last Turn"))
                .with(GamePlan.Topic.Goal, "Reach the sea")
                .seeing(GamePlan.Topic.Goal)
        val build = build(FakeServer(this))
        assertNull(build.loadPlan())
        build.savePlan(plan, byteArrayOf(1, 2))
        build.savePlan(plan.copy(capacity = 4))
        val saved = assertNotNull(build(FakeServer(this)).loadPlan())
        assertEquals(plan.copy(capacity = 4), saved.plan)
        assertContentEquals(byteArrayOf(1, 2), saved.picture)
        account = null
        assertNull(build.loadPlan(), "nobody knows yet who this is")
        account = "7"
        assertNotNull(build.loadPlan())
        account = "8"
        assertNull(build.loadPlan())
        account = "7"
        assertNull(build.loadPlan(), "somebody else was here")
        account = null
        build.savePlan(plan.copy(hasPicture = false))
        account = "8"
        build.clearSession()
        runCurrent()
        assertEquals("Boats", build.loadPlan()?.plan?.idea, "a guest takes the plan along")
        build.savePlan(plan.copy(hasPicture = false))
        account = null
        build.clearSession()
        runCurrent()
        account = "8"
        assertNull(build.loadPlan(), "nothing stays after a sign-out")
        build.savePlan(GamePlan())
        assertNull(build.loadPlan())
    }
}
