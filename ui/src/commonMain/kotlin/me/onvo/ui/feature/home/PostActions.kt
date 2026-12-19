package me.onvo.ui.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.dropdown.AdaptiveDropDownSection
import io.github.nativra.ui.uikit.UIKitImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.StatusRepository
import me.onvo.platform.system.Clipboard
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.threadUrl
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.compose.EditMessageSheet
import me.onvo.ui.feature.compose.QuoteComposer
import me.onvo.ui.feature.share.ShareSheet
import me.onvo.ui.feature.share.ShareSheetKind
import me.onvo.ui.feature.social.PeopleListSheet
import me.onvo.ui.feature.social.PeopleListTab
import me.onvo.ui.feature.social.ReportSheet
import me.onvo.ui.theme.OnvoColor
import org.koin.compose.koinInject

/** Request payload for opening [PeopleListSheet] on a specific post and tab. */
data class PostInteractionsRequest(
    val post: Post,
    val initialTab: PeopleListTab = PeopleListTab.Likes,
)

/**
 * Shared post-action coordinator used by BOTH [ThreadCard] (kebab + long-press preview)
 * and `ThreadDetailRoot` (toolbar + focused-post buttons) so the two menus never drift
 * (fixes iOS bug #23).
 */
@Stable
class PostActionsState {
    var reportPost: Post? by mutableStateOf(null)
    var sharePost: Post? by mutableStateOf(null)
    var quotePost: Post? by mutableStateOf(null)
    var editPost: Post? by mutableStateOf(null)
    var interactionsRequest: PostInteractionsRequest? by mutableStateOf(null)
    var confirmDeletePost: Post? by mutableStateOf(null)
    var confirmBlockPost: Post? by mutableStateOf(null)

    fun openShare(post: Post) {
        sharePost = post
    }

    fun openQuote(post: Post) {
        quotePost = post
    }

    fun openEdit(post: Post) {
        editPost = post
    }

    fun openReport(post: Post) {
        reportPost = post
    }

    fun openInteractions(
        post: Post,
        initialTab: PeopleListTab = PeopleListTab.Likes,
    ) {
        interactionsRequest = PostInteractionsRequest(post = post, initialTab = initialTab)
    }

    fun requestDelete(post: Post) {
        confirmDeletePost = post
    }

    fun requestBlock(post: Post) {
        confirmBlockPost = post
    }
}

/** Callbacks notified when a sheet or confirmation action mutates or navigates from a post. */
data class PostActionCallbacks(
    val onOpenProfile: (String) -> Unit = {},
    val onDeleted: (postId: String) -> Unit = {},
    val onUpdated: (Post) -> Unit = {},
    val onQuoted: (Post) -> Unit = {},
    val onMutedAuthor: (authorId: String) -> Unit = {},
    val onOpenPremium: () -> Unit = {},
)

@Composable
fun rememberPostActionsState(): PostActionsState = remember { PostActionsState() }

