package me.onvo.domain.build

import java.io.File
import java.net.URI
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions

class FileEditStoreTest {
    private val root = createTempDirectory("edits").toFile()
    private val store = FileEditStore(root, Dispatchers.Unconfined)
    private val saved = ProjectEdits.of(Project("night-shift", GameManifest("Night Shift", images = persistentListOf("a.webp")), 1, updatedAt = "now"))
    private val edited = saved.copy(
        form = saved.form.copy(
            english = ListingWords("Late \"Shift\" 🎮", "Two\nlines"),
            languages = persistentSetOf(ListingLanguage.Arabic),
            orientation = GamePlayerOptions.Orientation.Landscape,
            collections = persistentListOf(RoomCollection("cards", "a rule of tomorrow")),
        ),
    )

    @AfterTest
    fun tidy() {
        root.deleteRecursively()
    }

    private fun file(address: String) = File(URI(address))

    @Test
    fun editsComeBackAsTheyWere() = runTest {
        val picture = assertNotNull(store.add("7", "night-shift", byteArrayOf(1, 2)))
        val edits = edited.copy(artwork = (listOf(pickedArtwork(picture).copy(fileId = "f")) + saved.artwork).toImmutableList())
        store.save("7", edits)
        val again = assertNotNull(FileEditStore(root, Dispatchers.Unconfined).load("7", "night-shift"))
        assertEquals(edits.form, again.form)
        assertEquals(edits.savedForm, again.savedForm)
        assertEquals(edits.artwork.map { it.source to it.fileId }, again.artwork.map { it.source to it.fileId })
        assertContentEquals(byteArrayOf(1, 2), store.read("7", "night-shift", picture))
    }

    @Test
    fun aTakenBackPictureCanStillComeBack() = runTest {
        val picture = assertNotNull(store.add("7", "night-shift", byteArrayOf(1)))
        store.save("7", saved.copy(artwork = (saved.artwork + pickedArtwork(picture)).toImmutableList()))
        store.forget("7", "night-shift")
        assertTrue(file(store.picture("7", "night-shift", picture)).exists())
        assertTrue(store.all("7").isEmpty())
        assertFalse(file(store.picture("7", "night-shift", picture)).exists())
    }

    @Test
    fun aPictureThatIsGoneDoesNotComeBack() = runTest {
        store.save("7", edited.copy(artwork = (saved.artwork + pickedArtwork("lost.jpg")).toImmutableList()))
        assertEquals(1, store.load("7", "night-shift")?.artwork?.size)
    }

    @Test
    fun brokenOrUnchangedEditsAreNothing() = runTest {
        store.save("7", saved)
        assertNull(store.load("7", "night-shift"))
        store.save("7", edited)
        File(root, "7/night-shift/edits.json").writeText("{\"id\":")
        assertNull(store.load("7", "night-shift"))
        File(root, "7/night-shift/edits.json").writeText("{\"id\":\"night-shift\"}")
        assertNull(store.load("7", "night-shift"))
    }

    @Test
    fun anotherAccountFindsNothing() = runTest {
        store.save("7", edited)
        store.keepOnly("8")
        assertTrue(store.all("7").isEmpty())
        store.save("8", edited)
        store.keepOnly(null)
        assertFalse(root.exists())
    }

    @Test
    fun namesFromOutsideStayInside() = runTest {
        store.save("../../7", edited.copy(id = "../up"))
        assertEquals(1, root.listFiles().orEmpty().size)
        assertNotNull(store.load("../../7", "../up"))
    }
}
