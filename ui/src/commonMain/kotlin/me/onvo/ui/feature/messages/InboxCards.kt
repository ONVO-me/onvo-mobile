@file:OptIn(io.github.nativra.ui.ExperimentalNativraUiApi::class)

package me.onvo.ui.feature.messages

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.dropdown.AdaptiveDropDownSection
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.time.Clock
import me.onvo.core.time.RelativeTime
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.MediaEmbed
import me.onvo.ui.common.VerifiedBadge
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

/**
 * Received question card mirroring iOS `InboxView.cardContent(_:)`.
 */
@Composable
internal fun ReceivedQuestionCard(
    question: Conversation,
    guestAvatarUrl: String?,
    isArchived: Boolean,
    isFocusMode: Boolean,
    isBlocked: Boolean,
    canBlock: Boolean,
    isHarmRevealed: Boolean,
    onRevealHarm: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onReply: () -> Unit,
    onSenderInfo: () -> Unit,
    onToggleBlock: () -> Unit,
    onArchiveToggle: () -> Unit,
    onReport: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profileUsername = remember(question.isAnonymous, question.otherUserId, question.otherUsername) {
        if (!question.isAnonymous && question.otherUserId != "guest" && question.otherUsername.isNotBlank()) {
            question.otherUsername
        } else {
            null
        }
    }
    val revealedId = (question.senderHint as? InboxSenderHint.Revealed)?.id?.takeIf { it.isNotBlank() }
    val locale = LocalAppLocale.current
    val relative = remember(question.updatedAt, locale) {
        RelativeTime.short(
            instant = question.updatedAt,
            now = Clock.System.now(),
            locale = locale.code,
        )
    }
    val senderName = question.otherFullName.ifBlank {
        if (question.isAnonymous) tr("guest.name") else question.otherUsername
    }
    val avatarUrl = if (question.isAnonymous) (question.otherAvatarUrl ?: guestAvatarUrl) else question.otherAvatarUrl
    var menuExpanded by remember(question.id) { mutableStateOf(false) }

    val opaqueCardFill = OnvoColor.cardFill.compositeOver(OnvoColor.systemGroupedBackground)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnvoRadius.lg))
            .background(opaqueCardFill)
            .alpha(if (isBlocked) 0.6f else 1f)
            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        // Header: 38dp avatar + name/verified/blocked/time + handle (@username or #revealedId).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            val avatarModifier = if (profileUsername != null) {
                Modifier.clickable { onOpenProfile(profileUsername) }
            } else {
                Modifier
            }
            Box(modifier = avatarModifier) {
                Avatar(
                    url = avatarUrl,
                    name = senderName,
                    size = 38.dp,
                    isGuest = question.isAnonymous && avatarUrl == null,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = senderName,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold).autoDirection(),
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .then(
                                if (profileUsername != null) Modifier.clickable { onOpenProfile(profileUsername) }
                                else Modifier,
                            ),
                    )
                    if (!question.isAnonymous && question.otherIsVerified) {
                        VerifiedBadge(size = 15.dp, decorative = true)
                    }
                    if (isBlocked) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(OnvoColor.tertiarySystemFill)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Block,
                                contentDescription = null,
                                tint = OnvoColor.secondaryLabel,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = tr("inbox.blocked"),
                                style = OnvoFont.caption2.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoColor.secondaryLabel,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = relative,
                        style = OnvoFont.caption1,
                        color = OnvoColor.secondaryLabel,
                        maxLines = 1,
                    )
                }

                when {
                    profileUsername != null -> {
                        Text(
                            text = "@$profileUsername",
                            style = OnvoFont.subheadline,
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onOpenProfile(profileUsername) },
                        )
                    }
                    question.isAnonymous && revealedId != null -> {
                        Text(
                            text = if (revealedId.startsWith("#")) revealedId else "#$revealedId",
                            style = OnvoFont.subheadline,
                            color = OnvoColor.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Body with harm blur gating.
        val body = question.lastMessage?.text?.takeIf { it.isNotBlank() }
        val hideHarmful = question.flagged && !isHarmRevealed
        if (body != null) {
            AnimatedContent(targetState = hideHarmful, label = "harmBlur") { blurred ->
                if (blurred) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(OnvoRadius.md))
                            .background(OnvoColor.orange.copy(alpha = 0.08f))
                            .padding(OnvoSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    ) {
                        Text(
                            text = body,
                            style = OnvoFont.body.autoDirection(),
                            color = OnvoColor.label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .blur(9.dp)
                                .semantics { invisibleToUser() },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = OnvoColor.orange,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = harmLabel(question.flaggedReason),
                                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoColor.orange,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = tr("harm.view"),
                                style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoColor.brand,
                                modifier = Modifier.clickable(onClick = onRevealHarm),
                            )
                        }
                    }
                } else {
                    Text(
                        text = body,
                        style = OnvoFont.body.autoDirection(),
                        color = OnvoColor.label,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Media / catalog embed (suppressed while harmful content is blurred).
        if (!hideHarmful) {
            QuestionAttachment(question = question)
        }

        // Action row: Reply (bordered brand) + Who asked / Details + trailing menu.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            FilledTonalButton(
                onClick = onReply,
                shape = RoundedCornerShape(OnvoRadius.md),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = OnvoColor.brand.copy(alpha = 0.14f),
                    contentColor = OnvoColor.brand,
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = tr("inbox.reply"),
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                )
            }

            val hintLabel = if (question.senderHint is InboxSenderHint.Revealed) {
                tr("inbox.senderInfo.view")
            } else {
                tr("inbox.senderInfo.title")
            }
            TextButton(
                onClick = onSenderInfo,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = hintLabel,
                    style = OnvoFont.subheadline,
                    color = OnvoColor.secondaryLabel,
                )
            }

            Spacer(Modifier.weight(1f))

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreHoriz,
                        contentDescription = tr("inbox.more"),
                        tint = OnvoColor.secondaryLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
                QuestionContextMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    isArchived = isArchived,
                    isFocusMode = isFocusMode,
                    isBlocked = isBlocked,
                    canBlock = canBlock,
                    onReply = onReply,
                    onSenderInfo = onSenderInfo,
                    onToggleBlock = onToggleBlock,
                    onArchiveToggle = onArchiveToggle,
                    onReport = onReport,
                    onRequestDelete = onRequestDelete,
                )
            }
        }
    }
}

