package me.onvo.ui.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.core.time.RelativeTime
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.platform.system.Haptics
import me.onvo.platform.system.InAppBrowser
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.MediaEmbed
import me.onvo.ui.common.QuotedPostCard
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject

private val ActorAvatarSize = 38.dp
private val ConnectorRailWidth = 2.dp
private val ContextPreviewMaxWidth = 360.dp

/**
 * iOS-faithful timeline thread card (`ThreadCard.swift`):
 * - Optional repost banner
 * - Optional Q&A stacked question + answer rows linked by a continuous 2.dp vertical rail
 * - Quoted post card and media/catalog embed
 * - Engagement row with haptics and optimistic like/bookmark/repost callbacks
 * - Kebab menu + long-press native-style preview context menu sharing one [PostActionsState]
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThreadCard(
    post: Post,
    isOwn: Boolean,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    onLike: () -> Unit,
    onBookmark: () -> Unit,
    onRepost: () -> Unit,
    onDeleted: () -> Unit,
    onUpdated: (Post) -> Unit = {},
    onMutedAuthor: (String) -> Unit = {},
    actionsState: PostActionsState? = null,
    modifier: Modifier = Modifier,
    haptics: Haptics = koinInject(),
) {
    val ownState = if (actionsState == null) rememberPostActionsState() else null
    val resolvedActions = actionsState ?: ownState!!
    var showContextPreview by remember { mutableStateOf(false) }

    val targetPostId = post.threadId ?: post.id
    val targetMessageId = if (!post.isRoot) post.id else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnvoRadius.xl))
            .background(OnvoColor.cardFill)
            .combinedClickable(
                onClick = { onOpenThread(targetPostId, targetMessageId) },
                onLongClick = {
                    haptics.medium()
                    showContextPreview = true
                },
            )
            .padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        post.repostedBy?.let { reposter ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.arrow2Squarepath,
                    size = 12.dp,
                    tint = OnvoColor.secondaryLabel,
                    contentDescription = null,
                )
                Text(
                    text = "${tr("post.repost")} · @${reposter.username}",
                    style = OnvoFont.caption1,
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        ThreadPostContent(
            post = post,
            isOwn = isOwn,
            actionsState = resolvedActions,
            showMenu = true,
            onOpenThread = onOpenThread,
            onOpenProfile = onOpenProfile,
        )

        ThreadEngagementRow(
            post = post,
            onReply = { onOpenThread(targetPostId, targetMessageId) },
            onRepost = {
                haptics.light()
                onRepost()
            },
            onLike = {
                haptics.light()
                onLike()
            },
            onShare = { resolvedActions.openShare(post) },
            onBookmark = {
                haptics.selection()
                onBookmark()
            },
        )
    }

    if (showContextPreview) {
        ThreadContextPreviewDialog(
            post = post,
            isOwn = isOwn,
            actionsState = resolvedActions,
            onDismiss = { showContextPreview = false },
            onOpenThread = onOpenThread,
            onOpenProfile = onOpenProfile,
        )
    }

    if (ownState != null) {
        PostActionsHost(
            state = ownState,
            callbacks = PostActionCallbacks(
                onOpenProfile = onOpenProfile,
                onDeleted = { onDeleted() },
                onUpdated = onUpdated,
                onMutedAuthor = onMutedAuthor,
            ),
        )
    }
}

@Composable
internal fun ThreadPostContent(
    post: Post,
    isOwn: Boolean,
    actionsState: PostActionsState,
    showMenu: Boolean,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        val question = post.question
        if (question != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                QuestionRow(
                    question = question,
                    onOpenProfile = onOpenProfile,
                )
                AnswerRow(
                    post = post,
                    isOwn = isOwn,
                    actionsState = actionsState,
                    showMenu = showMenu,
                )
            }
        } else {
            AnswerRow(
                post = post,
                isOwn = isOwn,
                actionsState = actionsState,
                showMenu = showMenu,
            )
        }

        val repostContent = post.content as? PostContent.Repost
        if (repostContent != null) {
            val quote = repostContent.originalPost
            QuotedPostCard(
                authorName = quote.authorFullname?.takeIf { it.isNotBlank() } ?: quote.authorUsername,
                authorUsername = quote.authorUsername,
                authorAvatarUrl = quote.authorAvatarUrl,
                isAnonymous = quote.isAnonymous,
                body = quote.excerpt,
                onClick = {
                    val destPostId = quote.threadId ?: quote.id
                    onOpenThread(destPostId, null)
                },
            )
        }

        PostMediaSection(content = post.content, maxHeight = 360.dp)
    }
}

@Composable
private fun QuestionRow(
    question: Post,
    onOpenProfile: (usernameOrId: String) -> Unit,
) {
    val localeCode = LocalAppLocale.current.code
    val relativeTimestamp = remember(question.createdAt, localeCode) {
        RelativeTime.short(instant = question.createdAt, locale = localeCode)
    }
    val senderName = if (!question.isAnonymous && question.displayName.isNotBlank()) {
        question.displayName
    } else {
        question.authorFullname?.takeIf { it.isNotBlank() } ?: tr("guest.name")
    }
    val isTappableSender = !question.isAnonymous && question.authorUsername.isNotBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Avatar(
                url = question.authorAvatarUrl,
                name = senderName,
                size = ActorAvatarSize,
                isGuest = question.isAnonymous && question.authorAvatarUrl == null,
            )
            Box(
                modifier = Modifier
                    .width(ConnectorRailWidth)
                    .weight(1f)
                    .background(OnvoColor.primary.copy(alpha = 0.12f)),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Text(
                        text = senderName,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (isTappableSender) {
                            Modifier.clickable { onOpenProfile(question.authorUsername) }
                        } else {
                            Modifier
                        },
                    )
                }
                Spacer(modifier = Modifier.width(OnvoSpacing.sm))
                Text(
                    text = relativeTimestamp,
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                )
            }

            question.bodyText()?.let { body ->
                Text(
                    text = body,
                    style = OnvoFont.subheadline.autoDirection(),
                    color = OnvoColor.primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!question.flagged) {
                PostMediaSection(content = question.content, maxHeight = 200.dp)
            }
        }
    }
}

@Composable
private fun AnswerRow(
    post: Post,
    isOwn: Boolean,
    actionsState: PostActionsState,
    showMenu: Boolean,
) {
    val localeCode = LocalAppLocale.current.code
    val relativeTimestamp = remember(post.createdAt, localeCode) {
        RelativeTime.short(instant = post.createdAt, locale = localeCode)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(
            url = post.authorAvatarUrl,
            name = post.displayName,
            size = ActorAvatarSize,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = post.displayName,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (post.authorIsVerified) {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.checkmarkSealFill,
                            size = 14.dp,
                            tint = OnvoColor.verified,
                            contentDescription = null,
                        )
                    }
                    if (post.authorUsername.isNotBlank()) {
                        Text(
                            text = "@${post.authorUsername}",
                            style = OnvoFont.subheadline,
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(OnvoSpacing.sm))

                Text(
                    text = relativeTimestamp,
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                    maxLines = 1,
                    modifier = Modifier.padding(end = if (showMenu) 6.dp else 0.dp),
                )

                if (showMenu) {
                    PostActionMenuButton(
                        post = post,
                        isOwn = isOwn,
                        state = actionsState,
                    )
                }
            }

            if (!post.isPublic) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.lock,
                        size = 12.dp,
                        tint = OnvoColor.secondaryLabel,
                        contentDescription = null,
                    )
                    Text(
                        text = tr(
                            if (post.visibility == PostVisibility.Followers) {
                                "compose.followers"
                            } else {
                                "compose.private"
                            },
                        ),
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            }

            post.bodyText()?.let { body ->
                Text(
                    text = body,
                    style = OnvoFont.subheadline.autoDirection(),
                    color = OnvoColor.primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun PostMediaSection(
    content: PostContent,
    maxHeight: Dp,
    inAppBrowser: InAppBrowser? = koinOrNull(),
) {
    when (content) {
        is PostContent.Media -> {
            val item = content.media.firstOrNull() ?: return
            val wireType = when (item.kind) {
                MediaKind.Image -> "image"
                MediaKind.Video -> "video"
                MediaKind.Gif -> "image"
            }
            MediaEmbed(
                url = item.url,
                type = wireType,
                maxHeight = maxHeight,
                onOpenUrl = { inAppBrowser?.open(it) },
            )
        }
        is PostContent.Drawing -> {
            MediaEmbed(
                url = content.imageUrl,
                type = "draw",
                maxHeight = maxHeight,
                onOpenUrl = { inAppBrowser?.open(it) },
            )
        }
        is PostContent.Music -> {
            val track = content.track
            MediaEmbed(
                url = track.artworkUrl,
                type = "song",
                maxHeight = maxHeight,
                catalogTitle = track.title,
                catalogSubtitle = track.artist,
                catalogArtworkUrl = track.artworkUrl,
                externalUrl = track.trackId.takeIf { it.isNotBlank() }?.let { "https://open.spotify.com/track/$it" },
                onOpenUrl = { inAppBrowser?.open(it) },
            )
        }
        is PostContent.Movie -> {
            val movie = content.movie
            MediaEmbed(
                url = movie.posterUrl ?: movie.backdropUrl,
                type = "movie",
                maxHeight = maxHeight,
                catalogTitle = movie.title,
                catalogSubtitle = movie.overview.takeIf { it.isNotBlank() },
                catalogArtworkUrl = movie.posterUrl ?: movie.backdropUrl,
                onOpenUrl = { inAppBrowser?.open(it) },
            )
        }
        is PostContent.Text,
        is PostContent.Code,
        is PostContent.Repost,
        -> Unit
    }
}

@Composable
private fun ThreadEngagementRow(
    post: Post,
    onReply: () -> Unit,
    onRepost: () -> Unit,
    onLike: () -> Unit,
    onShare: () -> Unit,
    onBookmark: () -> Unit,
) {
    val replyLabel = tr("post.reply")
    val repostLabel = tr("post.repost")
    val likeLabel = tr("post.like")
    val shareLabel = tr("post.share")
    val bookmarkLabel = tr("post.bookmark")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EngagementButton(
            iconCode = CupertinoIcons.bubbleRight,
            count = post.engagement.replyCount,
            active = false,
            activeColor = OnvoColor.brand,
            description = replyLabel,
            onClick = onReply,
        )

        if (post.canRepost) {
            EngagementButton(
                iconCode = CupertinoIcons.arrow2Squarepath,
                count = post.engagement.repostCount,
                active = post.viewerActions.reposted,
                activeColor = OnvoColor.repostActive,
                description = repostLabel,
                onClick = onRepost,
            )
        }

        EngagementButton(
            iconCode = if (post.viewerActions.liked) CupertinoIcons.heartFill else CupertinoIcons.heart,
            count = post.engagement.likeCount,
            active = post.viewerActions.liked,
            activeColor = OnvoColor.likeActive,
            description = likeLabel,
            onClick = onLike,
        )

        Spacer(modifier = Modifier.weight(1f))

        if (post.isPublic) {
            Box(
                modifier = Modifier
                    .semantics {
                        contentDescription = shareLabel
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onShare,
                    ),
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.squareArrowUp,
                    size = 16.dp,
                    tint = OnvoColor.secondaryLabel,
                    contentDescription = null,
                )
            }
        }

        Box(
            modifier = Modifier
                .semantics {
                    contentDescription = bookmarkLabel
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBookmark,
                ),
        ) {
            CupertinoIcon(
                iconCode = if (post.viewerActions.bookmarked) CupertinoIcons.bookmarkFill else CupertinoIcons.bookmark,
                size = 16.dp,
                tint = if (post.viewerActions.bookmarked) OnvoColor.brand else OnvoColor.secondaryLabel,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun EngagementButton(
    iconCode: Int,
    count: Int,
    active: Boolean,
    activeColor: Color,
    description: String,
    onClick: () -> Unit,
) {
    val tint = if (active) activeColor else OnvoColor.secondaryLabel
    Row(
        modifier = Modifier
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CupertinoIcon(
            iconCode = iconCode,
            size = 16.dp,
            tint = tint,
            contentDescription = null,
        )
        if (count > 0) {
            Text(
                text = formatCompactCount(count),
                style = OnvoFont.subheadline,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

/**
 * Long-press context menu with live post preview matching iOS `.contextMenu { postActions } preview: { contextPreview }`.
 * Renders the exact same unified action sections as [PostActionMenuButton].
 */
