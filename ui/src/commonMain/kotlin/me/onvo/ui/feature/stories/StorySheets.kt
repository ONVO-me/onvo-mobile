package me.onvo.ui.feature.stories

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.time.RelativeTime
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryViewer
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.StoryComment
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.repository.StoryPerson
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Haptics
import me.onvo.platform.system.ImagePicker
import me.onvo.presentation.feature.stories.PendingStoryComment
import me.onvo.presentation.feature.stories.StoryCommentRenderItem
import me.onvo.presentation.feature.stories.flattenStoryComments
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.CropAspect
import me.onvo.ui.common.ImageCropper
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.UserRow
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.skeleton
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.media.imageViewerDialogProperties
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass
import org.koin.compose.koinInject

private const val MAX_STORY_COMMENT_CHARS = 1000
private const val MAX_STORY_CAPTION_CHARS_SHEET = 300

/**
 * Story comments sheet (`StoryCommentsSheet` parity) — nested anonymous replies, guest identity
 * toggle, optimistic pending rows with Retry/Cancel, and full localization (fixes iOS bug #25).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryCommentsSheet(
    storyId: String,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    storyDiscussion: StoryDiscussion = koinInject(),
    userRepository: UserRepository = koinInject(),
    statusRepository: StatusRepository = koinInject(),
    haptics: Haptics = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState()
    val scope = rememberCoroutineScope()
    val locale = LocalAppLocale.current
    val focusRequester = remember { FocusRequester() }

    val currentUser by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val appStatus by statusRepository.status.collectAsStateWithLifecycle()
    val guestAvatarUrl = appStatus?.guestAvatarUrl

    var comments by remember(storyId) { mutableStateOf<List<StoryComment>>(emptyList()) }
    var loading by remember(storyId) { mutableStateOf(true) }
    var draft by remember(storyId) { mutableStateOf("") }
    var replyingTo by remember(storyId) { mutableStateOf<StoryComment?>(null) }
    var pending by remember(storyId) { mutableStateOf<List<PendingStoryComment>>(emptyList()) }
    var sending by remember(storyId) { mutableStateOf(false) }
    var commentAnon by remember(storyId) { mutableStateOf(false) }
    var nextPendingSeq by remember(storyId) { mutableIntStateOf(0) }

    LaunchedEffect(storyId) {
        loading = true
        withContext(dispatchers.io) { storyDiscussion.comments(storyId) }
            .onSuccess { comments = it }
            .onFailure { ToastCenter.error(trNow("toast.networkError")) }
        loading = false
    }

    suspend fun deliver(pendingId: String) {
        val target = pending.firstOrNull { it.id == pendingId } ?: return
        pending = pending.map { if (it.id == pendingId) it.copy(failed = false) else it }
        val result = withContext(dispatchers.io) {
            storyDiscussion.comment(
                storyId = storyId,
                body = target.body,
                parent = target.parentId,
                anonymous = target.isAnonymous,
            )
        }
        result.onSuccess {
            pending = pending.filterNot { it.id == pendingId }
            withContext(dispatchers.io) { storyDiscussion.comments(storyId) }
                .onSuccess { comments = it }
        }.onFailure {
            pending = pending.map { if (it.id == pendingId) it.copy(failed = true) else it }
        }
    }

    fun send() {
        val body = draft.trim()
        if (body.isEmpty() || sending) return
        if (body.length > MAX_STORY_COMMENT_CHARS) {
            ToastCenter.error(trNow("stories.commentTooLong"))
            return
        }
        nextPendingSeq += 1
        val item = PendingStoryComment(
            id = "pending-$nextPendingSeq",
            body = body,
            parentId = replyingTo?.id,
            isAnonymous = commentAnon,
        )
        draft = ""
        replyingTo = null
        pending = pending + item
        sending = true
        scope.launch {
            deliver(item.id)
            sending = false
        }
    }

    val renderItems = remember(comments, pending) { flattenStoryComments(comments, pending) }
    val meName = currentUser?.user?.let { it.fullName.ifBlank { it.username } }.orEmpty()
    val meAvatar = currentUser?.user?.avatarUrl

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 640.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            SheetHeaderBar(
                title = tr("stories.comments"),
                trailingText = tr("common.done"),
                onTrailing = onDismiss,
            )
            HorizontalDivider(color = OnvoColor.separator)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    loading -> {
                        AdaptiveCircularProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = OnvoSpacing.lg),
                            color = OnvoColor.brand,
                        )
                    }

                    renderItems.isEmpty() -> {
                        SheetEmptyState(
                            iconCode = CupertinoIcons.textBubble,
                            label = tr("stories.noComments"),
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                horizontal = OnvoSpacing.md,
                                vertical = OnvoSpacing.md,
                            ),
                            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
                        ) {
                            items(items = renderItems, key = { it.key }) { item ->
                                when (item) {
                                    is StoryCommentRenderItem.Confirmed -> {
                                        StoryCommentRow(
                                            comment = item.comment,
                                            visualDepth = item.visualDepth,
                                            guestAvatarUrl = guestAvatarUrl,
                                            localeCode = locale.code,
                                            onOpenProfile = onOpenProfile,
                                            onReply = {
                                                replyingTo = item.comment
                                                runCatching { focusRequester.requestFocus() }
                                            },
                                            onToggleLike = {
                                                scope.launch {
                                                    withContext(dispatchers.io) {
                                                        storyDiscussion.likeComment(
                                                            id = item.comment.id,
                                                            like = !item.comment.liked,
                                                        )
                                                    }.onSuccess {
                                                        withContext(dispatchers.io) {
                                                            storyDiscussion.comments(storyId)
                                                        }.onSuccess { comments = it }
                                                    }.onFailure {
                                                        ToastCenter.error(trNow("toast.networkError"))
                                                    }
                                                }
                                            },
                                        )
                                    }

                                    is StoryCommentRenderItem.Pending -> {
                                        PendingStoryCommentRow(
                                            item = item.pending,
                                            visualDepth = item.visualDepth,
                                            meName = meName,
                                            meAvatarUrl = meAvatar,
                                            guestAvatarUrl = guestAvatarUrl,
                                            onRetry = { scope.launch { deliver(item.pending.id) } },
                                            onCancel = { pending = pending.filterNot { it.id == item.pending.id } },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = OnvoColor.separator)

            // Pinned composer with replying-to chip and guest/named identity toggle.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val activeParent = replyingTo
                if (activeParent != null) {
                    val replyTargetName = activeParent.author
                        ?.let { it.name.ifBlank { it.username } }
                        ?.takeIf(String::isNotBlank)
                        ?: tr("guest.name")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = tr("stories.replyingTo", "name" to replyTargetName),
                            style = OnvoFont.caption1,
                            color = OnvoColor.secondaryLabel,
                        )
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clickable(role = Role.Button, onClick = { replyingTo = null }),
                            contentAlignment = Alignment.Center,
                        ) {
                            CupertinoIcon(
                                iconCode = CupertinoIcons.xmarkCircleFill,
                                size = 16.dp,
                                tint = OnvoColor.secondaryLabel,
                                contentDescription = tr("common.cancel"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    StoryIdentityToggle(
                        isAnonymous = commentAnon,
                        avatarUrl = meAvatar,
                        guestAvatarUrl = guestAvatarUrl,
                        name = meName,
                        size = 34.dp,
                        onToggle = {
                            haptics.light()
                            commentAnon = !commentAnon
                        },
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(OnvoColor.secondarySystemBackground)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = tr(if (commentAnon) "stories.addCommentAnon" else "stories.addComment"),
                                style = OnvoFont.subheadline,
                                color = OnvoColor.placeholderText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(MAX_STORY_COMMENT_CHARS + 1) },
                            textStyle = OnvoFont.subheadline.autoDirection().copy(color = OnvoColor.label),
                            cursorBrush = SolidColor(OnvoColor.brand),
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                    }

                    val canSend = draft.isNotBlank() && !sending && draft.length <= MAX_STORY_COMMENT_CHARS
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .alpha(if (canSend) 1f else 0.45f)
                            .clip(CircleShape)
                            .onvoGlass(variant = GlassVariant.Tinted(OnvoColor.brand), shape = CircleShape)
                            .clickable(enabled = canSend, role = Role.Button, onClick = ::send),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sending) {
                            AdaptiveCircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                            )
                        } else {
                            CupertinoIcon(
                                iconCode = CupertinoIcons.arrowUp,
                                size = 15.dp,
                                tint = Color.White,
                                contentDescription = tr("stories.send"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryCommentRow(
    comment: StoryComment,
    visualDepth: Int,
    guestAvatarUrl: String?,
    localeCode: String,
    onOpenProfile: (String) -> Unit,
    onReply: () -> Unit,
    onToggleLike: () -> Unit,
) {
    val isAnon = comment.author == null
    val author = comment.author
    val canOpen = !isAnon && (author?.username?.isNotBlank() == true || author?.id?.isNotBlank() == true)
    val displayName = if (isAnon) {
        tr("guest.name")
    } else {
        author?.name?.ifBlank { author.username }.orEmpty().ifBlank { tr("guest.name") }
    }
    val profileTarget = author?.username?.ifBlank { author.id }.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (visualDepth * 22).dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Box(
            modifier = if (canOpen) {
                Modifier.clickable(role = Role.Button) { onOpenProfile(profileTarget) }
            } else {
                Modifier
            },
        ) {
            Avatar(
                url = if (isAnon) guestAvatarUrl else author?.avatar,
                name = displayName,
                size = 32.dp,
                isGuest = isAnon && guestAvatarUrl == null,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayName,
                    style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (canOpen) {
                        Modifier.clickable(role = Role.Button) { onOpenProfile(profileTarget) }
                    } else {
                        Modifier
                    },
                )
                val timeLabel = comment.createdAt?.let { RelativeTime.short(iso = it, locale = localeCode) }.orEmpty()
                if (timeLabel.isNotBlank()) {
                    Text(
                        text = timeLabel,
                        style = OnvoFont.caption2,
                        color = OnvoColor.secondaryLabel,
                    )
                }
            }

            Text(
                text = comment.body,
                style = OnvoFont.subheadline.autoDirection(),
                color = OnvoColor.label,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = tr("stories.reply"),
                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.secondaryLabel,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onReply)
                    .padding(vertical = 2.dp),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onToggleLike)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            CupertinoIcon(
                iconCode = if (comment.liked) CupertinoIcons.heartFill else CupertinoIcons.heart,
                size = 15.dp,
                tint = if (comment.liked) OnvoColor.likeActive else OnvoColor.secondaryLabel,
                contentDescription = tr("stories.like"),
            )
            if (comment.likes > 0) {
                Text(
                    text = comment.likes.toString(),
                    style = OnvoFont.caption2,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun PendingStoryCommentRow(
    item: PendingStoryComment,
    visualDepth: Int,
    meName: String,
    meAvatarUrl: String?,
    guestAvatarUrl: String?,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val displayName = if (item.isAnonymous) tr("guest.name") else meName.ifBlank { tr("stories.your") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (visualDepth * 22).dp)
            .alpha(if (item.failed) 1f else 0.45f),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Avatar(
            url = if (item.isAnonymous) guestAvatarUrl else meAvatarUrl,
            name = displayName,
            size = 32.dp,
            isGuest = item.isAnonymous && guestAvatarUrl == null,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = displayName,
                style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
            )
            Text(
                text = item.body,
                style = OnvoFont.subheadline.autoDirection(),
                color = OnvoColor.label,
                modifier = Modifier.fillMaxWidth(),
            )
            if (item.failed) {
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
                            tint = OnvoColor.destructive,
                            contentDescription = null,
                        )
                        Text(
                            text = tr("reply.failed"),
                            style = OnvoFont.caption1,
                            color = OnvoColor.destructive,
                        )
                    }
                    Text(
                        text = tr("common.retry"),
                        style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onRetry),
                    )
                    Text(
                        text = tr("common.cancel"),
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onCancel),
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

/**
 * Story viewers sheet (own story only) — skeleton rows while loading, localized empty state,
 * heart indicator for viewers who liked, and profile navigation for registered viewers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewersSheet(
    storyId: String,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    storiesRepository: StoriesRepository = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState()
    val locale = LocalAppLocale.current
    var viewers by remember(storyId) { mutableStateOf<List<StoryViewer>>(emptyList()) }
    var loading by remember(storyId) { mutableStateOf(true) }

    LaunchedEffect(storyId) {
        loading = true
        withContext(dispatchers.io) {
            storiesRepository.fetchStoryViews(storyId, PageCursor.FirstPage)
        }.onSuccess { page ->
            viewers = page.viewers
        }.onFailure {
            ToastCenter.error(trNow("toast.networkError"))
        }
        loading = false
    }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .navigationBarsPadding(),
        ) {
            SheetHeaderBar(
                title = tr("stories.viewers"),
                trailingText = tr("common.done"),
                onTrailing = onDismiss,
            )
            HorizontalDivider(color = OnvoColor.separator)

            when {
                loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        repeat(6) { ViewerSkeletonRow() }
                    }
                }

                viewers.isEmpty() -> {
                    SheetEmptyState(
                        iconCode = CupertinoIcons.eye,
                        label = tr("stories.noViewers"),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = OnvoSpacing.xs),
                    ) {
                        items(items = viewers, key = { "${it.id}-${it.time}" }) { viewer ->
                            val canOpen = !viewer.isAnonymous &&
                                (viewer.username.isNotBlank() || viewer.id.isNotBlank())
                            val displayName = if (viewer.isAnonymous) {
                                tr("guest.name")
                            } else {
                                viewer.fullname.ifBlank { viewer.username.ifBlank { tr("guest.name") } }
                            }
                            val timeLabel = viewer.time?.let { raw ->
                                RelativeTime.short(iso = raw, locale = locale.code).ifEmpty { raw }
                            }.orEmpty()

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (canOpen) {
                                            Modifier.clickable(role = Role.Button) {
                                                onOpenProfile(viewer.username.ifBlank { viewer.id })
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                            ) {
                                Avatar(
                                    url = viewer.avatarUrl,
                                    name = displayName,
                                    size = 38.dp,
                                    isGuest = viewer.isAnonymous,
                                )
                                Text(
                                    text = displayName,
                                    style = OnvoFont.subheadline,
                                    color = OnvoColor.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (viewer.isLiked) {
                                    CupertinoIcon(
                                        iconCode = CupertinoIcons.heartFill,
                                        size = 14.dp,
                                        tint = OnvoColor.likeActive,
                                        contentDescription = null,
                                    )
                                }
                                if (timeLabel.isNotBlank()) {
                                    Text(
                                        text = timeLabel,
                                        style = OnvoFont.caption2,
                                        color = OnvoColor.secondaryLabel,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Story likers sheet (opened from own story's 3-dot menu -> Likes).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryLikersSheet(
    storyId: String,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    storyDiscussion: StoryDiscussion = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState()
    var likers by remember(storyId) { mutableStateOf<List<StoryPerson>>(emptyList()) }
    var loading by remember(storyId) { mutableStateOf(true) }

    LaunchedEffect(storyId) {
        loading = true
        withContext(dispatchers.io) { storyDiscussion.likers(storyId) }
            .onSuccess { likers = it }
            .onFailure { ToastCenter.error(trNow("toast.networkError")) }
        loading = false
    }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 300.dp, max = 560.dp)
                .navigationBarsPadding(),
        ) {
            SheetHeaderBar(
                title = tr("stories.likes"),
                trailingText = tr("common.done"),
                onTrailing = onDismiss,
            )
            HorizontalDivider(color = OnvoColor.separator)

            when {
                loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        repeat(6) { ViewerSkeletonRow() }
                    }
                }

                likers.isEmpty() -> {
                    SheetEmptyState(
                        iconCode = CupertinoIcons.heart,
                        label = tr("stories.noLikes"),
                    )
                }

                else -> {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(items = likers, key = { it.id }) { person ->
                            UserRow(
                                avatarUrl = person.avatar,
                                displayName = person.name.ifBlank { person.username },
                                username = person.username,
                                onClick = { onOpenProfile(person.username.ifBlank { person.id }) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Create a story sheet (`AddStorySheet` parity) — required 9:16 cropped image, optional caption
 * (capped at 300 chars matching API `CreateBody`), and fully localized strings (fixes iOS bug #25).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddStorySheet(
    onDismiss: () -> Unit,
    onCreated: (Story) -> Unit = {},
    storiesRepository: StoriesRepository = koinInject(),
    imagePicker: ImagePicker = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = true)
    var posting by remember { mutableStateOf(false) }

    AdaptiveBottomSheet(
        onDismissRequest = { if (!posting) onDismiss() },
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemBackground,
    ) {
        AddStoryContent(
            onDismiss = onDismiss,
            onCreated = onCreated,
            onPostingChange = { posting = it },
            storiesRepository = storiesRepository,
            imagePicker = imagePicker,
            dispatchers = dispatchers,
        )
    }
}

/**
 * Core story-creation body shared by [AddStorySheet] (modal sheet from [StoriesRow]) and
 * [AddStoryRoot] (full-screen navigation route).
 */
