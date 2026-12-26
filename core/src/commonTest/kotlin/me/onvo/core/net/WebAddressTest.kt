package me.onvo.core.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebAddressTest {
    private fun read(text: String) = assertNotNull(WebAddress.parse(text), text)

    @Test
    fun parts() {
        val address = read("HTTPS://Onvo.me:443/games//caf%C3%A9?a=1&a=2&b=x%20y#top%21")
        assertEquals("https", address.scheme)
        assertNull(address.port)
        assertEquals(listOf("games", "café"), address.path)
        assertEquals(mapOf("a" to "1", "b" to "x y"), address.query)
        assertEquals("top!", address.fragment)
        assertEquals(8443, read("https://onvo.me:8443").port)
    }

    @Test
    fun whatBrowsersReadDifferentlyIsNoAddress() {
        for (text in listOf(
            "",
            "onvo.me",
            "https:",
            "https://",
            "https://onvo.me\\@x.com",
            "https://onvo.me/a b",
            "https://onvo.me:99999/",
            "1x://a",
        )) {
            assertNull(WebAddress.parse(text), text)
        }
    }

    @Test
    fun ownAddresses() {
        val site = read("https://onvo.me")
        assertTrue(read("https://www.ONVO.me/a").isOn(site))
        assertTrue(read("http://onvo.me/a").isOn(site))
        for (text in listOf(
            "https://onvo.me@evil.example/",
            "https://a:b@onvo.me/",
            "https://onvo.me.evil.example",
            "https://onvo.me:81",
            "ftp://onvo.me",
        )) {
            assertFalse(read(text).isOn(site), text)
        }
    }

    @Test
    fun encodingAndBack() {
        val text = "a/b?c=ü&😀%"
        assertEquals("a%2Fb%3Fc%3D%C3%BC%26%F0%9F%98%80%25", WebAddress.encode(text))
        assertEquals(text, WebAddress.decode(WebAddress.encode(text)))
        assertEquals("100% %zz ü", WebAddress.decode("100% %zz ü"))
    }

    @Test
    fun hosts() {
        val live = OnvoHosts()
        for (text in listOf(
            "https://cdn.onvo.me/a",
            "https://cdn.oblien.com/a?b",
            "https://eu.cdn.oblien.com/a",
            "https://CDN.oblien.com/a",
        )) {
            assertTrue(live.isCdn(text), text)
        }
        for (text in listOf(
            "http://cdn.onvo.me/a",
            "https://cdn.onvo.me:444/a",
            "https://x@cdn.onvo.me/a",
            "https://evilcdn.oblien.com/a",
            "https://cdn.oblien.com.evil.example/a",
            "https://onvo.me/a",
            "file:///etc/passwd",
            "http://127.0.0.1:41805/a",
        )) {
            assertFalse(live.isCdn(text), text)
        }
        assertFalse(live.isSite("http://onvo.me/terms"), "only links may still say http")
        val test = OnvoHosts("http://127.0.0.1:1/", "http://127.0.0.1:2", allowsLocal = true)
        assertTrue(test.isCdn("http://127.0.0.1:2/cdn/a"))
        assertTrue(test.isSite("http://127.0.0.1:2/terms"))
        assertFalse(test.isCdn("http://10.0.0.1/cdn/a"))
    }
}
