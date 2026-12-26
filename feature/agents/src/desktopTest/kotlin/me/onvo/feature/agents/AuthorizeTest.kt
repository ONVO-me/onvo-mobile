package me.onvo.feature.agents

import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.feature.agents.authorize.AuthorizeEffect
import me.onvo.feature.agents.authorize.AuthorizeIntent
import me.onvo.feature.agents.authorize.AuthorizeViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class AuthorizeTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val owner = FakeOwner()
    private val approved = mutableListOf<AuthorizeRequest>()
    private var answer: AppResult<String, AppError> = AppResult.Success("https://tv.onvo.me/back?code=1")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Only the approval may be used here. Everything else fails the test. */
    private val auth =
        object : AuthRepository by unused() {
            override suspend fun approve(request: AuthorizeRequest): AppResult<String, AppError> {
                approved += request
                return answer
            }
        }

    private inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, method, _ -> error("${method.name} is not expected") } as T

    private fun model(url: String) = AuthorizeViewModel(url, auth, FakeSession(), owner)

    private fun request(address: String) =
        "https://onvo.me/authorize?client_id=tv&redirect_uri=${java.net.URLEncoder.encode(address, "UTF-8")}&state=s1"

    @Test
    fun `an app we know gets the answer`() = runTest(dispatcher) {
        val model = model(request("https://tv.onvo.me"))
        assertEquals("ONVO TV", model.state.value.app)
        assertEquals("tv.onvo.me", model.state.value.destination)
        assertEquals(
            "sam",
            model.state.value.me
                ?.username,
        )
        model.onIntent(AuthorizeIntent.Allow)
        assertEquals(1, owner.asked)
        assertEquals("s1", approved.single().state)
        assertEquals(AuthorizeEffect.Return("https://tv.onvo.me/back?code=1"), model.effects.first())
    }

    @Test
    fun `an app on the device has no site to show`() {
        assertNull(model(request("onvotv://auth")).state.value.destination)
    }

    @Test
    fun `strange addresses are refused before anything is shown`() {
        val strange =
            listOf(
                request("https://evil.example/back"),
                request("https://tv.onvo.me.evil.example/"),
                request("https://tv.onvo.me@evil.example/"),
                request("javascript:alert(1)"),
                "https://onvo.me/authorize?client_id=other&redirect_uri=https%3A%2F%2Ftv.onvo.me",
                "https://onvo.me/authorize",
            )
        for (url in strange) {
            val model = model(url)
            assertNull(model.state.value.app, url)
            model.onIntent(AuthorizeIntent.Allow)
            model.onIntent(AuthorizeIntent.Refuse)
        }
        assertTrue(approved.isEmpty())
    }

    @Test
    fun `the owner can still say no`() {
        owner.answer = false
        val model = model(request("https://tv.onvo.me"))
        model.onIntent(AuthorizeIntent.Allow)
        assertTrue(approved.isEmpty())
        assertFalse(model.state.value.isAllowing)
    }

    @Test
    fun `refusing goes back with a reason and without the server`() = runTest(dispatcher) {
        val model = model(request("https://tv.onvo.me"))
        model.onIntent(AuthorizeIntent.Refuse)
        val back = (model.effects.first() as AuthorizeEffect.Return).url
        assertTrue(back.startsWith("https://tv.onvo.me?") && "access_denied" in back, back)
        assertTrue(approved.isEmpty())
    }

    @Test
    fun `a failure can be tried again, a refused address can not`() {
        val model = model(request("https://tv.onvo.me"))
        answer = failure(0)
        model.onIntent(AuthorizeIntent.Allow)
        assertTrue(model.state.value.hasFailed)
        assertEquals("ONVO TV", model.state.value.app)
        answer = failure(400)
        model.onIntent(AuthorizeIntent.Allow)
        assertNull(model.state.value.app)
    }
}