@Composable
internal fun AddStoryContent(
    onDismiss: () -> Unit,
    onCreated: (Story) -> Unit = {},
    onPostingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    storiesRepository: StoriesRepository = koinInject(),
    imagePicker: ImagePicker = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    val scope = rememberCoroutineScope()

    var croppedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var cropCandidate by remember { mutableStateOf<ImageBitmap?>(null) }
    var caption by remember { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }

    val canPost = croppedBitmap != null && !posting && caption.length <= MAX_STORY_CAPTION_CHARS_SHEET

    fun pickPhoto() {
        if (posting) return
        scope.launch {
            val pickedPath = imagePicker.pickFromGallery() ?: return@launch
            val decoded = decodeStoryImageBitmap(pickedPath)
            if (decoded == null) {
                ToastCenter.error(trNow("stories.imageReadError"))
            } else {
                cropCandidate = decoded
            }
        }
    }

    fun publish() {
        val bitmap = croppedBitmap
        if (bitmap == null) {
            ToastCenter.error(trNow("stories.imageReadError"))
            return
        }
        if (caption.length > MAX_STORY_CAPTION_CHARS_SHEET) {
            ToastCenter.error(trNow("stories.captionTooLong"))
            return
        }
        posting = true
        onPostingChange(true)
        scope.launch {
            val tempPath = writeCroppedStoryJpeg(bitmap)
            if (tempPath == null) {
                posting = false
                onPostingChange(false)
                ToastCenter.error(trNow("stories.imageReadError"))
                return@launch
            }
            val trimmedCaption = caption.trim().ifEmpty { null }
            val result = withContext(dispatchers.io) {
                storiesRepository.createStory(imageLocalPath = tempPath, caption = trimmedCaption)
            }
            posting = false
            onPostingChange(false)
            result.onSuccess { created ->
                ToastCenter.success(trNow("stories.added"))
                onCreated(created)
            }.onFailure {
                ToastCenter.error(trNow("toast.networkError"))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(OnvoColor.systemBackground)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Navigation header: Cancel | New story | Post/Posting…
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                enabled = !posting,
            ) {
                Text(
                    text = tr("replyModal.cancel"),
                    style = OnvoFont.body,
                    color = OnvoColor.secondaryLabel,
                )
            }
            Text(
                text = tr("stories.newTitle"),
                style = OnvoFont.headline,
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = ::publish,
                enabled = canPost,
            ) {
                Text(
                    text = tr(if (posting) "compose.posting" else "compose.publish"),
                    style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                    color = if (canPost) OnvoColor.brand else OnvoColor.tertiaryLabel,
                )
            }
        }
        HorizontalDivider(color = OnvoColor.separator)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            // Required 9:16 photo picker / cropped preview box (360dp tall, radius xl).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(OnvoRadius.xl))
                    .background(OnvoColor.secondarySystemBackground)
                    .clickable(enabled = !posting, role = Role.Button, onClick = ::pickPhoto),
                contentAlignment = Alignment.Center,
            ) {
                val preview = croppedBitmap
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    ) {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.photo,
                            size = 40.dp,
                            tint = OnvoColor.secondaryLabel,
                            contentDescription = null,
                        )
                        Text(
                            text = tr("stories.pick"),
                            style = OnvoFont.subheadline,
                            color = OnvoColor.secondaryLabel,
                        )
                    }
                }
            }

            // Optional caption field (1..3 lines, auto BiDi, 300-char limit).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.md))
                    .background(OnvoColor.secondarySystemBackground)
                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
            ) {
                if (caption.isEmpty()) {
                    Text(
                        text = tr("stories.captionOptional"),
                        style = OnvoFont.subheadline,
                        color = OnvoColor.placeholderText,
                    )
                }
                BasicTextField(
                    value = caption,
                    onValueChange = { caption = it.take(MAX_STORY_CAPTION_CHARS_SHEET + 1) },
                    enabled = !posting,
                    textStyle = OnvoFont.subheadline.autoDirection().copy(color = OnvoColor.label),
                    cursorBrush = SolidColor(OnvoColor.brand),
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (caption.length >= MAX_STORY_CAPTION_CHARS_SHEET - 50) {
                Text(
                    text = "${caption.length}/$MAX_STORY_CAPTION_CHARS_SHEET",
                    style = OnvoFont.caption2,
                    color = if (caption.length > MAX_STORY_CAPTION_CHARS_SHEET) {
                        OnvoColor.destructive
                    } else {
                        OnvoColor.secondaryLabel
                    },
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }

    // Full-screen 9:16 image cropper when a photo is chosen from gallery.
    val candidate = cropCandidate
    if (candidate != null) {
        Dialog(
            onDismissRequest = { cropCandidate = null },
            properties = imageViewerDialogProperties(),
        ) {
            ImageCropper(
                image = candidate,
                aspect = CropAspect.Story9x16,
                targetWidth = 1080,
                onCrop = { cropped ->
                    croppedBitmap = cropped
                    cropCandidate = null
                },
                onCancel = { cropCandidate = null },
            )
        }
    }
}

@Composable
private fun SheetHeaderBar(
    title: String,
    trailingText: String,
    onTrailing: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
    ) {
        Text(
            text = title,
            style = OnvoFont.headline,
            color = OnvoColor.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center),
        )
        TextButton(
            onClick = onTrailing,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Text(
                text = trailingText,
                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.brand,
            )
        }
    }
}

