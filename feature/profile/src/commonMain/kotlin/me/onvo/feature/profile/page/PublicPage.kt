package me.onvo.feature.profile.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalIsOnGlow
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.ProfileLook
import me.onvo.feature.profile.looks.LookPicture
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.navigation.SharePerson
import me.onvo.navigation.Sheet
import org.koin.mp.KoinPlatform

/** Tappable public link capsule (`onvo.me/<username>`) with context menu for open/copy/share/QR. */
@Composable
internal fun PublicLinkPill(
    username: String,
    url: String,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val clipboard = LocalClipboardManager.current
    val toasts = LocalToasts.current
    val colors = OnvoTheme.colors
    val fill = if (LocalIsOnGlow.current) colors.glowFill else colors.plainFill
    val short = url.removePrefix("https://").removePrefix("http://")
    val shareItem = ShareItem(kind = ShareItem.Kind.MessageLink, author = SharePerson(username = username, name = username), url = url)
    val copiedMsg = tr("mylink.copied")

    Row(
        modifier
            .contextMenu(
                listOf(
                    MenuEntry(tr("page.open"), OnvoIcon.Globe) { navigator.present(Sheet.Page(url)) },
                    MenuEntry(tr("share.copyLink"), OnvoIcon.Copy) {
                        clipboard.setText(AnnotatedString(url))
                        toasts.info(copiedMsg)
                    },
                    MenuEntry(tr("page.share"), OnvoIcon.Share) { navigator.present(Sheet.Share(shareItem)) },
                    MenuEntry(tr("mylink.qr"), OnvoIcon.QrCode) { navigator.present(Sheet.MyLink) },
                ),
            ).pressable({ navigator.present(Sheet.Page(url)) }, shape = OnvoShape.pill, label = short)
            .background(fill, OnvoShape.pill)
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Link, null, size = 16.dp, tint = colors.text)
        Text(
            text = OnvoFormat.leftToRight(short),
            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(OnvoIcon.ArrowUpRight, null, size = 15.dp, tint = colors.textSecondary)
    }
}

/** First-message invitation card shown on own empty Posts tab, linking to the Link tab and share sheet. */
@Composable
internal fun FirstMessageCard(
    username: String,
    look: ProfileLook?,
    modifier: Modifier = Modifier,
    address: PublicAddress? = remember { KoinPlatform.getKoinOrNull()?.getOrNull<PublicAddress>() },
) {
    val navigator = LocalNavigator.current
    val isLarge = isLargeText()
    val colors = OnvoTheme.colors
    val shareItem =
        ShareItem(
            kind = ShareItem.Kind.MessageLink,
            author = SharePerson(username = username, name = username),
            url = address?.profile(username) ?: "https://onvo.me/$username",
        )

    Column(
        modifier.fillMaxWidth().cardSurface().padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isLarge && look != null) {
                LookPicture(
                    picture = look.image,
                    radius = 16.dp,
                    modifier =
                        Modifier
                            .width(100.dp)
                            .pressable({ navigator.open(null, AppTab.Link) }, shape = OnvoShape.xl),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("profile.empty.own.title"), style = OnvoTheme.type.title2, color = colors.text)
                Text(tr("profile.empty.own.text"), style = OnvoTheme.type.callout, color = colors.textSecondary)
            }
        }
        OnvoButton(
            title = tr("page.share"),
            onClick = { navigator.present(Sheet.Share(shareItem)) },
            icon = OnvoIcon.Share,
            kind = ButtonKind.Primary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

/** Three-step explainer ("How your link works") below `FirstMessageCard` on an empty own profile. */
@Composable
internal fun LinkSteps(modifier: Modifier = Modifier) {
    GroupedSection(title = tr("page.how.title"), modifier = modifier) {
        OnvoRow(
            title = tr("page.how.share"),
            detail = tr("page.how.shareText"),
            icon = OnvoIcon.Link,
        )
        OnvoRow(
            title = tr("page.how.write"),
            detail = tr("page.how.writeText"),
            icon = OnvoIcon.Incognito,
        )
        OnvoRow(
            title = tr("page.how.answer"),
            detail = tr("page.how.answerText"),
            icon = OnvoIcon.Reply,
        )
    }
}
