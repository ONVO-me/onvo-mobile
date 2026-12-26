package me.onvo.domain.build

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameText

class ProjectRulesTest {
    private val arabic = persistentMapOf("ar" to GameText("مناوبة", "ليل"))

    private fun project(
        latest: Int = 2,
        live: Int? = null,
        link: Int? = null,
        changed: Boolean = false,
        decision: GameReview.Decision? = null,
        listing: GameManifest = GameManifest("Night Shift", "Cook.", GameCategory.Party, images = persistentListOf("a.webp")),
    ) = Project(
        id = "night-shift",
        listing = listing,
        latest = latest,
        live = live,
        updatedAt = "2026-12-24T21:00:00.000Z",
        review = decision?.let { GameReview(latest, it) },
        link = link?.let { GamePlayLink("link_a", it, guests = true) },
        isListingChanged = changed,
    )

    private val approved = GameReview.Decision.Approved
    private val refused = GameReview.Decision.ChangesRequested

    // States

    @Test
    fun theFirstMatchingStatusWins() {
        assertEquals(Project.Status.Store(2, behind = false), project(live = 2, link = 1).status)
        assertEquals(Project.Status.Store(1, behind = true), project(live = 1).status)
        assertEquals(Project.Status.Store(2, behind = true), project(live = 2, changed = true).status)
        assertEquals(Project.Status.Link(1, behind = true), project(link = 1).status)
        assertEquals(Project.Status.Approved, project(decision = approved).status)
        assertEquals(Project.Status.ChangesRequested, project(decision = refused).status)
        assertEquals(Project.Status.Draft, project(changed = true, decision = approved).status)
        // A decision that this version does not know is no approval.
        assertEquals(Project.Status.Draft, project().copy(review = GameReview(2, null)).status)
    }

    @Test
    fun aStoreGameWithALinkCountsOnlyInTheStore() {
        assertEquals(Project.Place.Store, project(live = 2, link = 2).place)
        assertEquals(Project.Place.Link, project(link = 2).place)
        assertEquals(Project.Place.Drafts, project().place)
    }

    @Test
    fun theNextStep() {
        assertEquals(Project.NextStep.AddBuild, project(latest = 0).nextStep(false))
        assertEquals(Project.NextStep.FixReview, project(decision = refused).nextStep(true))
        assertEquals(Project.NextStep.CreateLink, project().nextStep(true))
        assertEquals(Project.NextStep.Share, project(live = 2).nextStep(true))
        assertEquals(Project.NextStep.UpdateStore, project(live = 1).nextStep(true))
        assertEquals(Project.NextStep.UpdateStore, project(live = 2).nextStep(false))
        assertEquals(Project.NextStep.UpdateLink, project(link = 1).nextStep(true))
        assertEquals(Project.NextStep.Share, project(link = 2).nextStep(true))
    }

    @Test
    fun theWayIntoTheStore() {
        assertEquals(Project.StoreStage.NeedsBuild, project(latest = 0).storeStage(false))
        assertEquals(Project.StoreStage.Published, project(live = 2).storeStage(true))
        assertEquals(Project.StoreStage.Approved, project(decision = approved).storeStage(true))
        assertEquals(Project.StoreStage.NeedsReview, project(decision = approved).storeStage(false))
        assertEquals(Project.StoreStage.NeedsUpdate, project(live = 1).storeStage(true))
    }

    @Test
    fun answersOfWritesDoNotLoseTheLink() {
        val before = project(link = 1, decision = approved)
        fun answer(latest: Int) = Project("night-shift", before.listing, latest, updatedAt = "later")
        val after = before.taking(answer(2))
        assertEquals(1, after.link?.version)
        assertEquals(approved, after.review?.decision)
        assertNull(before.taking(answer(3)).review)
    }

    @Test
    fun searchReadsTranslationsAndIgnoresMarks() {
        val texts = persistentMapOf("ar" to GameText("سِباق المقهى", ""))
        val game = project(listing = GameManifest("Café Rush", translations = texts))
        assertTrue(game.matches("cafe"))
        assertTrue(game.matches("  RUSH "))
        assertTrue(game.matches("سباق"))
        assertTrue(game.matches("night-shift"))
        assertFalse(game.matches("other"))
    }

