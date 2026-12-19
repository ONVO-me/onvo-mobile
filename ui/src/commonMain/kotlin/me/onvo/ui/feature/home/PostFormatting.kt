package me.onvo.ui.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostVisibility
import org.koin.compose.getKoin

/** Resolves an optional Koin binding without crashing legacy screenshot tests before final DI wiring. */
@Composable
internal inline fun <reified T : Any> koinOrNull(): T? {
    val koin = getKoin()
    return remember(koin) { koin.getOrNull<T>() }
}

/** Whether this post is publicly visible (shareable & copyable). */
val Post.isPublic: Boolean
    get() = visibility == PostVisibility.Public

/** Whether this post can be reposted or quoted (canonical root + public). */
val Post.canRepost: Boolean
    get() = isRoot && visibility == PostVisibility.Public

/** Display name falling back to [Post.authorUsername] when fullname is absent. */
val Post.displayName: String
    get() = authorFullname?.takeIf { it.isNotBlank() } ?: authorUsername

/** Extracts the plain text body from any [PostContent] variant. */
fun Post.bodyText(): String? = when (val c = content) {
    is PostContent.Text -> c.text
    is PostContent.Media -> c.text
    is PostContent.Music -> c.text
    is PostContent.Drawing -> c.text
    is PostContent.Code -> c.text
    is PostContent.Repost -> c.text
    is PostContent.Movie -> c.text
}?.takeIf { it.isNotBlank() }

/** Formats engagement counts matching Swift `.number.notation(.compactName)`. */
fun formatCompactCount(count: Int): String {
    if (count < 1_000) return count.toString()
    if (count < 1_000_000) return formatCompactUnit(count, 1_000, "K")
    return formatCompactUnit(count, 1_000_000, "M")
}

private fun formatCompactUnit(
    value: Int,
    divisor: Int,
    suffix: String,
): String {
    val tenths = (value * 10L) / divisor
    val whole = tenths / 10L
    val frac = tenths % 10L
    return if (frac == 0L || whole >= 100L) "$whole$suffix" else "$whole.$frac$suffix"
}
