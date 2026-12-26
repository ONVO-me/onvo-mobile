package me.onvo.domain.build

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameText

/** Changes to one game that exist only on this phone, and what they are based on. */
data class ProjectEdits(
    /** The game. */
    val id: String,
    /** The saved listing the edits belong to. */
    val savedForm: ListingForm,
    val savedImages: ImmutableList<String>,
    /** [Project.updatedAt] of that listing. */
    val savedAt: String,
    val form: ListingForm = savedForm,
    val artwork: ImmutableList<Artwork> = artworkOf(savedImages).toImmutableList(),
) {
    val isArtworkChanged: Boolean get() = !artwork.isSame(savedImages)
    val hasChanges: Boolean get() = form != savedForm || isArtworkChanged

    val pickedFiles: Set<String> get() = artwork.mapNotNullTo(mutableSetOf()) { it.file }

    /** Somebody else saved a listing with other content. */
    fun conflictsWith(project: Project): Boolean =
        hasChanges && (ListingForm.of(project.listing) != savedForm || project.listing.images != savedImages)

    /** Puts the edits on top of what the server has now. */
    fun movedTo(project: Project): ProjectEdits {
        val newForm = ListingForm.of(project.listing)
        return copy(
            savedForm = newForm,
            savedImages = project.listing.images,
            savedAt = project.updatedAt,
            form = form.moved(savedForm, newForm),
            artwork = artwork.moved(savedImages, project.listing.images).toImmutableList(),
        )
    }

    fun withoutUploads(): ProjectEdits = copy(artwork = artwork.map { it.copy(fileId = null) }.toImmutableList())

    /** The form as it goes to the server. Every game has a name there. */
    private fun sent(untitled: String): ListingForm {
        val form = form.stored()
        return if (form.main.title.isEmpty()) form.with(form.mainLanguage, form.main.copy(title = untitled)) else form
    }

    /**
     * What the server gets. Everything that was not touched here stays as it is in [project], also
     * what this version of the app does not know.
     *
     * @param untitled the name of a game without one, in the main language of its page.
     */
    fun editOf(
        project: Project,
        untitled: String,
    ): GameEdit {
        val form = sent(untitled)
        val old = savedForm.stored()
        val listing = project.listing

        fun <T> pick(
            kept: T,
            field: (ListingForm) -> T,
        ): T = field(form).let { if (it == field(old)) kept else it }

        // The three texts belong together: a translation of the main language is refused.
        val isMoved = old.mainLanguage != form.mainLanguage
        val before = old.words(form.mainLanguage)
        val others = listing.translations.filterKeys { ListingLanguage.of(it) == null }
        val translation = form.translation?.let { mapOf(form.mainLanguage.other.wire to GameText(it.title, it.description)) }.orEmpty()
        val player = listing.player.copy(
            layout = pick(listing.player.layout) { it.layout },
            orientation = pick(listing.player.orientation) { it.orientation },
            roomStart = pick(listing.player.roomStart) {
                if (it.startsFromHostSave) GamePlayerOptions.RoomStart.Solo else GamePlayerOptions.RoomStart.Fresh
            },
            roomData = pick(listing.player.roomData) { side ->
                side.collections.map { GamePlayerOptions.Collection(it.name, it.write) }.toImmutableList()
            },
        )
        val changed = listing.copy(
            title = if (isMoved || form.main.title != before.title) form.main.title else listing.title,
            description = if (isMoved || form.main.description != before.description) form.main.description else listing.description,
            defaultLocale = if (isMoved) form.mainLanguage.wire else listing.defaultLocale,
            translations = if (isMoved || old.translation != form.translation) (others + translation).toImmutableMap() else listing.translations,
            category = pick(listing.category) { it.category },
            online = pick(listing.online) { it.isOnline },
            capacity = pick(listing.capacity) { it.capacity },
            minPlayers = pick(listing.minPlayers) { it.minPlayers },
            guests = pick(listing.guests) { it.allowsGuests },
            pointerLock = pick(listing.pointerLock) { it.usesMouse },
            languages = pick(listing.languages) { side ->
                ListingLanguage.entries.filter { it in side.languages }.map { it.wire }.toImmutableList()
            },
            player = player,
        )
        return GameEdit(project, changed, if (isArtworkChanged) artwork.gallery(savedImages) else null)
    }

    /** The server has exactly this. */
    fun isSavedIn(
        project: Project,
        untitled: String,
    ): Boolean {
        val images = project.listing.images
        return ListingForm.of(project.listing).stored() == sent(untitled) &&
            images.size == artwork.size &&
            artwork.zip(images).all { (art, address) -> art.url == null || art.url == address }
    }

    companion object {
        fun of(project: Project) = ProjectEdits(project.id, ListingForm.of(project.listing), project.listing.images, project.updatedAt)
    }
}

/** The name of a picture that was chosen on this phone. */
val Artwork.file: String? get() = (source as? Artwork.Source.Picked)?.file

fun pickedArtwork(file: String): Artwork = Artwork(newKey(), Artwork.Source.Picked(file))

@OptIn(ExperimentalUuidApi::class)
internal fun newKey(): String = Uuid.random().toString()
