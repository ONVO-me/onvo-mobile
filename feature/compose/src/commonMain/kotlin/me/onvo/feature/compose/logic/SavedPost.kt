package me.onvo.feature.compose.logic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.PostAudience

/** A post that is not published yet, as it lies on this device. */
@Serializable
data class SavedPost(
    val text: String = "",
    @SerialName("audience") val audienceName: String = PostAudience.Public.wire,
    @SerialName("topic") val topicSlug: String? = null,
    val card: SavedCard? = null,
    val quote: SavedQuote? = null,
) {
    constructor(text: String, audience: PostAudience, topic: Category?, card: SavedCard?, quote: SavedQuote? = null) :
        this(text, audience.wire, topic?.slug, card, quote)

    val audience: PostAudience get() = PostAudience.of(audienceName)
    val topic: Category? get() = Category.of(topicSlug)

    /** An audience or a topic alone is no reason to keep a draft. Neither is a post to quote. */
    val isEmpty: Boolean get() = card == null && text.isBlank()

    /** The files that belong to it. */
    val files: Set<String> get() = setOfNotNull((card as? SavedCard.Picture)?.file)
}

/** The one thing a post carries besides its text. */
@Serializable
sealed interface SavedCard {
    @Serializable
    @SerialName("picture")
    data class Picture(
        /** The name of the file beside the draft. */
        val file: String,
        val look: Look = Look.Photo,
        /** Width through height, so that the preview has its size before the picture is read. */
        val ratio: Float = 1f,
        /** Finished uploads are used again after a failure. */
        val upload: SavedUpload? = null,
    ) : SavedCard {
        enum class Look { Photo, Drawing, Gif }
    }

    @Serializable
    @SerialName("game")
    data class Game(
        val game: SavedGame,
    ) : SavedCard

    @Serializable
    @SerialName("catalog")
    data class Catalog(
        val id: String,
        val kind: String,
        val title: String,
        val subtitle: String? = null,
        val picture: String? = null,
    ) : SavedCard {
        constructor(pick: CatalogPick) : this(pick.id, pick.kind.name, pick.title, pick.subtitle, pick.picture)

        val pick: CatalogPick
            get() = CatalogPick(id, title, subtitle, picture, CatalogKind.entries.firstOrNull { it.name == kind } ?: CatalogKind.Movie)
    }
}

@Serializable
data class SavedUpload(
    val id: String,
    val url: String,
    val mime: String,
) {
    constructor(file: UploadedFile) : this(file.id, file.url, file.mime)

    val file: UploadedFile get() = UploadedFile(id, url, mime)
}

/** [GameRef] is what the server sends. This is the same card in a file of ours. */
@Serializable
data class SavedGame(
    val id: String,
    val kind: String,
    val version: Int? = null,
    val room: String? = null,
    val shot: Int = 0,
    val title: String? = null,
    val image: String? = null,
    val creator: String? = null,
    val link: String? = null,
) {
    constructor(ref: GameRef) : this(ref.id, ref.kind.wire, ref.version, ref.room, ref.shot, ref.title, ref.image, ref.creator, ref.link)

    val ref: GameRef get() = GameRef(id, GameShareKind.of(kind), version, room, shot, title, image, creator, link)
}

/** The quoted post, with enough of it to show before the server answers. */
@Serializable
data class SavedQuote(
    /** The message that is quoted. */
    val message: String,
    val post: String,
    val author: String? = null,
    val body: String? = null,
)
