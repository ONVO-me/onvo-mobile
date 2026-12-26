package me.onvo.domain.build

import me.onvo.domain.games.GameLimits

/** One picture of a listing while it is edited. */
data class Artwork(
    /** Only for the screen. */
    val key: String,
    val source: Source,
    /** The upload that is finished. A second attempt to save does not send the picture again. */
    val fileId: String? = null,
) {
    sealed interface Source {
        /** Part of the saved listing, by its address. */
        data class Saved(
            val url: String,
        ) : Source

        /** Chosen on this phone. */
        data class Picked(
            val file: String,
        ) : Source
    }

    val url: String? get() = (source as? Source.Saved)?.url
}

/** The pictures of a saved listing, ready to be edited. */
fun artworkOf(saved: List<String>): List<Artwork> =
    saved.mapIndexed { index, url -> Artwork("$index:$url", Artwork.Source.Saved(url)) }

/** The same pictures in the same order. */
fun List<Artwork>.isSame(saved: List<String>): Boolean = size == saved.size && map { it.url } == saved

/**
 * The order for the server. Saved pictures go by their place in the listing it has now. Null while
 * a picture is not uploaded, or when the listing no longer has it.
 */
fun List<Artwork>.gallery(saved: List<String>): List<GameImage>? {
    // Two equal pictures are possible, and every place can be named once.
    val free = saved.indices.toMutableSet()
    return map { art ->
        when (val source = art.source) {
            is Artwork.Source.Picked -> GameImage.Uploaded(art.fileId ?: return null)
            is Artwork.Source.Saved -> {
                val index = saved.indices.firstOrNull { it in free && saved[it] == source.url } ?: return null
                free -= index
                GameImage.Existing(index)
            }
        }
    }
}

/**
 * These edits on top of newer pictures. An order that was not touched takes theirs. Otherwise
 * pictures that are gone there go here too, and new ones of theirs join at the end.
 */
fun List<Artwork>.moved(
    from: List<String>,
    to: List<String>,
): List<Artwork> {
    if (isSame(from)) return artworkOf(to)
    val kept = filter { it.url == null || it.url in to }
    val known = kept.mapTo(HashSet()) { it.key }
    val theirs = artworkOf(to).filter { it.url !in from }.map { if (it.key in known) it.copy(key = it.key + "+") else it }
    return (kept + theirs).take(GameLimits.images)
}
