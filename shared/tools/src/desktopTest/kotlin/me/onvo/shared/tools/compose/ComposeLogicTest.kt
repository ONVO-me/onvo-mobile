package me.onvo.shared.tools.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameRef
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.media.UploadKind
import me.onvo.domain.posts.PostAttachment
import me.onvo.testkit.fakes.FakeUploads

class ComposeLogicTest {
    private val uploads = FakeUploads()
    private val upload = AttachmentUpload(uploads, UploadKind.ReplyMedia)
    private val picture = ComposerAttachment.Picture(byteArrayOf(1, 2, 3), ComposerAttachment.Kind.Drawing)

    @Test
    fun theCounterComesWhenItMattersAndNothingIsCut() {
        assertEquals(TextSpace.Plenty, TextSpace.of("a".repeat(879), 1000))
        assertEquals(TextSpace.Left(120), TextSpace.of("a".repeat(880), 1000))
        assertEquals(TextSpace.Left(0), TextSpace.of("a".repeat(1000) + "  ", 1000))
        assertEquals(TextSpace.Over(2), TextSpace.of("a".repeat(1002), 1000))
    }

    @Test
    fun onePictureIsUploadedOnce() = runTest {
        val shares = mutableListOf<Float>()
        val first = upload.prepare(picture) { shares += it }
        val again = upload.prepare(picture)
        assertEquals(first, again)
        assertEquals(listOf(0f, 0.5f, 1f), shares)
        assertEquals(1, uploads.kinds.size)
        assertEquals(true, ((first as AppResult.Success).value as PostAttachment.Photo).isDrawing)
    }

    @Test
    fun anotherPictureAndALostFileAreUploadedAgain() = runTest {
        upload.prepare(picture)
        upload.prepare(ComposerAttachment.Picture(byteArrayOf(1, 2, 3)))
        assertEquals(2, uploads.kinds.size)
        upload.forget()
        upload.prepare(ComposerAttachment.Picture(byteArrayOf(1, 2, 3)))
        assertEquals(3, uploads.kinds.size)
    }

    @Test
    fun aFailedUploadIsTriedAgain() = runTest {
        uploads.failure = AppError.Network.NoConnection()
        assertIs<AppResult.Failure<*>>(upload.prepare(picture))
        uploads.failure = null
        assertIs<AppResult.Success<*>>(upload.prepare(picture))
    }

    @Test
    fun gamesAndSongsNeedNoUpload() = runTest {
        val game = upload.prepare(ComposerAttachment.Game(GameRef("mosslight")))
        val song = upload.prepare(ComposerAttachment.Catalog(CatalogPick("s", "Song", null, null, CatalogKind.Song)))
        assertIs<PostAttachment.Game>((game as AppResult.Success).value)
        assertIs<PostAttachment.Catalog>((song as AppResult.Success).value)
        assertNull((upload.prepare(null) as AppResult.Success).value)
        assertEquals(0, uploads.kinds.size)
    }

    @Test
    fun aPastedAddressIsFoundButATypedOneIsNot() {
        val address = "https://onvo.me/games/mosslight"
        assertEquals("Try", PastedCard.find("Try ", "Try $address")?.caption)
        assertEquals("mosslight", PastedCard.find("", address)?.ref?.id)
        // The last letter of an address that is written by hand.
        assertNull(PastedCard.find(address.dropLast(1), address))
        assertNull(PastedCard.find("", "https://example.com/games/mosslight"))
    }
}
