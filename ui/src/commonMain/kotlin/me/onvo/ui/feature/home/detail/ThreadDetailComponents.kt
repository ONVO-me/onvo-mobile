package me.onvo.ui.feature.home.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.core.time.RelativeTime
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.presentation.feature.home.detail.PendingReply
import me.onvo.presentation.feature.home.detail.ThreadViewerIdentity
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.MediaEmbed
import me.onvo.ui.common.QuotedPostCard
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.feature.home.canRepost
import me.onvo.ui.feature.home.isPublic
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

private val QUESTION_AVATAR_SIZE = 46.dp
private val FOCUSED_AVATAR_SIZE = 46.dp
private val REPLY_AVATAR_SIZE = 34.dp
private val RAIL_WIDTH = 2.dp
private val MAX_INDENT_DEPTH = 5
private val INDENT_STEP = 16.dp

/**
 * Container-less parent question row stacked above [FocusedPost] with a 46dp avatar
 * and a 2dp vertical connector rail leading into the focused answer's avatar.
 */
@Composable
internal fun QuestionBlock(
    question: Post,
    onOpenProfile: (String) -> Unit,
    onOpenThread: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val railColor = OnvoColor.primary.copy(alpha = 0.15f)
    val authorName = question.displayAuthorName(fallback = tr("guest.name"))
    val canOpenProfile = !question.isAnonymous && question.authorUsername.isNotBlank()
    val body = question.content.bodyText()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.lg)
                    .padding(top = OnvoSpacing.md)
                    .drawBehind {
                        val avatarPx = QUESTION_AVATAR_SIZE.toPx()
                        val gapPx = 4.dp.toPx()
                        val railWidthPx = RAIL_WIDTH.toPx()
                        val startY = avatarPx + gapPx
                        if (size.height > startY) {
                            val centerX =
                                if (layoutDirection == LayoutDirection.Rtl) {
                                    size.width - avatarPx / 2f
                                } else {
                                    avatarPx / 2f
                                }
                            drawRect(
                                color = railColor,
                                topLeft = Offset(x = centerX - railWidthPx / 2f, y = startY),
                                size = Size(width = railWidthPx, height = size.height - startY),
                            )
                        }
                    },
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            Avatar(
                url = question.authorAvatarUrl,
                name = authorName,
                size = QUESTION_AVATAR_SIZE,
                isGuest = question.isAnonymous && question.authorAvatarUrl.isNullOrBlank(),
            )
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(bottom = OnvoSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = authorName,
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        if (canOpenProfile) {
                            Modifier.clickable { onOpenProfile(question.authorUsername) }
                        } else {
                            Modifier
                        },
                )
                if (!body.isNullOrBlank()) {
                    Text(
                        text = body,
                        style = OnvoFont.callout.autoDirection(),
                        color = OnvoColor.label,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!question.flagged) {
                    PostMediaSection(
                        content = question.content,
                        maxHeight = 200.dp,
                        onOpenThread = onOpenThread,
                    )
                }
            }
        }
        // Connector rail bridge from the question row down into the focused answer avatar.
        Box(
            modifier =
                Modifier
                    .padding(start = OnvoSpacing.lg + 22.dp)
                    .width(RAIL_WIDTH)
                    .height(12.dp)
                    .background(railColor),
        )
    }
}

/**
 * Full-bleed X-style focused post: 46dp author header, title3 body, quote, media,
 * visibility lock, full localized timestamp, stats (incl. reply count), and evenly
 * distributed action row between hairline dividers.
 */
