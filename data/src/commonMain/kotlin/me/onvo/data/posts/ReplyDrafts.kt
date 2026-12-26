package me.onvo.data.posts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.domain.posts.ReplyDraft

/**
 * Unfinished replies under posts, in memory only. Each belongs to the account that wrote it, and
 * nobody else on this device gets to see it.
 *
 * @param account the id of whoever is signed in.
 */
internal class ReplyDrafts(
    private val account: () -> String?,
) {
    private data class Place(
        val account: String,
        val postId: String,
    )

    private data class Shelf(
        val drafts: Map<Place, ReplyDraft> = emptyMap(),
        /**
         * Sent replies that came back. Their thread may still be on screen and saves its field once
         * more while it closes, which must not replace them.
         */
        val returned: Map<Place, ReplyDraft> = emptyMap(),
    )

    private val shelf = MutableStateFlow(Shelf())

    fun draft(postId: String): ReplyDraft {
        val place = place(postId) ?: return ReplyDraft()
        shelf.update { it.copy(returned = it.returned - place) }
        return shelf.value.drafts[place] ?: ReplyDraft()
    }

    fun keep(
        postId: String,
        draft: ReplyDraft,
    ) {
        // A screen that closes after its account was signed out has nobody to keep this for.
        val place = place(postId) ?: return
        shelf.update { all ->
            val earlier = all.returned[place]
            val kept =
                when {
                    earlier == null -> draft
                    draft.isEmpty -> earlier
                    else -> draft.copy(text = earlier.text + "\n" + draft.text)
                }
            Shelf(if (kept.isEmpty) all.drafts - place else all.drafts + (place to kept), all.returned - place)
        }
    }

    /** A reply that did not go out before the login ended. */
    fun putBack(
        writer: String,
        postId: String,
        text: String,
    ) = shelf.update { all ->
        val place = Place(writer, postId)
        val known = all.drafts[place] ?: ReplyDraft()
        val draft = if (known.isEmpty) known.copy(text = text) else known.copy(text = known.text + "\n" + text)
        Shelf(all.drafts + (place to draft), all.returned + (place to draft))
    }

    private fun place(postId: String): Place? = account()?.let { Place(it, postId) }
}
