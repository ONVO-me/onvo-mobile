package me.onvo.ui.feature.misc

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.presentation.feature.misc.BookmarksContract
import me.onvo.presentation.feature.misc.BookmarksViewModel
import me.onvo.presentation.feature.misc.FollowersContract
import me.onvo.presentation.feature.misc.FollowersViewModel
import me.onvo.presentation.feature.misc.PostDetailsContract
import me.onvo.presentation.feature.misc.PostDetailsViewModel
import me.onvo.ui.common.ApiFeatures
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.PagesHeader
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.onvoText
import me.onvo.ui.common.threadUrl
import me.onvo.ui.feature.home.FlaggedContentGate
import me.onvo.ui.feature.home.MorePostActionsSheet
import me.onvo.ui.feature.home.PostAudienceSheet
import me.onvo.ui.feature.home.PostContentRender
import me.onvo.ui.feature.home.PostFooter
import me.onvo.ui.feature.home.PostHeader
import me.onvo.ui.feature.home.PostInteractionsSheet
import me.onvo.ui.feature.home.PostReplyExpansion
import me.onvo.ui.feature.home.RepostMenuSheet
import me.onvo.ui.theme.OnvoTheme
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// ─── Post details ────────────────────────────────────────────────────────────

@Composable
fun PostDetailsRoot(
    postId: String?,
    onReplyClicked: (String, String?) -> Unit,
    onBack: () -> Unit = {},
    onAuthorClicked: (String) -> Unit = {},
    onReportClicked: (String) -> Unit = {},
    // RN parity (`PostItem.jsx` `openPostDetails`): tapping a parent or reply opens ITS thread.
    onPostClicked: (String) -> Unit = {},
    currentUserAvatarUrl: String? = null,
    threadId: String? = null,
    onQuotePost: (String) -> Unit = {},
    viewModel: PostDetailsViewModel = koinViewModel(),
    shareSheet: ShareSheet = koinInject(),
    clipboard: Clipboard = koinInject(),
    blocking: BlockingRepository = koinInject(),
    appScope: me.onvo.core.dispatcher.AppCoroutineScope = koinInject(),
) {
    LaunchedEffect(postId, threadId) { viewModel.onIntent(PostDetailsContract.Intent.Load(postId, threadId)) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is PostDetailsContract.Effect.NavigateToReply -> onReplyClicked(effect.postId, effect.threadId)
            is PostDetailsContract.Effect.ShowShareSheet ->
                scope.launch { shareSheet.shareUrl(threadUrl(effect.postId)) }
        }
    }
    var showRootMenu by remember { mutableStateOf(false) }
    var audiencePost by remember { mutableStateOf<Post?>(null) }
    val users = koinInject<UserRepository>()
    val me by users.currentUser.collectAsStateWithLifecycle(initialValue = null)
    // Repost-tap menu + interactions sheet — wired exactly like HomeRoot so the Thread-screen
    // repost opens the RepostMenuSheet bottom sheet (RN `RepostMenu.jsx`) instead of toggling.
    var repostMenuPost by remember { mutableStateOf<Post?>(null) }
    var interactionsPost by remember { mutableStateOf<Post?>(null) }
    var interactionsStartReposts by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(OnvoTheme.colors.background).navigationBarsPadding().imePadding()) {
        // RN parity (`PostDetailScreen.jsx:56`): PagesHeader title "Thread" with a
        // back chevron and an overflow kebab opening the post actions sheet.
        PagesHeader(
            title = onvoText("Thread", "المحادثة"),
            onBack = onBack,
            actions = {
                if (state.thread != null) {
                    IconButton(onClick = { showRootMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = onvoText("More", "المزيد"), tint = OnvoTheme.colors.onSurfaceVariant)
                    }
                }
            },
        )

        if (!state.isLoading && state.thread == null) {
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(onvoText("Couldn't load this conversation.", "تعذّر تحميل المحادثة."))
                androidx.compose.material3.TextButton(onClick = { viewModel.onIntent(PostDetailsContract.Intent.Load(postId, threadId, force = true)) }) { Text(onvoText("Retry", "إعادة المحاولة")) }
            }
        } else if (state.isLoading || state.thread == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val thread = state.thread!!
            var expandedIds by rememberSaveable(thread.root.id, stateSaver = listSaver<Set<String>, String>(
                save = { it.toList() }, restore = { it.toSet() },
            )) { mutableStateOf(emptySet<String>()) }
            val rows = remember(thread, expandedIds) { buildThreadLayout(thread, expandedIds) }
            val rowIndexes = remember(rows) { rows.mapIndexed { index, row -> row.post.id to index }.toMap() }
            val listState = rememberLazyListState()
            var scrollTarget by rememberSaveable(thread.root.id, postId) { mutableStateOf<String?>(null) }
            var revealedRoute by rememberSaveable(thread.root.id, postId) { mutableStateOf(false) }
            var handledPublication by rememberSaveable(thread.root.id) { mutableStateOf<String?>(null) }
            val focusedId = state.focusedPostId ?: thread.root.id
            val focusedPost = rows.firstOrNull { it.post.id == focusedId }?.post ?: thread.root
            // A targeted comment opens only its ancestry. Ordinary thread refreshes never open
            // branches the reader has chosen to hide, and expansion choices survive navigation.
            LaunchedEffect(thread.root.id, postId) {
                if (!revealedRoute) {
                    revealedRoute = true
                    if (postId != null) expandedIds = expandedIds + expansionPath(thread, postId)
                    scrollTarget = postId?.takeIf { id -> thread.replies.any { it.id == id } } ?: thread.root.id
                }
            }
            LaunchedEffect(state.lastPublishedReplyId) {
                val publishedId = state.lastPublishedReplyId
                if (publishedId != null && publishedId != handledPublication) {
                    handledPublication = publishedId
                    expandedIds = expandedIds + expansionPath(thread, publishedId)
                    scrollTarget = publishedId
                }
            }
            LaunchedEffect(scrollTarget, rowIndexes) {
                val target = scrollTarget
                val index = target?.let(rowIndexes::get)
                if (index != null) {
                    listState.scrollToItem(index)
                    if (scrollTarget == target) scrollTarget = null
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                items(rows, key = { it.post.id }, contentType = { if (it.isRoot) "root" else "reply" }) { row ->
                    val post = row.post
                    ThreadPostRow(
                        row = row,
                        // Stable keys preserve the reading position. Animate the complete row,
                        // including the end-of-list adjustment when the final branch closes.
                        // Explicit scroll requests here would reset Compose's item animator.
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(140),
                            placementSpec = tween(220, easing = FastOutSlowInEasing),
                            fadeOutSpec = tween(90),
                        ),
                        focused = post.id == focusedId,
                        onToggleReplies = {
                            expandedIds = if (row.isExpanded) expandedIds - post.id else expandedIds + post.id
                        },
                        showActions = !row.isContext,
                        onQuote = { onQuotePost(post.id) },
                        onPostClick = if (post.id == focusedId || row.isContext) null else ({ onPostClicked(post.id) }),
                        onParentClick = row.parent?.let { parent ->
                            { scope.launch { rowIndexes[parent.id]?.let { listState.animateScrollToItem(it) } }; Unit }
                        },
                        onAuthorClicked = onAuthorClicked,
                        onLike = { viewModel.onIntent(PostDetailsContract.Intent.LikeToggled(post.id)) },
                        onBookmark = { viewModel.onIntent(PostDetailsContract.Intent.BookmarkToggled(post.id)) },
                        onRepost = { repostMenuPost = post },
                        onReply = { viewModel.onIntent(PostDetailsContract.Intent.ReplyClicked(post.id)) },
                        onShare = { viewModel.onIntent(PostDetailsContract.Intent.ShareClicked(post.id)) },
                        onReport = { onReportClicked(post.id) },
                        onCopyLink = { clipboard.copy(post.threadUrl()) },
                    )
                }
            }
            ReplyBar(
                avatarUrl = currentUserAvatarUrl,
                target = focusedPost.takeUnless { it.isRoot },
                onClick = { viewModel.onIntent(PostDetailsContract.Intent.ReplyClicked(focusedPost.id)) },
            )
        }
    }

    if (showRootMenu) {
        state.thread?.let { thread ->
            val root = thread.replies.firstOrNull { it.id == state.focusedPostId } ?: thread.root
            MorePostActionsSheet(
                authorUsername = if (root.isAnonymous) "anon_user" else root.authorUsername,
                onDismiss = { showRootMenu = false },
                onReplyClicked = { viewModel.onIntent(PostDetailsContract.Intent.ReplyClicked(root.id)) },
                onReportClicked = { onReportClicked(root.id) },
                onCopyLinkClicked = if (root.visibility == PostVisibility.Public) ({ clipboard.copy(root.threadUrl()) }) else null,
                onAudienceClicked = if (ApiFeatures.editPostAudience && root.isRoot && root.authorId == me?.user?.id && root.visibility != PostVisibility.Followers) ({ audiencePost = root }) else null,
                // App-scoped so blocking completes even if the user pops the thread; the sheet
                // dismisses immediately so feedback parity with ProfileRoot is a follow-up (D1).
                onBlockClicked = if (root.isAnonymous || root.authorId == me?.user?.id) null else ({ appScope.scope.launch { blocking.block(root.authorId) } }),
            )
        }
    }

    // Repost-tap menu (RN `RepostMenu.jsx`) — identical wiring to HomeRoot.
    repostMenuPost?.let { p ->
        RepostMenuSheet(
            isReposted = p.viewerActions.reposted,
            onRepostToggle = { viewModel.onIntent(PostDetailsContract.Intent.RepostToggled(p.id)) },
            onViewInteractions = {
                interactionsStartReposts = true
                interactionsPost = p
            },
            onReport = { onReportClicked(p.id) },
            onDismiss = { repostMenuPost = null },
            onQuote = if (p.visibility == PostVisibility.Public) ({ onQuotePost(p.id) }) else null,
            canRepost = p.visibility == PostVisibility.Public,
        )
    }
    audiencePost?.let { PostAudienceSheet(it, onDismiss = { audiencePost = null }) }
    // "View interactions" Likes/Reposts sheet (RN `PostsInteraction.jsx`).
    interactionsPost?.let { p ->
        PostInteractionsSheet(
            postId = p.id,
            startOnReposts = interactionsStartReposts,
            onUserClick = onAuthorClicked,
            onDismiss = { interactionsPost = null },
        )
    }
}

