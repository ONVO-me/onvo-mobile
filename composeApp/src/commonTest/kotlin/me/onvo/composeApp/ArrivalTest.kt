package me.onvo.composeApp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.composeApp.arrivals.Arrival
import me.onvo.composeApp.arrivals.Asked
import me.onvo.composeApp.arrivals.arrivalOf
import me.onvo.navigation.AppLink
import me.onvo.navigation.ComposeDraft

class ArrivalTest {
    private fun arrive(asked: Asked) = arrivalOf(asked) { if (it.startsWith("https://onvo.me/games/")) AppLink.Game("a") else null }

    private fun view(
        address: String?,
        type: String? = null,
    ) = arrive(Asked(Asked.Kind.View, address = address, type = type))

    @Test
    fun linksAndShortcuts() {
        assertEquals(Arrival.Link(AppLink.Game("a")), view("https://onvo.me/games/a"))
        assertNull(view("https://example.org/games/a"))
        assertNull(view(null))
        assertEquals(Arrival.Post(ComposeDraft()), view("onvo://new/post"))
        assertEquals(Arrival.NewRoom, view("onvo://new/room"))
        val answer = "onvo://oauth/google/callback?ott=1"
        assertEquals(Arrival.SignInAnswer(answer), view(answer))
        assertNull(arrive(Asked(Asked.Kind.Other, address = "https://onvo.me/games/a")))
    }

    @Test
    fun onlyGameFilesOpenInBuild() {
        assertEquals(Arrival.GameFile("content://files/1"), view("content://files/1", "application/zip"))
        assertNull(view("content://files/1", "application/pdf"))
        assertNull(view("file:///data/data/me.onvo.onvo/shared_prefs/onvo.secure.xml", "text/html"))
        assertEquals(
            Arrival.GameFile("content://files/2"),
            arrive(Asked(Asked.Kind.Send, type = "text/html", files = listOf("content://files/2"))),
        )
    }

    @Test
    fun sharedTextAndPicturesBecomeAPost() {
        fun send(
            type: String,
            text: String? = null,
            subject: String? = null,
            files: List<String> = emptyList(),
        ) = (arrive(Asked(Asked.Kind.Send, type = type, text = text, subject = subject, files = files)) as Arrival.Post?)?.draft

        assertEquals("A page\nhttps://example.org", send("text/plain", "https://example.org", "A page")?.text)
        assertEquals("Hi", send("text/plain", "Hi", "Hi")?.text)
        assertNull(send("text/plain", "  "))
        val pictures = List(12) { "content://photos/$it" }
        assertEquals(pictures.take(10), send("image/png", files = pictures + pictures)?.media)
        assertEquals("Look", send("image/*", "Look", files = pictures.take(1))?.text)
        assertNull(send("image/png", files = listOf("file:///sdcard/a.png")))
        assertEquals(10_000, send("text/plain", "a".repeat(20_000))?.text?.length)
    }
}