@Composable
private fun SheetEmptyState(
    iconCode: Int,
    label: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = OnvoSpacing.xxl, horizontal = OnvoSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        CupertinoIcon(
            iconCode = iconCode,
            size = 34.dp,
            tint = OnvoColor.tertiaryLabel,
            contentDescription = null,
        )
        Text(
            text = label,
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ViewerSkeletonRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .skeleton(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(OnvoColor.tertiarySystemFill),
        )
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(11.dp)
                .clip(CircleShape)
                .background(OnvoColor.tertiarySystemFill),
        )
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(9.dp)
                .clip(CircleShape)
                .background(OnvoColor.tertiarySystemFill),
        )
    }
}

/**
 * Identity switcher avatar matching iOS `IdentityAvatarButton` (crossfade + spring scale
 * 0.7<->1.0, brand swap badge mirrored in RTL).
 */
@Composable
private fun StoryIdentityToggle(
    isAnonymous: Boolean,
    avatarUrl: String?,
    guestAvatarUrl: String?,
    name: String,
    size: Dp,
    onToggle: () -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val anonAlpha by animateFloatAsState(
        targetValue = if (isAnonymous) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 385f),
        label = "storyAnonAlpha",
    )
    val anonScale by animateFloatAsState(
        targetValue = if (isAnonymous) 1f else 0.7f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 385f),
        label = "storyAnonScale",
    )
    val namedScale by animateFloatAsState(
        targetValue = if (isAnonymous) 0.7f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 385f),
        label = "storyNamedScale",
    )
    val badgeOffsetX = if (layoutDirection == LayoutDirection.Rtl) (-3).dp else 3.dp
    val switchDesc = tr("compose.switchIdentity")

    Box(
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = switchDesc }
            .clickable(role = Role.Button, onClick = onToggle),
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = 1f - anonAlpha
                scaleX = namedScale
                scaleY = namedScale
            },
        ) {
            Avatar(
                url = avatarUrl,
                name = name.ifBlank { tr("compose.named") },
                size = size,
            )
        }
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = anonAlpha
                scaleX = anonScale
                scaleY = anonScale
            },
        ) {
            Avatar(
                url = guestAvatarUrl,
                name = tr("guest.name"),
                size = size,
                isGuest = guestAvatarUrl == null,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = badgeOffsetX, y = 2.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(OnvoColor.brand, CircleShape)
                .border(1.5.dp, OnvoColor.systemBackground, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.arrowRightArrowLeft,
                size = 8.dp,
                tint = Color.White,
                contentDescription = null,
            )
        }
    }
}