@Composable
private fun QuestionAttachment(question: Conversation) {
    val snippet = question.lastMessage ?: return
    val content = snippet.content
    when (content) {
        is PostContent.Media -> {
            val first = content.media.firstOrNull() ?: return
            MediaEmbed(
                url = first.url,
                type = first.kind.name.lowercase(),
                maxHeight = 200.dp,
            )
        }
        is PostContent.Drawing -> {
            MediaEmbed(
                url = content.imageUrl,
                type = "image",
                maxHeight = 200.dp,
            )
        }
        is PostContent.Music -> {
            MediaEmbed(
                url = content.track.artworkUrl,
                type = "song",
                maxHeight = 200.dp,
                catalogTitle = content.track.title,
                catalogSubtitle = content.track.artist,
                catalogArtworkUrl = content.track.artworkUrl,
            )
        }
        is PostContent.Movie -> {
            MediaEmbed(
                url = content.movie.posterUrl ?: content.movie.backdropUrl,
                type = "movie",
                maxHeight = 200.dp,
                catalogTitle = content.movie.title,
                catalogSubtitle = content.movie.type,
                catalogArtworkUrl = content.movie.posterUrl ?: content.movie.backdropUrl,
            )
        }
        else -> {
            snippet.mediaUrl?.takeIf { it.isNotBlank() }?.let { url ->
                MediaEmbed(
                    url = url,
                    type = "image",
                    maxHeight = 200.dp,
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.QuestionContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    isArchived: Boolean,
    isFocusMode: Boolean,
    isBlocked: Boolean,
    canBlock: Boolean,
    onReply: () -> Unit,
    onSenderInfo: () -> Unit,
    onToggleBlock: () -> Unit,
    onArchiveToggle: () -> Unit,
    onReport: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val replyLabel = tr("inbox.reply")
    val senderInfoLabel = tr("inbox.senderInfo.title")
    val blockLabel = if (isBlocked) tr("inbox.unblock") else tr("inbox.block")
    val archiveLabel = if (isArchived) tr("inbox.unarchive") else tr("inbox.archive")
    val reportLabel = tr("inbox.report")
    val deleteLabel = tr("inbox.delete")

    val primaryItems = buildList {
        add(
            AdaptiveDropDownItem(
                title = replyLabel,
                iosIcon = UIKitImage.SystemName("arrowshape.turn.up.left"),
                onClick = { onDismiss(); onReply() },
            ),
        )
        add(
            AdaptiveDropDownItem(
                title = senderInfoLabel,
                iosIcon = UIKitImage.SystemName("eye"),
                onClick = { onDismiss(); onSenderInfo() },
            ),
        )
        if (canBlock) {
            add(
                AdaptiveDropDownItem(
                    title = blockLabel,
                    iosIcon = UIKitImage.SystemName(if (isBlocked) "hand.raised.slash" else "hand.raised"),
                    onClick = { onDismiss(); onToggleBlock() },
                ),
            )
        }
        if (!isFocusMode) {
            add(
                AdaptiveDropDownItem(
                    title = archiveLabel,
                    iosIcon = UIKitImage.SystemName(if (isArchived) "tray.and.arrow.up" else "archivebox"),
                    onClick = { onDismiss(); onArchiveToggle() },
                ),
            )
        }
    }
    val destructiveItems = listOf(
        AdaptiveDropDownItem(
            title = reportLabel,
            iosIcon = UIKitImage.SystemName("flag"),
            isDestructive = true,
            onClick = { onDismiss(); onReport() },
        ),
        AdaptiveDropDownItem(
            title = deleteLabel,
            iosIcon = UIKitImage.SystemName("trash"),
            isDestructive = true,
            onClick = { onDismiss(); onRequestDelete() },
        ),
    )

    AdaptiveDropDown(
        expanded = expanded,
        onDismissRequest = onDismiss,
        iosItems = emptyList(),
        iosSections = listOf(
            AdaptiveDropDownSection(items = primaryItems),
            AdaptiveDropDownSection(items = destructiveItems),
        ),
    ) {
        DropdownMenuItem(
            text = { Text(replyLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null, tint = OnvoColor.label) },
            onClick = { onDismiss(); onReply() },
        )
        DropdownMenuItem(
            text = { Text(senderInfoLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
            leadingIcon = { Icon(Icons.Outlined.Visibility, null, tint = OnvoColor.label) },
            onClick = { onDismiss(); onSenderInfo() },
        )
        if (canBlock) {
            DropdownMenuItem(
                text = { Text(blockLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
                leadingIcon = { Icon(Icons.Filled.Block, null, tint = OnvoColor.label) },
                onClick = { onDismiss(); onToggleBlock() },
            )
        }
        if (!isFocusMode) {
            DropdownMenuItem(
                text = { Text(archiveLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
                leadingIcon = {
                    Icon(
                        if (isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        null,
                        tint = OnvoColor.label,
                    )
                },
                onClick = { onDismiss(); onArchiveToggle() },
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
        DropdownMenuItem(
            text = { Text(reportLabel, style = OnvoFont.subheadline, color = OnvoColor.destructive) },
            leadingIcon = { Icon(Icons.Outlined.Flag, null, tint = OnvoColor.destructive) },
            onClick = { onDismiss(); onReport() },
        )
        DropdownMenuItem(
            text = { Text(deleteLabel, style = OnvoFont.subheadline, color = OnvoColor.destructive) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = OnvoColor.destructive) },
            onClick = { onDismiss(); onRequestDelete() },
        )
    }
}

/**
 * Sent question row mirroring iOS `InboxView.sentRow(_:)`.
 * Answered rows open the published thread; unanswered rows expose Plus-gated unsend and read receipts.
 */
@Composable
internal fun SentQuestionCard(
    message: Conversation,
    plusActive: Boolean,
    onOpenThread: (postId: String) -> Unit,
    onUnsend: () -> Unit,
    onOpenPremium: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val answeredPostId = message.sentPostId?.takeIf { it.isNotBlank() }
    val recipientName = message.otherFullName.ifBlank {
        message.otherUsername.ifBlank { tr("inbox.someone") }
    }
    var unsendMenuExpanded by remember(message.id) { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnvoRadius.lg))
            .background(OnvoColor.cardFill)
            .then(
                if (answeredPostId != null) Modifier.clickable { onOpenThread(answeredPostId) }
                else Modifier,
            )
            .padding(horizontal = OnvoSpacing.lg, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            url = message.otherAvatarUrl,
            name = recipientName,
            size = 44.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = recipientName,
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold).autoDirection(),
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            message.lastMessage?.text?.takeIf { it.isNotBlank() }?.let { body ->
                Text(
                    text = body,
                    style = OnvoFont.subheadline.autoDirection(),
                    color = OnvoColor.secondaryLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SentStatusBadge(
                message = message,
                plusActive = plusActive,
                onOpenPremium = onOpenPremium,
            )
        }

        if (answeredPostId == null) {
            val unsendLabel = tr("sent.unsend")
            val unlockLabel = tr("sent.bannerCta")
            Box {
                IconButton(
                    onClick = { unsendMenuExpanded = true },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(OnvoColor.destructive.copy(alpha = 0.12f)),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = unsendLabel,
                        tint = OnvoColor.destructive,
                        modifier = Modifier.size(16.dp),
                    )
                }

                val iosItems = if (plusActive) {
                    listOf(
                        AdaptiveDropDownItem(
                            title = unsendLabel,
                            iosIcon = UIKitImage.SystemName("arrow.uturn.backward"),
                            isDestructive = true,
                            onClick = { unsendMenuExpanded = false; onUnsend() },
                        ),
                    )
                } else {
                    listOf(
                        AdaptiveDropDownItem(
                            title = unlockLabel,
                            iosIcon = UIKitImage.SystemName("sparkles"),
                            onClick = { unsendMenuExpanded = false; onOpenPremium() },
                        ),
                    )
                }

                AdaptiveDropDown(
                    expanded = unsendMenuExpanded,
                    onDismissRequest = { unsendMenuExpanded = false },
                    iosItems = iosItems,
                ) {
                    if (plusActive) {
                        DropdownMenuItem(
                            text = { Text(unsendLabel, style = OnvoFont.subheadline, color = OnvoColor.destructive) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.Undo, null, tint = OnvoColor.destructive)
                            },
                            onClick = { unsendMenuExpanded = false; onUnsend() },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(unlockLabel, style = OnvoFont.subheadline, color = OnvoColor.brand) },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, tint = OnvoColor.brand) },
                            onClick = { unsendMenuExpanded = false; onOpenPremium() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SentStatusBadge(
    message: Conversation,
    plusActive: Boolean,
    onOpenPremium: () -> Unit,
) {
    val answered = !message.sentPostId.isNullOrBlank()
    val receiptLocked = !answered && message.receipt == null && !plusActive && message.canUnsend

    val (label, icon) = when {
        answered -> tr("sent.replied") to Icons.Filled.Check
        receiptLocked -> tr("sent.seenLocked") to Icons.Filled.Lock
        message.receipt == "seen" -> tr("sent.seen") to Icons.Filled.CheckCircleOutline
        message.receipt == "delivered" -> tr("sent.delivered") to Icons.Filled.Check
        message.receipt == "sent" -> tr("sent.sent") to Icons.Filled.Send
        else -> tr("inbox.pending") to Icons.Filled.Schedule
    }

    val tint = if (receiptLocked) OnvoColor.brand else OnvoColor.secondaryLabel
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = if (receiptLocked) Modifier.clickable(onClick = onOpenPremium) else Modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = OnvoFont.caption1.copy(fontWeight = FontWeight.Medium),
            color = tint,
        )
    }
}

@Composable
private fun harmLabel(reason: String?): String =
    if (!reason.isNullOrBlank()) tr("harm.labelReason", "reason" to reason)
    else tr("harm.label")
