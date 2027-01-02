package me.onvo.feature.compose.story

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StoryPlaces
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StorySize
import me.onvo.navigation.StoryDraft

@Immutable
data class StoryState(
    val me: Author? = null,
    val isLoading: Boolean = true,
    val kind: SavedStory.Kind = SavedStory.Kind.Photo,
    /** The words of a game or of a story of text. */
    val words: String = "",
    /** Grows when a text changed without the person typing it. */
    val textEdition: Int = 0,
    val game: GameRef? = null,
    /** The live game, for its pictures and to know if it can be played together. */
    val liveGame: Game? = null,
    val roll: StoryRoll = StoryRoll(),
    /** Videos backing photos in the roll, keyed by photo id. */
    val clips: ImmutableMap<String, StoryClipDraft> = persistentMapOf(),
    /** Longest video duration in seconds permitted by the server. */
    val longestClip: Double? = null,
    /** A picked video is currently being inspected and decoded. */
    val isReadingClip: Boolean = false,
    /** Photos that are still being read. */
    val arriving: Int = 0,
    /** The photo on the table, and a tiny copy to lie blurred behind it. */
    val photo: ImageBitmap? = null,
    val behind: ImageBitmap? = null,
    /** The covers on stickers, by their address. */
    val covers: ImmutableMap<String, ImageBitmap> = persistentMapOf(),
    val background: StoryBackground = StoryBackground.Ink,
    /** Of the story of text. A photo has its own. */
    val textDecor: StoryDecor = StoryDecor(),
    val days: Int = 1,
    val places: StoryPlaces = StoryPlaces(live = 0, limit = 1),
    val isPlus: Boolean = false,
    /** The own story that is live now, the last one to end. */
    val live: Story? = null,
    val problem: StoryProblem? = null,
    val isRestored: Boolean = false,
    /** The pictures are drawn. It takes a second or two. */
    val isPreparing: Boolean = false,
    val asksAboutLeaving: Boolean = false,
    val asksAboutReplacing: Boolean = false,
) {
    val clip: StoryClipDraft? get() = roll.selected?.let { clips[it] }

    val hasClip: Boolean get() = clips.isNotEmpty() || isReadingClip

    val clipIsTooLong: Boolean
        get() = clip?.let { c -> longestClip?.let { c.length > it + 0.25 } ?: false } ?: false

    val placement: StoryPlacement
        get() {
            val current = roll.current ?: return StoryPlacement.FILLED
            current.place?.let { return it.toDomain() }
            val bmp = photo ?: return StoryPlacement.FILLED
            val photoSize = StorySize(bmp.width.toDouble(), bmp.height.toDouble())
            if (current.fits) return StoryPlacement.fitted(photoSize, StoryAlignment.CANVAS)
            val part = current.part ?: return StoryPlacement.FILLED
            return StoryPlacement.showing(
                part.left.toDouble(),
                part.top.toDouble(),
                part.width.toDouble(),
                part.height.toDouble(),
                photoSize,
                StoryAlignment.CANVAS,
            )
        }

    val showsWholePhoto: Boolean
        get() {
            val bmp = photo ?: return false
            val fit = StoryPlacement.fitted(StorySize(bmp.width.toDouble(), bmp.height.toDouble()), StoryAlignment.CANVAS)
            return placement.scale <= fit.scale * 1.01
        }

    val decor: StoryDecor get() = if (kind == SavedStory.Kind.Photo) roll.current?.decor ?: StoryDecor() else textDecor

    val caption: String get() = if (kind == SavedStory.Kind.Photo) roll.current?.caption ?: words else words

    /** Units left for the words that are being written. */
    val left: Int
        get() =
            when (kind) {
                SavedStory.Kind.Photo -> roll.current?.left ?: 0
                SavedStory.Kind.Text -> StoryWords.left(words, textDecor.mentions)
                SavedStory.Kind.Game -> StoryWords.left(words)
            }

    /** Nothing was chosen yet: the way in. */
    val isBlank: Boolean
        get() =
            when (kind) {
                SavedStory.Kind.Photo -> roll.isEmpty && arriving == 0 && !isReadingClip
                SavedStory.Kind.Game -> game == null
                SavedStory.Kind.Text -> false
            }

    val canShare: Boolean
        get() =
            !isLoading &&
                !isPreparing &&
                me != null &&
                when (kind) {
                    SavedStory.Kind.Game -> game != null && left >= 0
                    SavedStory.Kind.Photo ->
                        !roll.isEmpty &&
                            arriving == 0 &&
                            !isReadingClip &&
                            !clipIsTooLong &&
                            roll.photos.all { it.left >= 0 }
                    SavedStory.Kind.Text -> (words.isNotBlank() || !textDecor.isEmpty) && left >= 0
                }

    /** How many more photos fit. */
    val room: Int
        get() = (places.free.coerceAtLeast(1) - roll.count - arriving).coerceAtLeast(0)

    /** Sharing has to wait, or something has to go first. */
    val isFull: Boolean get() = places.isFull && !places.replaces
}