@Composable
private fun ThreadContextPreviewDialog(
    post: Post,
    isOwn: Boolean,
    actionsState: PostActionsState,
    onDismiss: () -> Unit,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
) {
    val sections = rememberPostMenuSections(post = post, isOwn = isOwn, state = actionsState)
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val scale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "context_preview_scale",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = OnvoSpacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = ContextPreviewMaxWidth)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                // Live post preview card (360pt max width, secondarySystemGroupedBackground, exact iOS parity).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(OnvoRadius.xl))
                        .background(OnvoColor.secondarySystemGroupedBackground)
                        .clickable(onClick = {
                            onDismiss()
                            onOpenThread(post.threadId ?: post.id, if (!post.isRoot) post.id else null)
                        })
                        .padding(OnvoSpacing.lg),
                ) {
                    ThreadPostContent(
                        post = post,
                        isOwn = isOwn,
                        actionsState = actionsState,
                        showMenu = false,
                        onOpenThread = { pid, mid ->
                            onDismiss()
                            onOpenThread(pid, mid)
                        },
                        onOpenProfile = { u ->
                            onDismiss()
                            onOpenProfile(u)
                        },
                    )
                }

                // Unified iOS-style grouped action menu card.
                Column(
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(OnvoRadius.lg))
                        .background(OnvoColor.secondarySystemGroupedBackground),
                ) {
                    sections.forEachIndexed { sectionIndex, group ->
                        if (sectionIndex > 0) {
                            HorizontalDivider(
                                thickness = 6.dp,
                                color = OnvoColor.separator.copy(alpha = 0.4f),
                            )
                        }
                        group.forEachIndexed { index, action ->
                            if (index > 0) {
                                HorizontalDivider(color = OnvoColor.separator)
                            }
                            val tint = if (action.isDestructive) OnvoColor.destructive else OnvoColor.label
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        action.onClick()
                                    }
                                    .padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = action.title,
                                    style = OnvoFont.body,
                                    color = tint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                CupertinoIcon(
                                    iconCode = action.cupertinoIcon,
                                    size = 18.dp,
                                    tint = tint,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