@Composable
internal fun FocusedPost(
    answer: Post,
    replyCount: Int,
    onOpenProfile: (String) -> Unit,
    onOpenThread: (String, String?) -> Unit,
    onReply: () -> Unit,
    onLike: () -> Unit,
    onBookmark: () -> Unit,
    onRepost: () -> Unit,
    onLikers: () -> Unit,
    onReposters: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalAppLocale.current
    val authorName = answer.displayAuthorName(fallback = tr("guest.name"))
    val profileKey = answer.authorUsername.ifBlank { answer.authorId }
    val body = answer.content.bodyText()
    val repostCount = answer.engagement.repostCount
    val likeCount = answer.engagement.likeCount

    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = OnvoSpacing.lg,
                        end = OnvoSpacing.lg,
                        top = OnvoSpacing.md,
                        bottom = OnvoSpacing.md,
                    ),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = profileKey.isNotBlank()) {
                            onOpenProfile(profileKey)
                        },
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(
                    url = answer.authorAvatarUrl,
                    name = authorName,
                    size = FOCUSED_AVATAR_SIZE,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = authorName,
                            style = OnvoFont.headline,
                            color = OnvoColor.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (answer.authorIsVerified) {
                            CupertinoIcon(
                                iconCode = CupertinoIcons.checkmarkSealFill,
                                size = 14.dp,
                                tint = OnvoColor.verified,
                            )
                        }
                    }
                    if (answer.authorUsername.isNotBlank()) {
                        Text(
                            text = "@${answer.authorUsername}",
                            style = OnvoFont.subheadline,
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!body.isNullOrBlank()) {
                Text(
                    text = body,
                    style = OnvoFont.title3.autoDirection(),
                    color = OnvoColor.label,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            when (val content = answer.content) {
                is PostContent.Repost -> {
                    val quote = content.originalPost
                    QuotedPostCard(
                        authorName = quote.authorFullname?.takeIf { it.isNotBlank() } ?: quote.authorUsername,
                        authorUsername = quote.authorUsername,
                        authorAvatarUrl = quote.authorAvatarUrl,
                        isAnonymous = quote.isAnonymous,
                        body = quote.excerpt,
                        onClick = {
                            val targetPostId = quote.threadId ?: quote.id
                            if (targetPostId.isNotBlank()) {
                                onOpenThread(targetPostId, null)
                            }
                        },
                    )
                }

                else -> {
                    PostMediaSection(
                        content = content,
                        maxHeight = 360.dp,
                        onOpenThread = onOpenThread,
                    )
                }
            }

            if (!answer.isPublic) {
                val visibilityKey =
                    if (answer.visibility == PostVisibility.Followers) {
                        "compose.followers"
                    } else {
                        "compose.private"
                    }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.lock,
                        size = 12.dp,
                        tint = OnvoColor.secondaryLabel,
                    )
                    Text(
                        text = tr(visibilityKey),
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            }

            Text(
                text = RelativeTime.timestamp(instant = answer.createdAt, locale = locale.code),
                style = OnvoFont.footnote,
                color = OnvoColor.secondaryLabel,
            )

            if (replyCount > 0 || repostCount > 0 || likeCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (replyCount > 0) {
                        StatCounter(
                            count = replyCount,
                            label = tr("post.replies"),
                            onClick = null,
                        )
                    }
                    if (repostCount > 0) {
                        StatCounter(
                            count = repostCount,
                            label = tr("post.reposts"),
                            onClick = onReposters,
                        )
                    }
                    if (likeCount > 0) {
                        StatCounter(
                            count = likeCount,
                            label = tr("post.likes"),
                            onClick = onLikers,
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FocusedActionButton(
                iconCode = CupertinoIcons.bubbleLeft,
                active = false,
                activeTint = OnvoColor.secondaryLabel,
                contentDescription = tr("post.reply"),
                onClick = onReply,
            )
            if (answer.canRepost) {
                FocusedActionButton(
                    iconCode = CupertinoIcons.arrow2Squarepath,
                    active = answer.viewerActions.reposted,
                    activeTint = OnvoColor.repostActive,
                    contentDescription = tr("post.repost"),
                    onClick = onRepost,
                )
            }
            FocusedActionButton(
                iconCode = if (answer.viewerActions.liked) CupertinoIcons.heartFill else CupertinoIcons.heart,
                active = answer.viewerActions.liked,
                activeTint = OnvoColor.likeActive,
                contentDescription = tr("post.like"),
                onClick = onLike,
            )
            if (answer.isPublic) {
                FocusedActionButton(
                    iconCode = CupertinoIcons.squareArrowUp,
                    active = false,
                    activeTint = OnvoColor.secondaryLabel,
                    contentDescription = tr("post.share"),
                    onClick = onShare,
                )
            }
            FocusedActionButton(
                iconCode = if (answer.viewerActions.bookmarked) CupertinoIcons.bookmarkFill else CupertinoIcons.bookmark,
                active = answer.viewerActions.bookmarked,
                activeTint = OnvoColor.brand,
                contentDescription = tr("post.bookmark"),
                onClick = onBookmark,
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
    }
}

@Composable
private fun StatCounter(
    count: Int,
    label: String,
    onClick: (() -> Unit)?,
) {
    val primaryColor = OnvoColor.label
    val secondaryColor = OnvoColor.secondaryLabel
    val annotated =
        remember(count, label, primaryColor, secondaryColor) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = primaryColor)) {
                    append("$count ")
                }
                withStyle(SpanStyle(color = secondaryColor)) {
                    append(label)
                }
            }
        }
    Text(
        text = annotated,
        style = OnvoFont.subheadline,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

@Composable
private fun FocusedActionButton(
    iconCode: Int,
    active: Boolean,
    activeTint: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            Modifier
                .size(width = 44.dp, height = 30.dp)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        CupertinoIcon(
            iconCode = iconCode,
            size = 20.dp,
            tint = if (active) activeTint else OnvoColor.secondaryLabel,
            contentDescription = contentDescription,
        )
    }
}

/**
 * Confirmed reply row matching iOS `ReplyRow`: 34dp avatar, indent `min(depth, 5) * 16.dp`,
 * optional Plus `#id` pill for anonymous replies, right-aligned compact relative timestamp,
 * body with BiDi auto-direction, optional media embed (200dp cap), and Reply action.
 */
@Composable
internal fun ReplyRow(
    message: Post,
    depth: Int,
    guestAvatarUrl: String?,
    onOpenProfile: (String) -> Unit,
    onOpenThread: (String, String?) -> Unit,
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalAppLocale.current
    val indent = replyIndent(depth)
    val isGuest = message.isAnonymous || (message.authorUsername.isBlank() && message.authorFullname.isNullOrBlank())
    val guestName = tr("guest.name")
    val authorName = if (isGuest) guestName else message.displayAuthorName(fallback = guestName)
    val avatarUrl = if (isGuest) guestAvatarUrl else message.authorAvatarUrl
    val canOpenProfile = !isGuest && message.authorUsername.isNotBlank()
    val body = message.content.bodyText()
    val revealedHintId = (message.senderHint as? InboxSenderHint.Revealed)?.id?.takeIf { it.isNotBlank() }

    Row(
        modifier = modifier.padding(start = indent),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(
            url = avatarUrl,
            name = authorName,
            size = REPLY_AVATAR_SIZE,
            isGuest = isGuest && guestAvatarUrl.isNullOrBlank(),
            modifier =
                if (canOpenProfile) {
                    Modifier.clickable { onOpenProfile(message.authorUsername) }
                } else {
                    Modifier
                },
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = authorName,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            if (canOpenProfile) {
                                Modifier.clickable { onOpenProfile(message.authorUsername) }
                            } else {
                                Modifier
                            },
                    )
                    if (revealedHintId != null) {
                        val pillText = if (revealedHintId.startsWith("#")) revealedHintId else "#$revealedHintId"
                        Text(
                            text = pillText,
                            style = OnvoFont.caption2.copy(fontWeight = FontWeight.SemiBold),
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .background(OnvoColor.tertiarySystemFill)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (!isGuest && message.authorUsername.isNotBlank()) {
                        Text(
                            text = "@${message.authorUsername}",
                            style = OnvoFont.caption1,
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                Text(
                    text = RelativeTime.short(instant = message.createdAt, locale = locale.code),
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                )
            }
            if (!body.isNullOrBlank()) {
                Text(
                    text = body,
                    style = OnvoFont.subheadline.autoDirection(),
                    color = OnvoColor.label,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            PostMediaSection(
                content = message.content,
                maxHeight = 200.dp,
                onOpenThread = onOpenThread,
            )
            Text(
                text = tr("post.reply"),
                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.secondaryLabel,
                modifier =
                    Modifier
                        .clickable(onClick = onReply)
                        .padding(top = 1.dp),
            )
        }
    }
}

/**
 * Optimistic pending reply row matching iOS `PendingReplyRow`:
 * rendered at `0.45` opacity while sending (or `1.0` opacity with inline error + Retry/Cancel
 * on failure), previewing guest identity when `pending.isAnonymous` is true.
 */
@Composable
internal fun PendingReplyRow(
    pending: PendingReply,
    viewer: ThreadViewerIdentity,
    depth: Int,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val indent = replyIndent(depth)
    val guestName = tr("guest.name")
    val displayName =
        if (pending.isAnonymous) {
            guestName
        } else {
            viewer.displayName?.takeIf { it.isNotBlank() }
                ?: viewer.username?.takeIf { it.isNotBlank() }
                ?: guestName
        }
    val avatarUrl = if (pending.isAnonymous) viewer.guestAvatarUrl else viewer.avatarUrl

    Row(
        modifier =
            modifier
                .padding(start = indent)
                .alpha(if (pending.failed) 1f else 0.45f),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(
            url = avatarUrl,
            name = displayName,
            size = REPLY_AVATAR_SIZE,
            isGuest = pending.isAnonymous && viewer.guestAvatarUrl.isNullOrBlank(),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayName,
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!pending.isAnonymous && !viewer.username.isNullOrBlank()) {
                    Text(
                        text = "@${viewer.username}",
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = pending.body,
                style = OnvoFont.subheadline.autoDirection(),
                color = OnvoColor.label,
                modifier = Modifier.fillMaxWidth(),
            )
            if (pending.failed) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.exclamationmarkCircle,
                            size = 13.dp,
                            tint = OnvoColor.red,
                        )
                        Text(
                            text = tr("reply.failed"),
                            style = OnvoFont.caption1,
                            color = OnvoColor.red,
                        )
                    }
                    Text(
                        text = tr("common.retry"),
                        style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                        modifier = Modifier.clickable(onClick = onRetry),
                    )
                    Text(
                        text = tr("common.cancel"),
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                        modifier = Modifier.clickable(onClick = onCancel),
                    )
                }
            } else {
                Text(
                    text = tr("reply.sending"),
                    style = OnvoFont.caption2,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun PostMediaSection(
    content: PostContent,
    maxHeight: Dp,
    onOpenThread: (String, String?) -> Unit,
) {
    when (content) {
        is PostContent.Text -> Unit
        is PostContent.Media -> {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                content.media.forEach { item ->
                    val type =
                        when (item.kind) {
                            MediaKind.Video -> "video"
                            MediaKind.Image, MediaKind.Gif -> "image"
                        }
                    MediaEmbed(
                        url = item.url,
                        type = type,
                        maxHeight = maxHeight,
                    )
                }
            }
        }

        is PostContent.Music -> {
            MediaEmbed(
                url = null,
                type = "song",
                maxHeight = maxHeight,
                catalogTitle = content.track.title,
                catalogSubtitle = content.track.artist.takeIf { it.isNotBlank() },
                catalogArtworkUrl = content.track.artworkUrl,
            )
        }

        is PostContent.Movie -> {
            MediaEmbed(
                url = null,
                type = "movie",
                maxHeight = maxHeight,
                catalogTitle = content.movie.title,
                catalogSubtitle = content.movie.overview.takeIf { it.isNotBlank() },
                catalogArtworkUrl = content.movie.posterUrl ?: content.movie.backdropUrl,
            )
        }

        is PostContent.Drawing -> {
            MediaEmbed(
                url = content.imageUrl,
                type = "drawing",
                maxHeight = maxHeight,
            )
        }

        is PostContent.Code -> {
            MediaEmbed(
                url = null,
                type = content.language.ifBlank { "code" },
                maxHeight = maxHeight,
            )
        }

        is PostContent.Repost -> {
            val quote = content.originalPost
            QuotedPostCard(
                authorName = quote.authorFullname?.takeIf { it.isNotBlank() } ?: quote.authorUsername,
                authorUsername = quote.authorUsername,
                authorAvatarUrl = quote.authorAvatarUrl,
                isAnonymous = quote.isAnonymous,
                body = quote.excerpt,
                onClick = {
                    val targetPostId = quote.threadId ?: quote.id
                    if (targetPostId.isNotBlank()) {
                        onOpenThread(targetPostId, null)
                    }
                },
            )
        }
    }
}

internal fun Post.displayAuthorName(fallback: String): String =
    authorFullname?.takeIf { it.isNotBlank() }
        ?: authorUsername.takeIf { it.isNotBlank() }
        ?: fallback

private fun PostContent.bodyText(): String? =
    when (this) {
        is PostContent.Text -> text
        is PostContent.Media -> text
        is PostContent.Music -> text
        is PostContent.Drawing -> text
        is PostContent.Code -> text
        is PostContent.Repost -> text
        is PostContent.Movie -> text
    }

private fun replyIndent(depth: Int): Dp = INDENT_STEP * depth.coerceIn(0, MAX_INDENT_DEPTH)
