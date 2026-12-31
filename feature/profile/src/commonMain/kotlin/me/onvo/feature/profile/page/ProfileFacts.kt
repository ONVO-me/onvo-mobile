package me.onvo.feature.profile.page

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.brand.SocialMark
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileLink
import me.onvo.navigation.PublicAddress

/** Where else this person is, and the address of the profile. */
@Composable
internal fun ProfileLinks(
    /** The public address of the profile. */
    url: String,
    links: List<ProfileLink>,
    onLink: (String) -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = tr("profile.links")
    // Logos and addresses keep their order in Arabic, centered under the bio.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        FlowLayout(
            modifier.fillMaxWidth().semantics { contentDescription = title },
            spacing = 10.dp,
            lineSpacing = 0.dp,
            alignment = Alignment.CenterHorizontally,
        ) {
            for (link in links) {
                // Whatever is stored is shown to everybody, so only real addresses pass.
                val destination = link.destination ?: continue
                Box(
                    Modifier
                        .size(width = 38.dp, height = OnvoSize.touch)
                        .pressable(onClick = { onLink(destination) }, label = link.type.label, shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(38.dp).background(OnvoTheme.colors.fill, CircleShape), contentAlignment = Alignment.Center) {
                        SocialMark(link.type.wire, size = 19.dp, tint = OnvoTheme.colors.text)
                    }
                }
            }
            Address(url, onCopy, onShare, onWeb)
        }
    }
}

@Composable
private fun Address(
    url: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onWeb: () -> Unit,
) {
    var copies by remember { mutableIntStateOf(0) }
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        isCopied = true
        delay(1.8.seconds)
        isCopied = false
    }
    val copy: () -> Unit = {
        onCopy()
        copies++
    }
    val menu =
        listOf(
            MenuEntry(tr("profile.copyLink"), OnvoIcon.Copy, onClick = copy),
            MenuEntry(tr("profile.share"), OnvoIcon.Share, onClick = onShare),
            MenuEntry(tr("profile.openWeb"), OnvoIcon.Globe, onClick = onWeb),
        )
    Box(
        Modifier
            .heightIn(min = OnvoSize.touch)
            .contextMenu(menu)
            .pressable(onClick = copy, label = tr(if (isCopied) "share.copied" else "profile.copyLink"), shape = OnvoShape.pill),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.background(OnvoTheme.colors.fill, OnvoShape.pill).heightIn(min = 38.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Crossfade(isCopied) { done ->
                Icon(
                    if (done) OnvoIcon.Check else OnvoIcon.Link,
                    null,
                    size = 16.dp,
                    tint = if (done) OnvoTheme.colors.ring else OnvoTheme.colors.textSecondary,
                )
            }
            Text(
                PublicAddress.short(url),
                color = OnvoTheme.colors.text,
                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
    }
}

/** A single centered Followers/Following stat flanking the profile avatar (matches Swift ProfileCounts). */
@Composable
internal fun ProfileCountSide(
    count: Int?,
    label: String,
    onOpen: (() -> Unit)?,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Box(modifier.heightIn(min = OnvoSize.touch), contentAlignment = Alignment.Center) {
        if (count != null) {
            val spoken = "${OnvoFormat.grouped(count)} $label"
            Column(
                Modifier
                    .then(if (onOpen == null) Modifier else Modifier.pressable(onClick = onOpen, shape = OnvoShape.sm))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        if (onOpen != null) {
                            role = Role.Button
                            onClick {
                                onOpen()
                                true
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AnimatedCount(
                    count,
                    style = OnvoTheme.type.headline.copy(fontWeight = FontWeight.Bold),
                    color = OnvoTheme.colors.text,
                    isTabular = false,
                    text = { OnvoFormat.compact(it) },
                )
                Text(label, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.caption, maxLines = 1)
            }
        } else if (isLoading) {
            Column(
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp).skeleton(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkeletonLine(width = 36.dp, height = 16.dp)
                SkeletonLine(width = 56.dp, height = 11.dp)
            }
        }
    }
}

/** Followers, Following and plays. There is no number of posts: the server's is not one. */
@Composable
internal fun ProfileCounts(
    profile: Profile,
    isOpen: Boolean,
    plays: Int,
    /** Only the first games are counted. */
    hasMoreGames: Boolean,
    onFollowers: () -> Unit,
    onFollowing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowLayout(modifier, spacing = OnvoSpacing.lg, lineSpacing = 0.dp) {
        // The numbers of a private account are public, but not the names behind them.
        People(profile.counts.followers, tr("profile.followersLabel"), onFollowers.takeIf { isOpen })
        People(profile.counts.following, tr("profile.followingLabel"), onFollowing.takeIf { isOpen })
        if (plays > 0) {
            val shown = OnvoFormat.compact(plays) + if (hasMoreGames) "+" else ""
            Line {
                Text(
                    plays(trPlural("profile.plays", plays, "count" to shown), shown),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.callout,
                )
            }
        }
    }
}

/** The number stands out like the two before it. */
@Composable
private fun plays(
    text: String,
    shown: String,
): AnnotatedString {
    val style = SpanStyle(OnvoTheme.colors.text, fontWeight = FontWeight.SemiBold)
    return buildAnnotatedString {
        append(text)
        val start = text.indexOf(shown)
        if (start >= 0) addStyle(style, start, start + shown.length)
    }
}

@Composable
private fun People(
    count: Int,
    label: String,
    onOpen: (() -> Unit)?,
) {
    val spoken = "${OnvoFormat.grouped(count)} $label"
    Line(
        Modifier
            .then(if (onOpen == null) Modifier else Modifier.pressable(onClick = onOpen, shape = OnvoShape.sm))
            .clearAndSetSemantics {
                contentDescription = spoken
                if (onOpen != null) {
                    role = Role.Button
                    onClick {
                        onOpen()
                        true
                    }
                }
            },
    ) {
        AnimatedCount(
            count,
            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.text,
            isTabular = false,
            text = { OnvoFormat.compact(it) },
        )
        Text(label, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
    }
}

@Composable
private fun Line(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier.heightIn(min = OnvoSize.touch),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)
