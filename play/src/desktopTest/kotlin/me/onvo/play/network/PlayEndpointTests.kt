package me.onvo.play.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.play.bundles.assertPlayError

class PlayEndpointTests {
    @Test
    fun buildsAddresses() {
        val remote = PlayEndpoint("https://api.test.invalid/v3//", "test")
        assertEquals("https://api.test.invalid/v3/play/test/rooms", remote.play("rooms"))
        assertEquals("https://api.test.invalid/v3/games/test/shared/key", remote.shared("/key"))
        assertEquals("wss://api.test.invalid/v3/play/socket", remote.socket)
        for (host in listOf("127.0.0.1", "localhost", "[::1]")) {
            assertEquals("ws://$host:8080/v3/play/socket", PlayEndpoint("http://$host:8080/v3", "test").socket)
        }
    }

    @Test
    fun refusesUnsafeAddresses() {
        val refused =
            listOf(
                "http://api.test.invalid/v3",
                "ftp://127.0.0.1/v3",
                "https://user@test.invalid/v3",
                "https://user:pass@test.invalid/v3",
                "https://test.invalid/v3?a=1",
                "https://test.invalid/v3#a",
                "/v3",
                "",
                "http://127.0.0.1.example/v3",
                "wss://test.invalid/v3",
            )
        for (api in refused) assertPlayError("invalid_endpoint", api) { PlayEndpoint(api, "test") }
    }

    @Test
    fun checksTheGameID() {
        for (game in listOf("", "Test", "a/b", "a.b", "é", "a".repeat(65))) {
            assertPlayError("invalid_game", game) { PlayEndpoint("https://test.invalid/v3", game) }
        }
        PlayEndpoint("https://test.invalid/v3", "link_0-9")
    }

    @Test
    fun onlyASafeSocketAddressReplacesTheDefault() {
        val secure = "wss://test.invalid/v3/play/socket"
        val local = "ws://127.0.0.1:1/v3/play/socket"
        assertEquals(secure, PlayEndpoint.socket(null, secure))
        assertEquals(secure, PlayEndpoint.socket("", secure))
        for ((address, current) in listOf("wss://edge.invalid:444/v3/play/socket" to secure, "ws://127.0.0.1:2/v3/play/socket" to local)) {
            assertEquals(address, PlayEndpoint.socket(address, current))
        }
        val refused =
            listOf(
                "ws://127.0.0.1:2/v3/play/socket" to secure,
                "ws://localhost:2/v3/play/socket" to local,
                "ws://edge.invalid/v3/play/socket" to local,
                "https://edge.invalid/v3/play/socket" to secure,
                "wss://edge.invalid/v3/play/other" to secure,
                "wss://edge.invalid/v3/play/socket?a=1" to secure,
                "wss://edge.invalid/v3/play/socket#a" to secure,
                "wss://a@edge.invalid/v3/play/socket" to secure,
                "/v3/play/socket" to secure,
                "not a url" to secure,
            )
        for ((address, current) in refused) assertPlayError("invalid_endpoint", address) { PlayEndpoint.socket(address, current) }
    }

    /** Parsers that disagree about such texts would check one host and connect to another. */
    @Test
    fun ambiguousAddressesAreNoAddresses() {
        val ambiguous =
            listOf(
                "https://good.example\\@evil.example/",
                "https://good.example\t/",
                "https://good.example /",
                "https:/good.example/",
                "https:good.example",
                "//good.example/",
                "https://good.example:/",
                "https://good.example:0/",
                "https://good.example:443x/",
                "https://göod.example/",
                "https://good.example/%",
                "https://good.example/%2",
                "https://good.example/%zz",
                "https://[::1/",
                "https://a[b]/",
                "https://%67ood.example/",
                "https://good.example/\n",
            )
        for (text in ambiguous) assertNull(WebAddress.parse(text), text)
        val address = "https://good.example:8443/a%20b/c?d=e?f#g"
        assertEquals(address, WebAddress.parse(address).toString())
        assertEquals("good.example", WebAddress.parse("HTTPS://GOOD.example")?.host)
    }

    @Test
    fun escapes() {
        assertEquals("a%2F..%2Fb%3F%C3%A9-_.~", WebAddress.encodePart("a/../b?é-_.~"))
        assertEquals("a/é+", WebAddress.decode("a%2F%c3%A9+"))
        for (broken in listOf("%", "%2", "%zz", "%FF", "%+1", "a%C3")) assertNull(WebAddress.decode(broken), broken)
    }
}
