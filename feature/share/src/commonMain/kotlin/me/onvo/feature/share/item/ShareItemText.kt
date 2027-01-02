package me.onvo.feature.share.item

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.design.text.tr
import me.onvo.navigation.ShareItem

/** The sentence that goes with the address. */
@Composable
@ReadOnlyComposable
internal fun ShareItem.message(): String = when (kind) {
    ShareItem.Kind.Post -> PostShare.text(question, text, url.orEmpty().length)
    ShareItem.Kind.Profile -> if (isOwn) tr("share.profile.mine") else tr("share.profile.theirs", "name" to author.name)
    ShareItem.Kind.MessageLink -> tr("inbox.link.text")
    ShareItem.Kind.Question -> question.orEmpty()
    ShareItem.Kind.Story -> tr("stories.share.text", "username" to author.username)
}

/** The picture of a story is the story itself. It has no card of its own. */
internal val ShareItem.hasCard: Boolean get() = kind != ShareItem.Kind.Story

/** Without the scheme, as people write it: onvo.me/maya. */
internal fun plainAddress(url: String): String = url.substringAfter("://")