/** A measured row draws only the real parent edges; sibling branches never become a chain. */
@Composable
private fun ThreadPostRow(
    row: ThreadLayoutRow,
    focused: Boolean,
    onToggleReplies: () -> Unit,
    showActions: Boolean,
    onQuote: () -> Unit,
    onAuthorClicked: (String) -> Unit,
    onLike: () -> Unit,
    onBookmark: () -> Unit,
    onRepost: () -> Unit,
    onReply: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit,
    onCopyLink: () -> Unit,
    modifier: Modifier = Modifier,
    onPostClick: (() -> Unit)? = null,
    onParentClick: (() -> Unit)? = null,
) {
    val post = row.post
    val spacing = OnvoTheme.spacing
    val branchStep = spacing.huge
    val lineColor = OnvoTheme.colors.onSurfaceVariant.copy(alpha = 0.5f)
    val rowPadding = if (row.isRoot || row.isContext) spacing.md else spacing.sm
    val avatarCenterY = rowPadding + 22.dp
    val nested = row.parent?.isRoot == false && !row.isContext && !row.isRoot
    val unavailableParent = !row.isRoot && !row.isContext && row.parent == null && post.replyToId != null
    val parentName = row.parent?.let {
        if (it.isAnonymous) onvoText("ONVO Guest", "ضيف ONVO") else "\u2066@${it.authorUsername}\u2069"
    }
    val parentContext = when {
        nested -> onvoText("Replying to $parentName", "ردًا على $parentName")
        unavailableParent -> onvoText("Replying to an unavailable comment", "ردًا على تعليق غير متاح")
        else -> null
    }
    // A context row can re-enter the viewport during an end-clamp animation.
    // Paint the row surface so its text is revealed as this row moves away,
    // rather than showing through the moving post for a frame.
    Column(modifier.fillMaxWidth().background(OnvoTheme.colors.background)) {
        Box(
            Modifier.fillMaxWidth()
                .then(if (onPostClick != null) Modifier.clickable(onClick = onPostClick) else Modifier)
                .padding(horizontal = spacing.rowH)
                .drawBehind {
                    // PostHeader anchors its 44dp avatar to the top. The 40dp branch step
                    // leaves 18dp of visible elbow before the child's circle, in either direction.
                    val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                    fun x(depth: Int): Float {
                        val offset = 22.dp.toPx() + branchStep.toPx() * depth
                        return if (layoutDirection == LayoutDirection.Rtl) size.width - offset else offset
                    }
                    val center = avatarCenterY.toPx()
                    val avatarRadius = 22.dp.toPx()
                    val stroke = 1.dp.toPx()
                    val corner = 8.dp.toPx()
                    val incoming = row.branchFromDepth
                    val curved = incoming != null && incoming != row.depth
                    row.connectorAbove.forEach { depth ->
                        val end = when {
                            depth == row.depth -> center - avatarRadius
                            curved && depth == incoming && depth !in row.connectorBelow -> center - corner
                            else -> center
                        }
                        drawLine(lineColor, Offset(x(depth), 0f), Offset(x(depth), end.coerceAtLeast(0f)), stroke, StrokeCap.Round)
                    }
                    row.connectorBelow.forEach { depth ->
                        val start = if (depth == row.depth) center + avatarRadius else center
                        drawLine(lineColor, Offset(x(depth), start), Offset(x(depth), size.height), stroke, StrokeCap.Round)
                    }
                    if (curved) {
                        val parentX = x(incoming!!)
                        val avatarEdge = x(row.depth) - direction * (avatarRadius - 1.dp.toPx())
                        val branch = Path().apply {
                            moveTo(parentX, center - corner)
                            quadraticTo(parentX, center, parentX + direction * corner, center)
                            lineTo(avatarEdge, center)
                        }
                        drawPath(branch, lineColor, style = Stroke(width = stroke, cap = StrokeCap.Round))
                    }
                },
        ) {
            Column(Modifier.fillMaxWidth().padding(start = branchStep * row.depth).padding(vertical = rowPadding)) {
                PostHeader(
                    post = post,
                    onAuthorClick = { onAuthorClicked(post.authorId) },
                    onReportClicked = if (showActions) onReport else null,
                    onCopyLinkClicked = if (showActions && post.visibility == PostVisibility.Public) onCopyLink else null,
                    onQuoteClicked = if (showActions && post.visibility == PostVisibility.Public) onQuote else null,
                    // The context is a compact header subtitle. Parent navigation stays in
                    // the 48dp overflow control, rather than reserving a whole extra text row.
                    onParentClicked = if (nested) onParentClick else null,
                    supportingContent = parentContext?.let { context ->
                        {
                            Text(context, style = OnvoTheme.typography.headerHandle.copy(textDirection = TextDirection.Content),
                                color = OnvoTheme.colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    },
                )
                Column(Modifier.fillMaxWidth().padding(start = if (row.isRoot) 0.dp else 54.dp)) {
                    FlaggedContentGate(post.flagged, post.flaggedReason, contentKey = post.id to post.content) {
                        PostContentRender(post.content, bodyMaxLines = if (row.isRoot || focused) Int.MAX_VALUE else 10, messageId = post.id)
                    }
                    if (showActions) PostFooter(
                        post = post,
                        onLikeToggle = onLike,
                        onBookmarkToggle = onBookmark,
                        onReplyClick = onReply,
                        onRepostClick = onRepost,
                        onShareClick = onShare,
                        showRepost = row.isRoot && post.isRoot && post.visibility == PostVisibility.Public,
                        showShare = row.isRoot && post.isRoot && post.visibility == PostVisibility.Public,
                        spread = row.isRoot,
                        replyExpansion = if (!row.isRoot && !row.isContext && row.directReplyCount > 0)
                            PostReplyExpansion(row.directReplyCount, row.isExpanded, onToggleReplies) else null,
                    )
                }
            }
        }
        if (row.showDivider) HorizontalDivider(color = OnvoTheme.colors.threadBorder)
    }
}

/**
 * Persistent reply bar at the bottom of the thread (RN `PostsDetailsFooter.jsx`):
 * current-user avatar + a rounded "Type your reply" field. Tapping opens the reply
 * composer (anon + media handled there).
 */
@Composable
private fun ReplyBar(
    avatarUrl: String?,
    target: Post? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(OnvoTheme.colors.background)
            .padding(horizontal = OnvoTheme.spacing.md, vertical = OnvoTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoTheme.spacing.sm),
    ) {
        Box(
            Modifier
                .size(35.dp)
                .clip(CircleShape)
                .background(OnvoTheme.colors.surfaceVariant),
        ) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                modifier = Modifier.size(35.dp).clip(CircleShape),
            )
        }
        Box(
            Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(OnvoTheme.colors.surfaceVariant)
                .clickable(onClick = onClick)
                .padding(horizontal = OnvoTheme.spacing.md),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                if (target == null) onvoText("Write a reply…", "اكتب ردًا…")
                else if (target.isAnonymous) onvoText("Reply to ONVO Guest…", "رد على ضيف ONVO…")
                else onvoText("Reply to @${target.authorUsername}…", "رد على \u2066@${target.authorUsername}\u2069…"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = OnvoTheme.colors.onSurfaceMuted,
                style = OnvoTheme.typography.bodyMedium,
            )
        }
        IconButton(onClick = onClick) { Icon(Icons.Filled.AddPhotoAlternate, onvoText("Add photo", "إضافة صورة"), tint = OnvoTheme.colors.onSurfaceVariant) }
        IconButton(onClick = onClick) { Icon(Icons.Filled.Brush, onvoText("Draw", "رسم"), tint = OnvoTheme.colors.onSurfaceVariant) }
    }
}