    // Form

    @Test
    fun roomSizesStayValid() {
        val form = ListingForm(capacity = 8, minPlayers = 5).withCapacity(3)
        assertEquals(3, form.minPlayers)
        val solo = form.withOnline(false).stored()
        assertEquals(1 to 1, solo.capacity to solo.minPlayers)
        assertEquals(8, form.copy(capacity = 1, isOnline = false).withOnline(true).capacity)
    }

    @Test
    fun aTranslationNeedsAName() {
        val form = ListingForm(arabic = ListingWords(description = "وصف"))
        assertEquals(listOf<ListingForm.Problem>(ListingForm.Problem.NoName(ListingLanguage.Arabic)), form.problems)
        assertTrue(form.copy(arabic = ListingWords("لعبة", "وصف")).problems.isEmpty())
    }

    @Test
    fun roomDataNames() {
        val rows = listOf(RoomCollection("cards", "owner"), RoomCollection("Cards", "all"), RoomCollection("cards", "all"))
        val form = ListingForm(collections = rows.toImmutableList())
        assertEquals(
            listOf(ListingForm.Problem.CollectionName(rows[1].id), ListingForm.Problem.SameCollection(rows[2].id)),
            form.problems,
        )
        assertTrue(form.withOnline(false).problems.isEmpty())
        assertFalse(RoomCollection("", "all").hasValidName)
        assertFalse(RoomCollection("a".repeat(33), "all").hasValidName)
    }

    // What an edit sends

    private fun ProjectEdits.form(change: (ListingForm) -> ListingForm) = copy(form = change(form))

    private fun sent(
        project: Project = project(),
        change: (ListingForm) -> ListingForm,
    ): GameEdit = ProjectEdits.of(project).form(change).editOf(project, "Untitled game")

    @Test
    fun anEditSendsOnlyWhatChanged() {
        val listing = project().listing
        assertTrue(sent { it }.isEmpty)
        assertTrue(sent { it.copy(english = it.english.copy(title = "Night Shift ")) }.isEmpty)
        assertEquals(listing.copy(title = "Night Shift 2"), sent { it.copy(english = it.english.copy(title = "Night Shift 2 ")) }.listing)
    }

    @Test
    fun whatThisAppDoesNotKnowStays() {
        val roomData = persistentListOf(GamePlayerOptions.Collection("cards", "a rule of tomorrow"))
        val listing = project().listing.copy(
            translations = persistentMapOf("fr" to GameText("Nuit", "")),
            languages = persistentListOf("fr", "en"),
            player = GamePlayerOptions(roomData = roomData),
        )
        val edit = sent(project(listing = listing)) { it.copy(layout = GamePlayerOptions.Layout.Portrait) }
        assertEquals(listing.copy(player = listing.player.copy(layout = GamePlayerOptions.Layout.Portrait)), edit.listing)
        val translated = sent(project(listing = listing)) { it.copy(arabic = ListingWords("ليل", "")) }
        assertEquals(setOf("fr", "ar"), translated.listing.translations.keys)
    }

    @Test
    fun anEmptyNameIsSavedAsUntitled() {
        assertEquals("Untitled game", sent { it.copy(english = it.english.copy(title = " ")) }.listing.title)
    }

    @Test
    fun makingATranslationTheMainTextSendsAllThree() {
        val listing = project().listing.copy(translations = arabic)
        val edit = sent(project(listing = listing)) { it.withMain(ListingLanguage.Arabic) }.listing
        assertEquals(listOf("مناوبة", "ليل", "ar"), listOf(edit.title, edit.description, edit.defaultLocale))
        assertEquals(mapOf("en" to GameText("Night Shift", "Cook.")), edit.translations.toMap())
    }

    @Test
    fun aRemovedTranslationIsGone() {
        val listing = project().listing.copy(translations = arabic)
        assertTrue(sent(project(listing = listing)) { it.copy(arabic = ListingWords()) }.listing.translations.isEmpty())
    }

    @Test
    fun roomDataIsSentWhenItChanged() {
        val edit = sent { it.copy(collections = persistentListOf(RoomCollection("cards", "owner"))) }
        assertEquals(listOf(GamePlayerOptions.Collection("cards", "owner")), edit.listing.player.roomData.toList())
    }