internal data class PostMenuAction(
    val title: String,
    val cupertinoIcon: Int,
    val sfSymbol: String,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Single source of truth for post menu sections (primary actions + destructive/ownership actions).
 * Consumed by [PostActionMenuButton] and [ThreadCard]'s long-press context preview.
 */
@Composable
internal fun rememberPostMenuSections(
    post: Post,
    isOwn: Boolean,
    state: PostActionsState,
    clipboard: Clipboard = koinInject(),
): List<List<PostMenuAction>> {
    val quoteLabel = tr("postMenu.quote")
    val interactionsLabel = tr("postMenu.viewInteractions")
    val shareLabel = tr("share.title")
    val copyLinkLabel = tr("postMenu.copyLink")
    val editLabel = tr("postMenu.edit")
    val deleteLabel = tr("postMenu.delete")
    val blockLabel = tr("postMenu.block", "username" to post.authorUsername)
    val reportLabel = tr("postMenu.report")

    val primary = buildList {
        if (post.canRepost) {
            add(
                PostMenuAction(
                    title = quoteLabel,
                    cupertinoIcon = CupertinoIcons.quoteBubble,
                    sfSymbol = "quote.bubble",
                    onClick = { state.openQuote(post) },
                ),
            )
        }
        add(
            PostMenuAction(
                title = interactionsLabel,
                cupertinoIcon = CupertinoIcons.person2,
                sfSymbol = "person.2",
                onClick = { state.openInteractions(post, PeopleListTab.Likes) },
            ),
        )
        if (post.isPublic) {
            add(
                PostMenuAction(
                    title = shareLabel,
                    cupertinoIcon = CupertinoIcons.squareArrowUp,
                    sfSymbol = "square.and.arrow.up",
                    onClick = { state.openShare(post) },
                ),
            )
            add(
                PostMenuAction(
                    title = copyLinkLabel,
                    cupertinoIcon = CupertinoIcons.link,
                    sfSymbol = "link",
                    onClick = {
                        clipboard.copy(threadUrl(post.threadId ?: post.id))
                        ToastCenter.success(trNow("postMenu.linkCopied"))
                    },
                ),
            )
        }
    }

    val secondary = if (isOwn) {
        listOf(
            PostMenuAction(
                title = editLabel,
                cupertinoIcon = CupertinoIcons.pencil,
                sfSymbol = "pencil",
                onClick = { state.openEdit(post) },
            ),
            PostMenuAction(
                title = deleteLabel,
                cupertinoIcon = CupertinoIcons.trash,
                sfSymbol = "trash",
                isDestructive = true,
                onClick = { state.requestDelete(post) },
            ),
        )
    } else {
        listOf(
            PostMenuAction(
                title = blockLabel,
                cupertinoIcon = CupertinoIcons.handRaised,
                sfSymbol = "hand.raised",
                onClick = { state.requestBlock(post) },
            ),
            PostMenuAction(
                title = reportLabel,
                cupertinoIcon = CupertinoIcons.flag,
                sfSymbol = "flag",
                isDestructive = true,
                onClick = { state.openReport(post) },
            ),
        )
    }

    return listOf(primary, secondary)
}

/**
 * Unified kebab button (`⋯`) powered by Nativra [AdaptiveDropDown] (native UIKit `UIMenu` on
 * iOS 17.4+, Material3 menu elsewhere). Reused by both [ThreadCard] and `ThreadDetailRoot`.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun PostActionMenuButton(
    post: Post,
    isOwn: Boolean,
    state: PostActionsState,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val sections = rememberPostMenuSections(post = post, isOwn = isOwn, state = state)
    val menuDescription = tr("post.menu")

    val iosSections = remember(sections) {
        sections.map { group ->
            AdaptiveDropDownSection(
                items = group.map { action ->
                    AdaptiveDropDownItem(
                        title = action.title,
                        iosIcon = UIKitImage.SystemName(action.sfSymbol),
                        isDestructive = action.isDestructive,
                        onClick = {
                            expanded = false
                            action.onClick()
                        },
                    )
                },
            )
        }
    }

    Box(modifier = modifier) {
        // Match iOS ThreadCard optical alignment: 2.dp trailing nudge lines `⋯` directly over bookmark.
        Box(
            modifier = Modifier
                .semantics {
                    contentDescription = menuDescription
                    role = Role.Button
                }
                .clickable(onClick = { expanded = true })
                .padding(end = 2.dp),
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.ellipsis,
                size = 16.dp,
                tint = OnvoColor.secondaryLabel,
                contentDescription = null,
            )
        }

        AdaptiveDropDown(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            iosItems = emptyList(),
            iosSections = iosSections,
        ) {
            sections.forEachIndexed { sectionIndex, group ->
                if (sectionIndex > 0) {
                    HorizontalDivider(color = OnvoColor.separator)
                }
                group.forEach { action ->
                    val tint = if (action.isDestructive) OnvoColor.destructive else OnvoColor.label
                    DropdownMenuItem(
                        text = { Text(text = action.title, color = tint) },
                        leadingIcon = {
                            CupertinoIcon(
                                iconCode = action.cupertinoIcon,
                                size = 18.dp,
                                tint = tint,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            expanded = false
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}

/**
 * Mounts all post-action sheets and native confirmation dialogs once per screen/feed host.
 * Confirms before BOTH delete and mute/block (fixes iOS bug #23) and propagates edit/quote/delete/mute
 * updates back through [callbacks].
 */
@Composable
fun PostActionsHost(
    state: PostActionsState,
    callbacks: PostActionCallbacks,
    feedRepository: FeedRepository = koinInject(),
    blockingRepository: BlockingRepository = koinInject(),
    interactions: PostInteractionStore = koinInject(),
    statusRepository: StatusRepository? = koinOrNull(),
) {
    val scope = rememberCoroutineScope()
    val statusFlow = remember(statusRepository) { statusRepository?.status ?: MutableStateFlow<AppStatus?>(null) }
    val status by statusFlow.collectAsStateWithLifecycle()

    state.reportPost?.let { target ->
        ReportSheet(
            target = ReportTarget.Message,
            targetId = target.id,
            onDismiss = { state.reportPost = null },
        )
    }

    state.sharePost?.let { post ->
        val shareText = post.question?.bodyText() ?: post.bodyText().orEmpty()
        ShareSheet(
            url = threadUrl(post.threadId ?: post.id),
            onDismiss = { state.sharePost = null },
            kind = ShareSheetKind.Post,
            text = shareText,
            avatarUrl = post.authorAvatarUrl,
            displayName = post.displayName,
            username = post.authorUsername,
            verified = post.authorIsVerified,
            bodyText = post.bodyText(),
            question = post.question?.bodyText(),
            guestAvatarUrl = status?.guestAvatarUrl,
            plusActive = status?.user?.plusActive == true,
            onOpenPremium = {
                state.sharePost = null
                callbacks.onOpenPremium()
            },
        )
    }

    state.quotePost?.let { post ->
        QuoteComposer(
            post = post,
            onDismiss = { state.quotePost = null },
            onQuoted = { quoted ->
                state.quotePost = null
                interactions.publish(quoted)
                callbacks.onQuoted(quoted)
            },
        )
    }

    state.editPost?.let { post ->
        EditMessageSheet(
            post = post,
            onDismiss = { state.editPost = null },
            onSaved = { edited ->
                state.editPost = null
                interactions.seed(listOf(edited), interactions.sessionVersion)
                callbacks.onUpdated(edited)
            },
        )
    }

    state.interactionsRequest?.let { req ->
        PeopleListSheet(
            messageId = req.post.id,
            initialTab = req.initialTab,
            onDismiss = { state.interactionsRequest = null },
            onOpenProfile = { userId ->
                state.interactionsRequest = null
                callbacks.onOpenProfile(userId)
            },
            likeCount = req.post.engagement.likeCount,
            repostCount = req.post.engagement.repostCount,
        )
    }

    state.confirmDeletePost?.let { post ->
        AdaptiveAlertDialog(
            onConfirm = {
                state.confirmDeletePost = null
                scope.launch {
                    when (feedRepository.deletePost(post.id)) {
                        is AppResult.Success -> {
                            callbacks.onDeleted(post.id)
                            ToastCenter.success(trNow("postMenu.deleted"))
                        }
                        is AppResult.Failure -> ToastCenter.error(trNow("toast.networkError"))
                    }
                }
            },
            onDismiss = { state.confirmDeletePost = null },
            confirmText = tr("confirm.delete"),
            dismissText = tr("confirm.cancel"),
            title = tr("confirm.deletePostTitle"),
            text = tr("confirm.deletePostBody"),
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }

    // Confirm before mute/block (fixes iOS bug #23 where block muted silently with no confirmation).
    state.confirmBlockPost?.let { post ->
        AdaptiveAlertDialog(
            onConfirm = {
                state.confirmBlockPost = null
                scope.launch {
                    when (blockingRepository.block(post.authorId)) {
                        is AppResult.Success -> {
                            interactions.removeAuthor(post.authorId)
                            callbacks.onMutedAuthor(post.authorId)
                            ToastCenter.success(trNow("postMenu.blocked", "username" to post.authorUsername))
                        }
                        is AppResult.Failure -> ToastCenter.error(trNow("toast.networkError"))
                    }
                }
            },
            onDismiss = { state.confirmBlockPost = null },
            confirmText = tr("confirm.block"),
            dismissText = tr("confirm.cancel"),
            title = tr("confirm.blockTitle", "username" to post.authorUsername),
            text = tr("confirm.blockBody"),
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}
