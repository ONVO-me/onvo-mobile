package me.onvo.data.account

import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.cio.CIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import me.onvo.core.log.KermitAppLogger
import me.onvo.core.state.value
import me.onvo.data.agents.AgentsRepositoryImpl
import me.onvo.data.api.Api
import me.onvo.data.api.ResponseCache
import me.onvo.data.build.BuildRepositoryImpl
import me.onvo.data.build.PlanKeeper
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.config.resolveBackendConfig
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.membership.MembershipRepositoryImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.DeviceInfo
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.tier
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator

/**
 * The same repositories against a server on this machine. Runs only when `ONVO_LIVE_TESTS=1` and
 * `ONVO_API_BASE_URL` names 127.0.0.1, and puts everything back that it changes.
 */
class LiveAccountTest {
    private val address = System.getenv("ONVO_API_BASE_URL").orEmpty()
    private val isOn = System.getenv("ONVO_LIVE_TESTS") == "1" && address.startsWith("http://127.0.0.1:")

    private inner class App {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val storage = MemoryStorage()
        val http =
            ApiClientFactory(
                engineFactory = CIO,
                baseUrlProvider = StaticBaseUrlProvider(resolveBackendConfig(address, null, null)),
                secureStorage = storage,
                fingerprintGenerator =
                    object : DeviceFingerprintGenerator {
                        override suspend fun getOrCreate() = "data-account-test"
                    },
                logger = KermitAppLogger(),
            ).create()
        val api = Api(http, ResponseCache(null, Dispatchers.IO, account = { null }))
        val settings: SettingsStore by lazy { SettingsStore(api, KvStore(MapSettings()), tokens, scope) }
        val plans = MembershipRepositoryImpl(api, scope)
        val devices = DevicesRepositoryImpl(api, scope) { DeviceInfo("android", "16", "Pixel 9", "Google", "data-account-test", "1.0.0") }
        val agents = AgentsRepositoryImpl(api, scope) { address + "v3" }
        val tokens = LoginTokens(storage) { listOf(settings, plans, devices, agents) }
        val auth = AuthRepositoryImpl(api, http, storage, tokens, NoBrowser, scope)
    }

    private object NoBrowser : WebOAuthLauncher {
        override suspend fun launch(
            authorizationUrl: String,
            callbackScheme: String,
        ) = OAuthLaunchResult.Cancelled
    }

    private fun live(test: suspend App.() -> Unit) {
        if (!isOn) return
        runBlocking { App().test() }
    }

    @Test
    fun aLoginFromTheFirstQuestionToTheEnd() = live {
        assertTrue(auth.exists("nadia").ok())
        assertEquals(LoginFailure.WrongPassword, LoginFailure.of(auth.signIn("nadia", "not this one").failed()))
        auth.signIn("nadia", "password123").ok()
        assertEquals("nadia", settings.load().ok().username)
        devices.load().ok()
        val here = checkNotNull(devices.devices.value.value).first()
        assertTrue(here.isCurrent)
        assertEquals("Pixel 9", here.label.name)

        val before = checkNotNull(settings.preferences.value.shown)
        settings.set(InboxPreference.NoMusic, !before[InboxPreference.NoMusic]).ok()
        settings.set(NotificationPreference.StoryLikes, !before[NotificationPreference.StoryLikes]).ok()
        settings.load(force = true).ok()
        val changed = checkNotNull(settings.preferences.value.shown)
        assertEquals(!before[InboxPreference.NoMusic], changed[InboxPreference.NoMusic])
        assertEquals(!before[NotificationPreference.StoryLikes], changed[NotificationPreference.StoryLikes])
        settings.set(InboxPreference.NoMusic, before[InboxPreference.NoMusic]).ok()
        settings.set(NotificationPreference.StoryLikes, before[NotificationPreference.StoryLikes]).ok()

        val hours = settings.addSchedule(DailySchedule.Kind.Quiet, ClockHours(ClockTime.of(61), ClockTime.of(122))).ok()
        settings.loadSchedules().ok()
        assertTrue(checkNotNull(settings.schedules.value.value).any { it == hours })
        settings.removeSchedule(hours.id).ok()

        assertTrue(auth.signOut().ok())
        assertNull(tokens.access)
        assertNull(settings.preferences.value.shown)
        settings.load().failed()
    }

    @Test
    fun plansAndAgents() = live {
        auth.signIn("yuna", "password123").ok()
        plans.refresh().ok()
        assertEquals(Membership.Creator, plans.tier)
        val offered = agents.permissions().ok()
        assertTrue(offered.building.isNotEmpty())
        val link = agents.createLink(AgentConsent.Custom(offered.reading, expiresIn = 3600)).ok()
        assertTrue(link.url.startsWith(address + "v3/mcp/pair#"))
        val row = assertNotNull(checkNotNull(agents.connections.value.value).firstOrNull { it.id == link.id })
        assertTrue(row.isPending(Clock.System.now()))
        agents.revoke(link.id, onlyPending = true).ok()
        assertTrue(agents.load().ok().none { it.id == link.id })
        assertTrue(auth.signOut().ok())
    }

    @Test
    fun projectsOfACreator() = live {
        auth.signIn("yuna", "password123").ok()
        val build = BuildRepositoryImpl(api, PlanKeeper(null, Dispatchers.IO, { null }), scope)
        val listed =
            assertNotNull(
                build
                    .projects()
                    .load(null)
                    .ok()
                    .items
                    .firstOrNull { it.latest > 0 },
            )
        val project = build.project(listed.id, isFresh = true).ok()
        assertEquals(listed.updatedAt, project.updatedAt)
        val newest =
            build
                .builds(project.id)
                .load(null)
                .ok()
                .items
                .first()
        assertEquals(project.latest, newest.version)
        build.preview(project.id, newest.version).ok()
        assertEquals(project.live, build.impact(project.id).ok().live)

        val longer = project.listing.copy(description = project.listing.description.take(900) + " Again.")
        val edited = build.update(GameEdit(project, longer)).ok()
        assertEquals(longer.description, edited.listing.description)
        assertEquals(ProjectFailure.Conflict, ProjectFailure.of(build.update(GameEdit(project, longer.copy(title = "Late"))).failed()))
        val back = build.update(GameEdit(edited, project.listing)).ok()
        assertEquals(project.listing, back.listing)
        assertEquals(project.isListingChanged, build.project(project.id, isFresh = true).ok().isListingChanged)
        assertEquals(ProjectFailure.Missing, ProjectFailure.of(build.project("no-such-game-here", isFresh = true).failed()))
        assertTrue(auth.signOut().ok())
    }
}
