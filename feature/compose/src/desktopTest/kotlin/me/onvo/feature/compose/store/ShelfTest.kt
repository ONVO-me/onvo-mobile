package me.onvo.feature.compose.store

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.PostAudience
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.newFolder
import me.onvo.feature.compose.postShelf
import okio.FileSystem

class ShelfTest {
    private val files = FileSystem.SYSTEM
    private val folder = newFolder()
    private var time = 1_000L

    private fun TestScope.shelf() = postShelf(StandardTestDispatcher(testScheduler), folder) { time++ }

    @Test
    fun `a draft comes back with its picture`() = runTest {
        val first = shelf().also { it.open("1") }
        val name = assertNotNull(first.addFile(byteArrayOf(1, 2, 3), "jpg"))
        val post = SavedPost("Hi", PostAudience.Followers, Category.Food, SavedCard.Picture(name))
        first.put(Saved("a", "1", content = post))

        val second = shelf().also { it.open("1") }
        assertEquals(post, second["a"]?.content)
        assertContentEquals(byteArrayOf(1, 2, 3), second.read(name))
    }

    @Test
    fun `a replaced picture leaves no file`() = runTest {
        val shelf = shelf().also { it.open("1") }
        val old = assertNotNull(shelf.addFile(byteArrayOf(1), "jpg"))
        shelf.put(Saved("a", "1", content = SavedPost(card = SavedCard.Picture(old))))
        shelf.put(Saved("a", "1", content = SavedPost("Words")))
        assertNull(shelf.read(old))
    }

    @Test
    fun `a late write does not bring a draft back`() = runTest {
        val shelf = shelf().also { it.open("1") }
        shelf.put(Saved("a", "1", content = SavedPost("One")))
        shelf.remove("a")
        shelf.put(Saved("a", "1", content = SavedPost("Old")))
        assertNull(shelf["a"])
        assertNull(shelf().also { it.open("1") }["a"])
    }

    @Test
    fun `drafts of another account go`() = runTest {
        val shelf = shelf().also { it.open("1") }
        val picture = assertNotNull(shelf.addFile(byteArrayOf(1), "jpg"))
        shelf.put(Saved("a", "1", content = SavedPost("Secret", card = SavedCard.Picture(picture))))
        val other = shelf().also { it.open("2") }
        assertEquals(0, other.entries.value.size)
        assertEquals(emptyList(), files.list(folder))
        assertNull(shelf().also { it.open("1") }["a"])
    }

    @Test
    fun `a damaged file costs only itself`() = runTest {
        val shelf = shelf().also { it.open("1") }
        shelf.put(Saved("a", "1", content = SavedPost("One")))
        files.write(folder / "b.json") { writeUtf8("{\"id\":") }
        files.write(folder / "lost.jpg") { writeByte(1) }
        assertEquals(
            listOf("a"),
            shelf()
                .also { it.open("1") }
                .entries.value
                .map { it.id },
        )
        assertEquals(1, files.list(folder).size)
    }

    @Test
    fun `nothing stays after signing out`() = runTest {
        val shelf = shelf().also { it.open("1") }
        shelf.put(Saved("a", "1", content = SavedPost("One")))
        shelf.wipe()
        shelf.put(Saved("a", "1", content = SavedPost("Late")))
        assertEquals(0, shelf.entries.value.size)
        assertEquals(
            0,
            shelf()
                .also { it.open(null) }
                .entries.value.size,
        )
    }
}
