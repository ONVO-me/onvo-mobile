package me.onvo.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.data.build.BuildRepositoryImpl
import me.onvo.data.build.PlanKeeper
import me.onvo.data.crew.CrewRepositoryImpl
import me.onvo.data.membership.GiftsRepositoryImpl
import me.onvo.domain.build.CreatorReport
import me.onvo.domain.chats.ChatSkin
import me.onvo.domain.chats.ChatSkinList

class UpstreamParityRepositoriesTest {
    @Test
    fun `crew repository parses roster, seats, and pending offers`() = runTest {
        val srv =
            server {
                json(
                    """
                    {
                      "data": {
                        "may_lead": true,
                        "verified": false,
                        "leads": true,
                        "crown": true,
                        "square": false,
                        "limit": 5,
                        "members": [
                          { "id": "u1", "username": "sara", "display_name": "Sara" }
                        ],
                        "invites": [
                          { "id": "u2", "username": "omar", "display_name": "Omar" }
                        ],
                        "home": { "id": "b1", "username": "acme", "display_name": "Acme Studio", "account_type": "business" },
                        "invitations": [
                          { "id": "b2", "username": "pixel", "display_name": "Pixel Lab" }
                        ]
                      }
                    }
                    """.trimIndent(),
                )
            }
        srv.signIn()
        val repo = CrewRepositoryImpl(srv.api)
        val res = repo.read()
        assertIs<AppResult.Success<*>>(res)
        val crew = (res as AppResult.Success).value
        assertTrue(crew.leads)
        assertTrue(crew.crown)
        assertEquals(5, crew.limit)
        assertEquals("acme", crew.home?.username)
        assertEquals(1, crew.members.size)
        assertEquals(1, crew.invites.size)
        assertEquals(1, crew.invitations.size)
    }

    @Test
    fun `gifts repository checks offer, reserves order, and lists pending gifts`() = runTest {
        val srv =
            server { req ->
                when {
                    req.url.encodedPath.contains("subscriptions/gifts/offer") ->
                        json("""{"data":{"available":true}}""")
                    req.url.encodedPath.contains("subscriptions/gifts/pending") ->
                        json("""{"data":[{"order":"ord-99","months":3,"seen":false}]}""")
                    else ->
                        json("""{"data":{"order":"ord-100","state":"active"}}""")
                }
            }
        srv.signIn()
        val repo = GiftsRepositoryImpl(srv.api)
        val offer = repo.offer("u2", "apple")
        assertTrue((offer as AppResult.Success).value.available)
        val order = repo.reserve(3, "u2", "req-1", "apple")
        assertEquals("ord-100", (order as AppResult.Success).value)
        val pending = repo.pending()
        assertEquals(1, (pending as AppResult.Success).value.size)
        assertEquals(3, pending.value.first().months)
    }

    @Test
    fun `build repository decodes creator analytics report`() = runTest {
        val srv =
            server {
                json(
                    """
                    {
                      "data": {
                        "period": 30,
                        "totals": { "starts": 420, "players": 180, "seconds": 7200, "opens": 500, "guests": 40, "free": 100, "plus": 30, "creators": 10 },
                        "previous": { "starts": 300, "players": 120, "seconds": 5400, "opens": 400 },
                        "daily": [
                          { "day": "2026-12-01", "starts": 14, "players": 8, "seconds": 300, "opens": 20 }
                        ],
                        "sources": [
                          { "source": "store", "starts": 310 }
                        ],
                        "retention": [
                          { "day": 1, "cohort": 100, "retained": 42 }
                        ]
                      }
                    }
                    """.trimIndent(),
                )
            }
        srv.signIn()
        val repo = BuildRepositoryImpl(srv.api, plans = PlanKeeper(null, Dispatchers.Unconfined, { null }), scope = backgroundScope)
        val res = repo.report(game = "g1", period = CreatorReport.Period.Month)
        val report = (res as AppResult.Success).value
        assertEquals(420, report.totals.starts)
        assertEquals(300, report.previous.starts)
        assertEquals(1, report.daily.size)
        assertEquals("store", report.sources.first().source)
        assertEquals(0.42, report.retention.first().share)
    }

    @Test
    fun `chat skin list resolves server themes by id and tracks plus requirement`() {
        val mono = ChatSkin(id = "mono", isPlus = false)
        val aurora = ChatSkin(id = "aurora", isPlus = true)
        val catalog = ChatSkinList(items = persistentListOf(mono, aurora), photoNeedsPlus = true)
        assertEquals(mono, catalog.byId("mono"))
        assertEquals(aurora, catalog.byId("aurora"))
        assertNull(catalog.byId("unknown"))
        assertTrue(!mono.isPlus)
        assertTrue(aurora.isPlus)
        assertTrue(catalog.photoNeedsPlus)
    }
}
