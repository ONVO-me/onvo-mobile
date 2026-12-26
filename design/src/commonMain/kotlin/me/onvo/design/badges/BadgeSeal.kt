package me.onvo.design.badges

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

/**
 * A seal next to a name, drawn from the brand paths at any size. It reads the same in both directions.
 *
 * [seal] and [glyph] replace the colors of the theme, for a picture with colors of its own.
 */
@Composable
fun BadgeSeal(
    mark: BadgeMark,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    seal: Color? = null,
    glyph: Color? = null,
) {
    val colors = OnvoTheme.colors
    val sealColor = seal ?: mark.artwork.sealColor(colors)
    val glyphColor = glyph ?: mark.artwork.glyphColor(colors)
    val label = mark.title
    Canvas(
        modifier.size(size).semantics {
            contentDescription = label
            role = Role.Image
        },
    ) {
        scale(this.size.minDimension / BADGE_CANVAS, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            mark.artwork.layers.forEachIndexed { index, path -> drawPath(path, if (index == 1) glyphColor else sealColor) }
        }
    }
}

/** For places that show the artwork itself, such as the badge picker. */
@Composable
fun BadgeSeal(
    artwork: BadgeArtwork,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) = BadgeSeal(BadgeMark(artwork), modifier, size)

/** What the seal says, for TalkBack and for the explanation under a profile name. */
val BadgeMark.title: String
    @Composable get() = tr(meaning.key)

/** The seals next to a name that is written elsewhere. [MemberName] draws both. */
@Composable
fun AuthorBadges(
    isVerified: Boolean,
    membershipBadge: String?,
    creatorBadge: String?,
    badges: List<String>,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    val marks =
        remember(isVerified, membershipBadge, creatorBadge, badges) {
            BadgeMark.marks(membershipBadge, creatorBadge, badges, isVerified = isVerified)
        }
    BadgeRow(marks, modifier, size)
}

@Composable
fun BadgeRow(
    marks: List<BadgeMark>,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    if (marks.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (mark in marks) BadgeSeal(mark, size = size)
    }
}

internal fun BadgeArtwork.sealColor(colors: OnvoColors): Color = when (this) {
    BadgeArtwork.Plus -> colors.verified
    BadgeArtwork.Creator, BadgeArtwork.Onvo, BadgeArtwork.Play -> colors.action
    BadgeArtwork.Arcade, BadgeArtwork.Crown -> if (colors.isDark) Color(0xFFFFD167) else Color(0xFFA05900)
}

internal fun BadgeArtwork.glyphColor(colors: OnvoColors): Color = when (this) {
    BadgeArtwork.Plus -> if (colors.isDark) Color(0xFF001C37) else Color.White
    BadgeArtwork.Creator, BadgeArtwork.Onvo, BadgeArtwork.Play -> colors.onAction
    BadgeArtwork.Arcade, BadgeArtwork.Crown -> if (colors.isDark) Color(0xFF361E00) else Color.White
}
