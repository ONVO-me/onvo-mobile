package me.onvo.feature.share.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.MemberName
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.cardSurface
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.share.item.ShareTarget
import me.onvo.feature.share.item.hasCard
import me.onvo.feature.share.item.message
import me.onvo.feature.share.link.MessageLinkRule
import me.onvo.navigation.AppLink
import me.onvo.navigation.ShareItem
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.share.Parcel

/** The address: to people, to the clipboard and to other platforms. */
@Composable
internal fun LinkSide(
    state: ShareState,
    onIntent: (ShareIntent) -> Unit,
    exits: ShareExits,
    recipients: @Composable (Parcel) -> Unit,
) {
    val item = state.item
    val url = item.url ?: return
    val message = item.message()
    val isLink = item.kind == ShareItem.Kind.MessageLink
    val inside = Modifier.padding(horizontal = OnvoSpacing.page)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        if (isLink) {
            AddressField(url, { onIntent(ShareIntent.Copy) }, inside)
            state.rule?.let { MessageLinkNote(it, exits.onSettings, inside) }
        } else {
            SharedPiece(item, inside)
        }
        item.audience?.let {
            InfoNote(
                tr(
                    when (it) {
                        ShareItem.Audience.Members -> "stories.share.membersNote"
                        ShareItem.Audience.Followers -> "stories.share.privateNote"
                    },
                ),
                inside,
                OnvoIcon.Lock,
            )
        }
        // Only a message that is nothing but the address becomes a link in the chat.
        if (state.isMember) recipients(Parcel(url))
        if (!isLink) AddressField(url, { onIntent(ShareIntent.Copy) }, inside)
        TargetRow {
            ShareTarget.entries.forEach { target ->
                TargetButton(target.title, target.brand, { onIntent(ShareIntent.Open(target, message)) })
            }
            TargetButton(tr("share.more"), OnvoIcon.ShareExternal, { onIntent(ShareIntent.More(message)) })
        }
        if (item.hasCard) {
            GroupedSection(inside, isRaised = true) {
                ActionRow(
                    tr(if (isLink) "inbox.link.card" else "share.tryCardTitle"),
                    { onIntent(ShareIntent.Show(ShareState.Side.Card)) },
                    detail = tr("share.tryCardSub"),
                    icon = OnvoIcon.Sparkles,
                    accessory = RowAccessory.Chevron,
                )
            }
        }
    }
}

/** Says who the own message link works for, and leads to the settings that limit it. */
@Composable
internal fun MessageLinkNote(
    rule: MessageLinkRule,
    onSettings: (AppLink.SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) = when (rule) {
    MessageLinkRule.Unknown -> InfoNote(tr("inbox.link.noteUnknown"), modifier)
    MessageLinkRule.Open -> InfoNote(tr("inbox.link.noteOpen"), modifier, OnvoIcon.Incognito, NoteTone.Highlight)
    is MessageLinkRule.Limited ->
        InfoNote(tr("inbox.link.noteLimited"), modifier, OnvoIcon.Warning, NoteTone.Warning, tr("inbox.link.review")) {
            onSettings(rule.section)
        }
}

/** What the other side will see: the author and the start of the text. */
@Composable
private fun SharedPiece(
    item: ShareItem,
    modifier: Modifier = Modifier,
) {
    val type = OnvoTheme.type
    val quiet = OnvoTheme.colors.textSecondary
    Row(
        modifier
            .fillMaxWidth()
            .cardSurface(isRaised = true)
            .padding(OnvoSpacing.lg)
            .semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        if (item.kind == ShareItem.Kind.Story && item.picture != null) {
            RemoteImage(item.picture, null, Modifier.size(36.dp, 64.dp).clip(RoundedCornerShape(OnvoRadius.sm)).artEdge(OnvoRadius.sm))
        } else {
            Avatar(item.author.avatarUrl, item.author.name, size = 44.dp)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            MemberName(
                item.author.name,
                isVerified = item.author.isVerified,
                membershipBadge = item.author.membershipBadge,
                creatorBadge = item.author.creatorBadge,
                badges = item.author.badges,
                style = type.callout.copy(fontWeight = FontWeight.SemiBold),
            )
            if (item.kind == ShareItem.Kind.Profile ||
                item.kind == ShareItem.Kind.Story
            ) {
                Text(GameWords.handle(item.author.username), style = type.meta, color = quiet)
            }
            item.question?.let { Quoted(it, type.meta, 2, quiet) }
            item.text?.takeIf { it.isNotBlank() }?.let { Quoted(it, type.callout, 3, OnvoTheme.colors.text) }
        }
    }
}

/** What people wrote keeps its own direction. */
@Composable
private fun Quoted(
    text: String,
    style: TextStyle,
    lines: Int,
    color: Color,
) = Text(
    text,
    Modifier.fillMaxWidth(),
    style = style.copy(textDirection = TextDirection.Content),
    color = color,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
)
