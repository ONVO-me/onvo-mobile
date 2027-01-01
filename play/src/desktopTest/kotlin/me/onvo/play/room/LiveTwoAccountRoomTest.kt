package me.onvo.play.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.network.GuestPass
import me.onvo.play.network.OkHttpDialer
import me.onvo.play.network.OkHttpTransport
import me.onvo.play.network.PlayClient
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlayIdentity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Live two-account multiplayer room + reconnect verification against https://api.onvo.me/v3.
 *
 * Skips automatically during hermetic Light CI unless `ONVO_LIVE_ROOM_E2E=1` and both QA
 * accounts (`ONVO_E2E_IDENTIFIER` + `ONVO_E2E_PEER_IDENTIFIER`) are provided in the environment.
 */
class LiveTwoAccountRoomTest {
    private class StaticIdentity(
        private val id: String,
        private val token: String,
    ) : PlayIdentity {
        override suspend fun sessionID(): String = id

        override suspend fun accessToken(): String = token

        override suspend fun refreshAccessToken(): String = token

        override val guestPass: GuestPass = GuestPass(load = { null }, save = {})
    }

    @Test
    fun twoAccountsJoinRoomExchangeChatAndReconnectCleanly() = runBlocking {
        if (System.getenv("ONVO_LIVE_ROOM_E2E") != "1") return@runBlocking
        val hostId = System.getenv("ONVO_E2E_IDENTIFIER")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val hostPw = System.getenv("ONVO_E2E_PASSWORD")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val peerId = System.getenv("ONVO_E2E_PEER_IDENTIFIER")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val peerPw = System.getenv("ONVO_E2E_PEER_PASSWORD")?.takeIf { it.isNotBlank() } ?: return@runBlocking
        val apiBase = (System.getenv("ONVO_API_BASE_URL") ?: "https://api.onvo.me/v3").trimEnd('/')

        val http = OkHttpClient()
        val hostToken = login(http, apiBase, hostId, hostPw)
        val peerToken = login(http, apiBase, peerId, peerPw)
        val game = resolveOnlineGame(http, apiBase, hostToken)

        val env = PlayEnvironment(OkHttpTransport(), OkHttpDialer())
        val hostClient = PlayClient(game, apiBase, "qa-host", StaticIdentity("qa-host", hostToken), env)
        val peerClient = PlayClient(game, apiBase, "qa-peer", StaticIdentity("qa-peer", peerToken), env)

        var hostRoom: RoomLink? = null
        var peerRoom: RoomLink? = null
        try {
            withTimeout(45.seconds) {
                val createdHost =
                    hostClient.create(
                        RoomOptions(
                            name = "QA Reconnect Test",
                            listed = false,
                        ),
                    ) {}
                hostRoom = createdHost
                val roomId = createdHost.id
                assertTrue(roomId.isNotBlank(), "Created room ID must not be blank")

                // Listen for Peer's chat message on Host before Peer joins
                val chatReceived =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        createdHost.events.first { event ->
                            event is RoomEvent.Chat && event.message.text == "[ONVO-QA] room-ping"
                        }
                    }

                val joinedPeer = peerClient.join(roomId, RoomJoinOptions()) {}
                peerRoom = joinedPeer
                assertEquals(roomId, joinedPeer.id)

                // Wait until Peer sees both players connected
                val joinedSnap =
                    if (joinedPeer.snapshot().connectedPlayers >= 2) {
                        joinedPeer.snapshot()
                    } else {
                        (
                            joinedPeer.events.first {
                                it is RoomEvent.Snapshot && it.room.connectedPlayers >= 2
                            } as RoomEvent.Snapshot
                        ).room
                    }
                assertTrue(joinedSnap.connectedPlayers >= 2, "Expected 2 connected players, got ${joinedSnap.connectedPlayers}")

                // Verify live room chat delivery from Peer -> Host
                joinedPeer.chat("[ONVO-QA] room-ping", RoomChatTarget.Room)
                assertNotNull(chatReceived.await())

                // Exercise immediate reconnect probe on healthy socket
                joinedPeer.reconnectNow()
                assertEquals(RoomSnapshot.Status.Connected, joinedPeer.snapshot().status)

                // Force a real connection drop on Peer's RoomConnection and verify RoomRecovery resumes cleanly
                val peerConn = joinedPeer as? RoomConnection
                assertNotNull(peerConn, "Expected RoomConnection implementation")
                val reconnected =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        joinedPeer.events.first {
                            it is RoomEvent.Snapshot && it.room.status == RoomSnapshot.Status.Connected
                        }
                    }
                peerConn.connectionLost(resumeNow = true)
                reconnected.await()
                assertEquals(RoomSnapshot.Status.Connected, joinedPeer.snapshot().status)
                assertTrue(joinedPeer.snapshot().connectedPlayers >= 2, "Both players should remain connected after resume")
            }
        } finally {
            runCatching { peerRoom?.leave() }
            runCatching { hostRoom?.perform(RoomCommand.End) }
            runCatching { hostRoom?.leave() }
        }
    }

    private fun login(
        http: OkHttpClient,
        apiBase: String,
        identifier: String,
        password: String,
    ): String {
        val body =
            RawJSON
                .objectOf(
                    "identifier" to RawJSON.of(identifier),
                    "password" to RawJSON.of(password),
                ).text
                .toRequestBody("application/json".toMediaType())
        val req =
            Request
                .Builder()
                .url("$apiBase/auth/login")
                .header("Accept", "application/json")
                .post(body)
                .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body.string()
            assertTrue(resp.isSuccessful, "Login failed with HTTP ${resp.code}")
            val root = JSONSlices.orNull(text) ?: error("Invalid login JSON")
            val data = root["data"]?.let { JSONSlices.orNull(it) } ?: root
            return data.string("accessToken")
                ?: data.string("access_token")
                ?: data["tokens"]?.let { JSONSlices.orNull(it)?.string("accessToken") }
                ?: error("Missing accessToken in login response")
        }
    }

    private fun resolveOnlineGame(
        http: OkHttpClient,
        apiBase: String,
        token: String,
    ): PlayGame {
        val req =
            Request
                .Builder()
                .url("$apiBase/games?limit=20")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        http.newCall(req).execute().use { resp ->
            assertTrue(resp.isSuccessful, "GET /games failed with HTTP ${resp.code}")
            val text = resp.body.string()
            val root = JSONSlices.orNull(text) ?: error("Invalid /games JSON")
            val data = root["data"]?.let { JSONSlices.orNull(it) } ?: root
            val itemsJson = data["items"] ?: error("Missing data.items in /games response")
            val items = JSONValue.parseOrNull(itemsJson)?.array ?: error("data.items is not an array")
            for (game in items) {
                val id = game["game"]?.string ?: game["id"]?.string ?: continue
                val version = game["version"]?.int ?: 1
                val online = game["online"]?.bool ?: false
                val capacity = game["capacity"]?.int ?: 2
                if (online && capacity >= 2) {
                    val title = game["title"]?.string ?: id
                    return PlayGame(id = id, version = version, title = title, online = true)
                }
            }
        }
        error("Could not resolve any online game from $apiBase/games?limit=20")
    }
}