    @Test
    fun picturesAreSentWhenTheirOrderChanged() {
        val project = project(listing = project().listing.copy(images = persistentListOf("a", "b")))
        val edits = ProjectEdits.of(project)
        assertNull(edits.editOf(project, "").gallery)
        val turned = edits.copy(artwork = edits.artwork.reversed().toImmutableList())
        assertEquals(listOf<GameImage>(GameImage.Existing(1), GameImage.Existing(0)), turned.editOf(project, "").gallery)
    }

    // Pictures

    @Test
    fun theGalleryNamesSavedPicturesByPlace() {
        val art = artworkOf(listOf("a", "b", "b")).reversed() + pickedArtwork("x.jpg").copy(fileId = "f")
        assertEquals(
            listOf(GameImage.Existing(1), GameImage.Existing(2), GameImage.Existing(0), GameImage.Uploaded("f")),
            art.gallery(listOf("a", "b", "b")),
        )
        assertNull(art.gallery(listOf("b", "b")))
        assertNull(art.map { it.copy(fileId = null) }.gallery(listOf("a", "b", "b")))
    }

    @Test
    fun picturesOfBothSidesComeTogether() {
        val mine = listOf(pickedArtwork("x.jpg")) + artworkOf(listOf("b", "a"))
        assertEquals(listOf(null, "b", "c"), mine.moved(listOf("a", "b"), listOf("b", "c")).map { it.url })
        assertEquals(listOf("c", "a"), artworkOf(listOf("a")).moved(listOf("a"), listOf("c", "a")).map { it.url })
    }

    // Two sides

    @Test
    fun myEditsKeepTheirFieldsAndTakeTheOthers() {
        val edits = ProjectEdits.of(project()).form { it.copy(english = it.english.copy(title = "Mine")) }
        val theirs = project(listing = project().listing.copy(description = "Theirs", capacity = 4))
        assertTrue(edits.conflictsWith(theirs))
        val moved = edits.movedTo(theirs)
        assertEquals(ListingWords("Mine", "Theirs"), moved.form.english)
        assertEquals(4, moved.form.capacity)
        assertFalse(moved.conflictsWith(theirs))
    }

    @Test
    fun aNewVersionIsNoConflict() {
        val edits = ProjectEdits.of(project()).form { it.copy(english = it.english.copy(title = "Mine")) }
        assertFalse(edits.conflictsWith(project(latest = 3).copy(updatedAt = "later")))
    }

    // Failures

    @Test
    fun serverSentencesChooseAText() {
        fun key(status: Int, message: String = "", code: String = "x"): String {
            val refusal = Refusal(status, code, message)
            val error = if (status >= 500) AppError.Network.ServerError(status, refusal = refusal) else AppError.Network.ClientError(status, refusal = refusal)
            return ProjectFailure.of(error).textKey
        }
        assertEquals("studio.error.connection", ProjectFailure.of(AppError.Network.NoConnection()).textKey)
        assertEquals("studio.error.account", key(403, "Active account required"))
        assertEquals("studio.error.missing", key(404))
        assertEquals("studio.error.buildLimit", key(409, "Release limit reached"))
        assertEquals("studio.impact.stale", key(409, "The live release changed. Review it again."))
        assertEquals("studio.error.draftChanged", key(409, "Draft changed, reload it before saving"))
        assertEquals("studio.error.invalid", key(422, "surprise"))
        assertEquals("studio.error.wait", key(429))
        assertEquals("studio.error.files", key(503, "Game files could not be published."))
        assertEquals("studio.error.files", key(503, "Game file storage is unavailable. Try again later."))
        assertEquals("studio.error.wait", key(409, "Wait for a ready game upload before staging."))
        assertEquals("studio.art.error.upload", key(400, "invalid_upload"))
        assertEquals("studio.art.error.upload", key(400, code = "invalid_upload"))
        assertEquals("studio.error.server", key(502))
    }

    @Test
    fun anIssueNamesItsFieldAndLanguage() {
        assertEquals("title" to "ar", GameReview.Issue("ar.title").let { it.field to it.language })
        assertEquals("cover" to null, GameReview.Issue("cover").let { it.field to it.language })
    }
}