sealed interface StoryIntent {
    data class Open(
        val draft: StoryDraft,
    ) : StoryIntent

    data class ChooseKind(
        val kind: SavedStory.Kind,
    ) : StoryIntent

    data class Write(
        val text: String,
    ) : StoryIntent

    /** Files as the phone has them, in the order they were chosen. */
    class AddPhotos(
        val photos: List<suspend () -> ByteArray?>,
    ) : StoryIntent

    data class AddVideo(
        val uri: String,
    ) : StoryIntent

    data class CutClip(
        val start: Double,
        val end: Double,
    ) : StoryIntent

    /** For the place of the photo on the table. */
    class ReplacePhoto(
        val photo: suspend () -> ByteArray?,
    ) : StoryIntent

    data class SelectPhoto(
        val id: String,
    ) : StoryIntent

    data class RemovePhoto(
        val id: String,
    ) : StoryIntent

    data class MovePhoto(
        val id: String,
        val place: Int,
    ) : StoryIntent

    /** Moved and pinched, in shares of the frame. */
    data class Frame(
        val dx: Float,
        val dy: Float,
        val zoom: Float,
        val atX: Float,
        val atY: Float,
    ) : StoryIntent

    data class SetFits(
        val fits: Boolean,
    ) : StoryIntent

    data class SetPlacement(
        val place: StoryPlacement,
    ) : StoryIntent

    data object ToggleWholePhoto : StoryIntent

    /** Changes a sticker, or puts a new one on top. */
    data class PutSticker(
        val sticker: Sticker,
    ) : StoryIntent

    data class RaiseSticker(
        val id: String,
    ) : StoryIntent

    data class RemoveSticker(
        val id: String,
    ) : StoryIntent

    data class SetInk(
        val ink: List<InkLine>,
    ) : StoryIntent

    data class PickGame(
        val ref: GameRef,
    ) : StoryIntent

    data object RemoveGame : StoryIntent

    data class ShareGameAs(
        val kind: GameShareKind,
    ) : StoryIntent

    /** Which picture of the game is on the card. */
    data class UseShot(
        val index: Int,
        val image: String?,
    ) : StoryIntent

    data class ChooseBackground(
        val background: StoryBackground,
    ) : StoryIntent

    data class ChooseDays(
        val days: Int,
    ) : StoryIntent

    data object StartOver : StoryIntent

    /** @param painter draws the finished pictures with the letters of the theme. */
    class Share(
        val painter: StoryPainter,
    ) : StoryIntent

    class ReplaceLive(
        val painter: StoryPainter,
    ) : StoryIntent

    data object KeepLive : StoryIntent

    data object DismissProblem : StoryIntent

    data object Leave : StoryIntent

    data object SaveAndLeave : StoryIntent

    data object DiscardAndLeave : StoryIntent

    data object KeepEditing : StoryIntent

    data object Pause : StoryIntent
}

sealed interface StoryEffect {
    data object Close : StoryEffect

    data object Sent : StoryEffect

    data class Say(
        val key: String,
    ) : StoryEffect
}
