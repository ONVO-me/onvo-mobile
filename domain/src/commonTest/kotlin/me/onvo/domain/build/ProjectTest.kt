package me.onvo.domain.build

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameText

class ProjectTest {
    private val approved = GameReview(3, GameReview.Decision.Approved)
    private val changes = GameReview(3, GameReview.Decision.ChangesRequested)
    private val project = Project("reef-relay", GameManifest(title = "Réef Relay", capacity = 1), latest = 3)
    private val link = GamePlayLink("link_1", 3, guests = true)

    @Test
    fun theStatusNamesWhatPlayersGet() {
        assertEquals(Project.Status.Draft, project.status)
        assertEquals(Project.Status.Approved, project.copy(review = approved).status)
        assertEquals(Project.Status.ChangesRequested, project.copy(review = changes).status)
        assertEquals(Project.Status.Draft, project.copy(review = approved, isListingChanged = true).status)
        assertEquals(Project.Status.Link(3, behind = false), project.copy(link = link).status)
        assertEquals(Project.Status.Store(2, behind = true), project.copy(link = link, live = 2).status)
        assertEquals(Project.Place.Store, project.copy(link = link, live = 2).place)
    }

    @Test
    fun thereIsAlwaysOneNextStep() {
        assertEquals(Project.NextStep.AddBuild, project.copy(latest = 0).nextStep(true))
        assertEquals(Project.NextStep.FixReview, project.copy(review = changes).nextStep(true))
        assertEquals(Project.NextStep.CreateLink, project.nextStep(true))
        assertEquals(Project.NextStep.UpdateLink, project.copy(link = link).nextStep(false))
        assertEquals(Project.NextStep.Share, project.copy(link = link).nextStep(true))
        assertEquals(Project.NextStep.UpdateStore, project.copy(live = 2).nextStep(true))
        assertEquals(Project.StoreStage.NeedsReview, project.copy(review = approved).storeStage(false))
        assertEquals(Project.StoreStage.Approved, project.copy(review = approved).storeStage(true))
    }

    @Test
    fun theAnswerOfAWriteKeepsWhatItLeavesOut() {
        val old = project.copy(link = link, review = approved)
        assertEquals(link, old.taking(project).link)
        assertEquals(approved, old.taking(project).review)
        assertNull(old.taking(project.copy(latest = 4)).review, "the check was about the version before")
    }

    @Test
    fun searchIgnoresAccentsAndShortVowels() {
        assertTrue(project.matches("reef"))
        assertTrue(project.matches(" RÉEF "))
        assertFalse(project.matches("boat"))
        val arabic = project.copy(listing = project.listing.copy(translations = persistentMapOf("ar" to GameText("سِبَاقٌ", ""))))
        assertTrue(arabic.matches("سباق"))
    }

    @Test
    fun aListingIsCheckedInEveryLanguage() {
        val listing = GameManifest(title = "Fine", online = true, capacity = 4, minPlayers = 2)
        assertEquals(emptyList(), listing.problems)
        assertEquals(
            listOf(ListingProblem.Title("ar"), ListingProblem.Capacity, ListingProblem.MinPlayers),
            listing.copy(translations = persistentMapOf("ar" to GameText(" ", "")), capacity = 1).problems,
        )
        assertEquals(listOf<ListingProblem>(ListingProblem.MinPlayers), listing.copy(online = false).problems)
    }

    @Test
    fun picturesGoByTheirPlace() {
        val saved = listOf("a", "b", "a")
        val art = artworkOf(saved)
        assertTrue(art.isSame(saved))
        assertEquals(listOf<GameImage>(GameImage.Existing(1), GameImage.Existing(0), GameImage.Existing(2)), listOf(art[1], art[0], art[2]).gallery(saved))
        val picked = Artwork("new", Artwork.Source.Picked("file"))
        assertNull((art + picked).gallery(saved), "it is not uploaded yet")
        assertEquals(GameImage.Uploaded("7"), (art + picked.copy(fileId = "7")).gallery(saved)?.last())
        assertNull(art.gallery(listOf("a", "b")), "one of them is gone")
        assertEquals(listOf("c", "b"), art.moved(saved, listOf("c", "b")).map { it.url })
        assertEquals(listOf("b", "a", "c"), listOf(art[1], art[0]).moved(listOf("a", "b"), listOf("a", "b", "c")).map { it.url })
    }

    @Test
    fun refusalsChooseTheirText() {
        fun failure(
            status: Int,
            message: String,
        ) = ProjectFailure.of(AppError.Network.ClientError(status, message, refusal = Refusal(status, "x", message)))
        assertEquals(ProjectFailure.Exists, failure(409, "This game ID is already registered."))
        assertEquals(ProjectFailure.LiveChanged, failure(409, "The live release changed."))
        assertEquals(ProjectFailure.Conflict, failure(409, "Something new"))
        assertEquals(ProjectFailure.Minimum, failure(422, "Minimum players must fit."))
        assertEquals(ProjectFailure.Account, failure(403, "An active account is needed."))
        assertEquals(ProjectFailure.Files, failure(503, "Game file storage is unavailable."))
        assertEquals(ProjectFailure.Offline, ProjectFailure.of(AppError.Network.NoConnection()))
    }
}