// ─── Bookmarks ───────────────────────────────────────────────────────────────

@Composable
fun BookmarksRoot(
    onPostClicked: (String) -> Unit,
    viewModel: BookmarksViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is BookmarksContract.Effect.NavigateToPost -> onPostClicked(effect.postId)
        }
    }
    Column(Modifier.fillMaxSize().background(OnvoTheme.colors.background).padding(OnvoTheme.spacing.lg)) {
        Text(
            "Bookmarks",
            style = OnvoTheme.typography.displaySmall,
            color = OnvoTheme.colors.onSurface,
            // M23: mark the screen title as a heading for screen-reader navigation.
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(OnvoTheme.spacing.lg))
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.posts.isEmpty() -> Text("No bookmarks yet", color = OnvoTheme.colors.onSurfaceVariant)
            else ->
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.posts, key = { it.id }) { post ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.onIntent(BookmarksContract.Intent.PostClicked(post.id)) }
                                .padding(OnvoTheme.spacing.md),
                        ) {
                            Text("@${post.authorUsername}", style = OnvoTheme.typography.username, color = OnvoTheme.colors.onSurface)
                            // Render every content type (media/music/movie/drawing), not just text,
                            // via the shared renderer — text-only previously left non-text bookmarks blank.
                            FlaggedContentGate(post.flagged, post.flaggedReason, contentKey = post.id to post.content) {
                                PostContentRender(post.content, messageId = post.id)
                            }
                        }
                    }
                }
        }
    }
}

