package me.onvo.design.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class MediaAttachmentTest {
    private fun media(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun `uploads are pictures whatever they are called`() {
        val url = "https://cdn.example/x.webp"
        for (type in listOf("image/webp", "draw", "drawing", null)) {
            assertEquals(MediaAttachment.Pictures(listOf(MediaItem(url))), MediaAttachment.of(url, type))
        }
        assertNull(MediaAttachment.of("", "image/png"))
        assertNull(MediaAttachment.of(null, null))
        assertNull(MediaAttachment.of("file:///data/data/me.onvo/shared_prefs", "image/png"))
        assertNull(MediaAttachment.of("content://contacts", null))
    }

    @Test
    fun videos() = assertEquals(
        MediaAttachment.Video("https://cdn.example/x.mp4"),
        MediaAttachment.of("https://cdn.example/x.mp4", "video/mp4"),
    )

    @Test
    fun `a film carries its facts`() {
        val value =
            media(
                """{"type":"movie","id":"1","title":"Dune","subtitle":"2021","image":"https://i.example/p.jpg","backdrop":null,
                "meta":{"rate":7.84,"runtime":155,"year":2021,"overview":"Sand."}}""",
            )
        val film = assertIs<MediaAttachment.Resource>(MediaAttachment.of(null, "movie", value)).resource
        assertEquals(MediaResource.Kind.Film, film.kind)
        assertEquals(78, film.score)
        assertEquals(155, film.minutes)
        assertEquals(2021, film.year)
        assertNull(film.backdrop)
        assertNull(film.link)
    }

    @Test
    fun `a song opens only secure links`() {
        fun link(url: String) = MediaResource.of("song", media("""{"title":"Aja","meta":{"url":"$url","rate":0}}"""))?.link
        assertEquals("https://open.spotify.com/track/1", link("https://open.spotify.com/track/1"))
        for (url in listOf("javascript:alert(1)", "http://open.spotify.com/1", "intent://x#Intent;end", "https://a@b.example/")) {
            assertNull(link(url), url)
        }
    }

    @Test
    fun `a film without its snapshot is unavailable`() = assertEquals(MediaAttachment.Unavailable, MediaAttachment.of(null, "movie"))

    @Test
    fun `YouTube addresses`() {
        val videos =
            listOf(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3",
                "https://youtu.be/dQw4w9WgXcQ?si=x",
                "https://youtube.com/shorts/dQw4w9WgXcQ",
                "https://m.youtube.com/live/dQw4w9WgXcQ",
            )
        for (url in videos) assertEquals("dQw4w9WgXcQ", LinkTarget.of(url)?.youTubeId, url)
        val others =
            listOf("https://youtube.com/@onvo", "https://youtube.com/watch?v=short", "https://notyoutube.com/watch?v=dQw4w9WgXcQ")
        for (url in others) assertNull(LinkTarget.of(url)?.youTubeId, url)
        assertNull(LinkTarget.of("data:text/plain,hi"))
        assertNull(LinkTarget.of("https://onvo.me@evil.example/"), "the site is not what it looks like")
        assertEquals("onvo.me", LinkTarget.of("https://www.onvo.me/")?.site)
    }

    @Test
    fun `an address that repeats keeps its own page`() {
        val items = MediaItem.list(listOf("a", "b", "a"))
        assertEquals(3, items.map { it.id }.toSet().size)
        assertEquals(listOf("a", "b", "a"), items.map { it.url })
    }

    @Test
    fun `the viewer starts at the tapped picture`() {
        val items = MediaItem.list(listOf("a", "b"))

        fun start(id: String?) = MediaViewerState().apply { open(items, id) }.request?.start
        assertEquals(1, start("b"))
        assertEquals(0, start("gone"))
        assertNull(MediaViewerState().apply { open(emptyList()) }.request)
    }
}

class AvatarFaceTest {
    @Test
    fun `the stand-in picture of the server becomes a letter`() {
        val standIns =
            listOf(
                "https://www.gravatar.com/avatar/00000000000000000000000000000000?d=mp",
                "https://cdn.example/profile/user.jpg",
                "",
                null,
            )
        for (url in standIns) assertEquals(AvatarFace.Initial("S"), AvatarFace.of(url, name = "sana"), url)
    }

    @Test
    fun `guests wear a mask`() {
        assertEquals(AvatarFace.Guest, AvatarFace.of("https://cdn.example/a.png", name = "Sana", isGuest = true))
        assertEquals(AvatarFace.Guest, AvatarFace.of("/guest-avatar.svg", name = "ONVO Guest"))
    }

    @Test
    fun `photos and their fallback`() {
        val large = "https://cdn.example/a/profile_large/x.webp"
        val small = "https://cdn.example/a/profile/x.webp"
        assertEquals(AvatarFace.Picture(large, small), AvatarFace.of(large, small, "Sana"))
        assertEquals(AvatarFace.Picture(small, null), AvatarFace.of(small, small, "Sana"))
    }

    @Test
    fun `names without letters`() {
        assertEquals(AvatarFace.Person, AvatarFace.of(null, name = "…"))
        assertEquals(AvatarFace.Initial("ل"), AvatarFace.of(null, name = "✨ ليلى"))
    }

    @Test
    fun `tones stay the same`() {
        assertEquals(CoverTone.of("Mosslight"), CoverTone.of("Mosslight"))
        val tones = listOf("Mosslight", "Afterglow", "Timberline", "Switchback", "Downbeat").map { CoverTone.of(it).color }
        assertEquals(true, tones.toSet().size > 1)
    }
}
