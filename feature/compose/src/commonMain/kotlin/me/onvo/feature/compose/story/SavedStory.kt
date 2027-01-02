package me.onvo.feature.compose.story

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import me.onvo.domain.stories.StoryPlacement
import me.onvo.feature.compose.logic.SavedGame

/** A story that is not published yet, as it lies on this device. */
@Immutable
@Serializable
data class SavedStory(
    val kind: Kind = Kind.Photo,
    /** The words of a game or of a story of text. Photos have their own. */
    val words: String = "",
    val game: SavedGame? = null,
    val roll: StoryRoll = StoryRoll(),
    val background: StoryBackground = StoryBackground.Ink,
    /** What lies on the background of a story of text. */
    val decor: StoryDecor = StoryDecor(),
    /** How many days it is meant to run. */
    val days: Int = 1,
    /** Set when it is finished and only has to be sent. */
    val parcel: SavedParcel? = null,
) {
    enum class Kind { Photo, Game, Text }

    /** A chosen background alone is no reason to keep a draft. */
    val isEmpty: Boolean get() = game == null && roll.isEmpty && words.isBlank() && decor.isEmpty

    val files: Set<String>
        get() =
            buildSet {
                roll.photos.forEach { add(it.id) }
                parcel?.frames?.forEach { add(it.file) }
                parcel?.video?.posterFile?.let { add(it) }
                parcel?.video?.overlayFile?.let { add(it) }
            }
}

/** A finished video story queued for upload and publish. */
@Immutable
@Serializable
data class SavedVideoParcel(
    val id: String,
    val file: String,
    val width: Int,
    val height: Int,
    val duration: Double,
    val start: Double,
    val end: Double,
    val place: StoryPlacement? = null,
    val posterFile: String? = null,
    val overlayFile: String? = null,
    val caption: String? = null,
)

/** The finished pictures, so that sending them needs no screen. */
@Immutable
@Serializable
data class SavedParcel(
    val frames: List<Frame> = emptyList(),
    val days: Int? = null,
    /** The live story that makes room for this one. */
    val replaces: String? = null,
    val video: SavedVideoParcel? = null,
) {
    @Immutable
    @Serializable
    data class Frame(
        val file: String,
        val caption: String? = null,
    )
}

/** What lies behind a story of words. White text reads well on all of them. From top to bottom. */
enum class StoryBackground(
    val textKey: String,
    val stops: List<Pair<Float, Long>>,
) {
    Ink("stories.composer.background.ink", listOf(0f to 0xFF2A2F24, 0.55f to 0xFF151812, 1f to 0xFF060705)),
    Lemon("stories.composer.background.lemon", listOf(0f to 0xFFA6E03A, 0.34f to 0xFF4C7010, 0.7f to 0xFF16200A, 1f to 0xFF0A0D06)),
    Forest("stories.composer.background.forest", listOf(0f to 0xFF1F8A4C, 0.45f to 0xFF0F4A2A, 1f to 0xFF06140C)),
    Dusk("stories.composer.background.dusk", listOf(0f to 0xFFE8653F, 0.42f to 0xFF7A2A5E, 1f to 0xFF160A1C)),
    Ocean("stories.composer.background.ocean", listOf(0f to 0xFF2F8FE6, 0.45f to 0xFF14457F, 1f to 0xFF070F1E)),
}