// ─── Followers / Following ───────────────────────────────────────────────────

/**
 * RN parity: `modals/Followers.jsx` ships Followers/Following swipeable pages,
 * initial page picked from the `isFollowing` route param. Each tab change (tap or
 * swipe) refetches the corresponding list via [FollowersContract.Intent.TabChanged].
 */
@Composable
fun FollowersRoot(
    userId: String,
    showFollowing: Boolean,
    onProfileClicked: (String) -> Unit,
    onBack: () -> Unit = {},
    viewModel: FollowersViewModel = koinViewModel(),
    userRepository: me.onvo.domain.repository.UserRepository = koinInject(),
) {
    val signedIn by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(userId, showFollowing) {
        viewModel.onIntent(FollowersContract.Intent.Load(userId, showFollowing))
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is FollowersContract.Effect.NavigateToProfile -> onProfileClicked(effect.userId)
        }
    }

    val pagerState = rememberPagerState(initialPage = if (showFollowing) 1 else 0) { 2 }
    val scope = rememberCoroutineScope()

    // Swipe-/tap-driven tab change -> dispatch intent so the VM fetches the right list.
    // M6: `drop(1)` skips the initial page emission so we don't re-dispatch a fetch for
    // the tab `Load` already loaded. This is timing-independent — keying a LaunchedEffect
    // on `currentPage` raced the `Load` effect (both fired on first composition).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .drop(1)
            .collect { page ->
                viewModel.onIntent(FollowersContract.Intent.TabChanged(page == 1))
            }
    }

    Column(Modifier.fillMaxSize().background(OnvoTheme.colors.background)) {
        // Top bar with a back chevron (RN PagesHeader) — the screen previously had only the TabRow,
        // leaving no way back. Title follows the active tab.
        PagesHeader(
            title = if (pagerState.currentPage == 1) "Following" else "Followers",
            onBack = onBack,
        )
        // RN parity: a simple full-width 2-tab strip with a WHITE active indicator (the Material
        // TabRow defaults its indicator to the accent/primary). Mirrors the other custom tab strips.
        Row(Modifier.fillMaxWidth().background(OnvoTheme.colors.background)) {
            listOf("Followers", "Following").forEachIndexed { idx, label ->
                val isActive = pagerState.currentPage == idx
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        .padding(vertical = OnvoTheme.spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        label,
                        style = OnvoTheme.typography.labelLarge,
                        color = if (isActive) OnvoTheme.colors.onSurface else OnvoTheme.colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(OnvoTheme.spacing.xs))
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(2.dp)
                            .background(if (isActive) OnvoTheme.colors.onSurface else Color.Transparent),
                    )
                }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val isFollowingPage = page == 1
            // Only render the currently-active list (the VM holds the single list)
            // to avoid both pages painting stale data during transitions.
            val showSpinner = state.isLoading && state.showingFollowing == isFollowingPage
            val users = if (state.showingFollowing == isFollowingPage) state.users else persistentListOfNoUsers
            when {
                showSpinner ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                users.isEmpty() ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No users", color = OnvoTheme.colors.onSurfaceVariant)
                    }
                else -> {
                    // Infinite-scroll: paginate when near the tail. Only the ACTIVE tab triggers
                    // (the VM holds the single active list); offset advances by 30 per page.
                    // Uses a snapshotFlow collector (not derivedState+keyed-LaunchedEffect) because this
                    // lives inside a HorizontalPager page, where recomposition-timed triggers are flaky;
                    // snapshotFlow observes the LazyColumn layout directly in a page-lifetime coroutine.
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState, isFollowingPage) {
                        snapshotFlow {
                            val info = listState.layoutInfo
                            val total = info.totalItemsCount
                            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                            total > 0 && last >= total - 3
                        }.distinctUntilChanged().collect { nearTail ->
                            if (nearTail &&
                                state.hasMore &&
                                !state.isLoadingMore &&
                                !state.isLoading &&
                                state.showingFollowing == isFollowingPage
                            ) {
                                viewModel.onIntent(FollowersContract.Intent.LoadMore)
                            }
                        }
                    }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        // Shared row renders the AVATAR (AsyncImage), name, @handle + verified badge.
                        // The old inline row drew an empty colored Box for the avatar — hence blank images.
                        items(users, key = { it.id }) { user ->
                            UserRow(
                                user = user,
                                onClick = { viewModel.onIntent(FollowersContract.Intent.UserClicked(user.id)) },
                                trailing = if (isFollowingPage || userId != signedIn?.user?.id) null else ({
                                    me.onvo.ui.feature.notifications.RemoveFollower(user, userRepository) {
                                        viewModel.onIntent(FollowersContract.Intent.Load(userId, false))
                                    }
                                }),
                            )
                        }
                        if (state.isLoadingMore && state.showingFollowing == isFollowingPage) {
                            item(key = "__followers_append_loader__") {
                                Box(
                                    Modifier.fillMaxWidth().padding(OnvoTheme.spacing.md),
                                    contentAlignment = Alignment.Center,
                                ) { CircularProgressIndicator(color = OnvoTheme.colors.onSurface) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val persistentListOfNoUsers = kotlinx.collections.immutable.persistentListOf<me.onvo.domain.feature.profile.User>()

