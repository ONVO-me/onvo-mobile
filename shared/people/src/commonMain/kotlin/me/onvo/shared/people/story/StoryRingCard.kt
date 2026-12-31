package me.onvo.shared.people.story

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.stories.RingStyle
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.LocalHaptics
import me.onvo.design.media.Avatar
import me.onvo.design.media.StoryRingState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.people.Author
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Sheet

/** Resolves the unseen story ring state for any [Author] (custom Plus/Creator ring vs standard). */
fun Author.unseenStoryRing(overrideStyle: RingStyle? = null): StoryRingState = when (membershipBadge) {
    "plus" -> StoryRingState.Plus(BadgeArtwork.Plus, overrideStyle ?: RingStyle.parse(storyRing))
    "creator" -> StoryRingState.Plus(BadgeArtwork.Creator, overrideStyle ?: RingStyle.parse(storyRing))
    else -> StoryRingState.Unseen
}

/** Curated 10-ring preset mix shown in `StoryRingCard` on `StoryStartPage`. */
val CuratedStoryRings: List<RingStyle> =
    listOf(
        RingStyle.Standard,
        RingStyle(RingStyle.Pattern.Hearts, RingStyle.Paint.Candy),
        RingStyle(RingStyle.Pattern.Pixel, RingStyle.Paint.Ocean),
        RingStyle(RingStyle.Pattern.Stars, RingStyle.Paint.Gold),
        RingStyle(RingStyle.Pattern.Bloom, RingStyle.Paint.Sunset),
        RingStyle(RingStyle.Pattern.Burst, RingStyle.Paint.Lava),
        RingStyle(RingStyle.Pattern.Laurel, RingStyle.Paint.Leaf),
        RingStyle(RingStyle.Pattern.Beads, RingStyle.Paint.Rainbow),
        RingStyle(RingStyle.Pattern.Comet, RingStyle.Paint.Grape),
        RingStyle(RingStyle.Pattern.Twist, RingStyle.Paint.Rose),
    )

/** Avatar wrapped in a preview [RingStyle] for the ring picker and story start card. */
@Composable
fun RingFace(
    style: RingStyle,
    mark: BadgeArtwork,
    avatarUrl: String?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    fallbackUrl: String? = null,
    isBusiness: Boolean = false,
) {
    Avatar(
        url = avatarUrl,
        name = name,
        modifier = modifier,
        size = size,
        isBusiness = isBusiness,
        ring = StoryRingState.Plus(mark, style),
        fallbackUrl = fallbackUrl,
    )
}

/** Selectable ring tile used in `StoryRingCard` and `RingSheet`. */
@Composable
fun RingChoice(
    style: RingStyle,
    mark: BadgeArtwork,
    avatarUrl: String?,
    name: String,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackUrl: String? = null,
    isBusiness: Boolean = false,
    faceSize: Dp = 56.dp,
) {
    val colors = OnvoTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .pressable(onClick, shape = shape, label = label)
            .semantics { selected = isSelected }
            .then(
                if (isSelected) {
                    Modifier.background(colors.accentSoft, shape).border(1.5.dp, colors.ring, shape)
                } else {
                    Modifier
                },
            ).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RingFace(
            style = style,
            mark = mark,
            avatarUrl = avatarUrl,
            fallbackUrl = fallbackUrl,
            name = name,
            size = faceSize,
            isBusiness = isBusiness,
        )
        Text(
            text = label,
            style = OnvoTheme.type.caption,
            color = if (isSelected) colors.text else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Horizontal story-ring customizer card embedded inside `StoryStartPage`:
 * - Plus members apply rings with 1 tap (500ms debounced `PUT settings/story-ring`) or tap "See all".
 * - Non-Plus members tap any ring to try it on in `Sheet.StoryRing`, or tap "Explore Plus".
 */
@Composable
fun StoryRingCard(
    me: Author?,
    savedRing: RingStyle,
    hasPlus: Boolean,
    preferences: PreferencesRepository,
    isOffer: Boolean,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val colors = OnvoTheme.colors
    val mark = if (me?.membershipBadge == "creator") BadgeArtwork.Creator else BadgeArtwork.Plus
    var chosen by remember(savedRing) { mutableStateOf(savedRing) }
    var saveJob by remember { mutableStateOf<Job?>(null) }

    val rings =
        remember(hasPlus, savedRing) {
            if (hasPlus && savedRing !in CuratedStoryRings) listOf(savedRing) + CuratedStoryRings else CuratedStoryRings
        }

    Column(
        modifier.fillMaxWidth().cardSurface().padding(vertical = OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        if (hasPlus) {
            SectionHeader(
                title = tr("rings.title"),
                modifier = Modifier.padding(horizontal = OnvoSpacing.lg),
                actionTitle = tr("build.seeAll"),
                onAction = { navigator.present(Sheet.StoryRing()) },
            )
        } else {
            Column(
                Modifier.padding(horizontal = OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(tr("membership.plus.stories"), style = OnvoTheme.type.headline, color = colors.text)
                    BadgeSeal(BadgeArtwork.Plus, size = 20.dp)
                }
                Text(tr("membership.plus.storiesNote"), style = OnvoTheme.type.meta, color = colors.textSecondary)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = OnvoSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            items(rings, key = { "${it.pattern.wire}/${it.paint.wire}" }, contentType = { "ring-choice" }) { ring ->
                RingChoice(
                    style = ring,
                    mark = mark,
                    avatarUrl = me?.avatarUrlLarge ?: me?.avatarUrl,
                    fallbackUrl = me?.avatarUrl,
                    name = me?.name.orEmpty(),
                    isBusiness = me?.isBusiness == true,
                    label = tr("rings.type.${ring.pattern.wire}"),
                    isSelected = hasPlus && ring == chosen,
                    faceSize = 60.dp,
                    modifier = Modifier.width(80.dp),
                    onClick = {
                        haptics?.play(Haptic.Select)
                        if (!hasPlus) {
                            navigator.present(Sheet.StoryRing(trying = ring.wireText ?: "${ring.pattern.wire}/${ring.paint.wire}"))
                        } else {
                            chosen = ring
                            saveJob?.cancel()
                            saveJob =
                                scope.launch {
                                    delay(500)
                                    val result = preferences.setStoryRing(ring)
                                    if (result is AppResult.Failure && result.error.status == 403) {
                                        navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Stories))
                                    }
                                }
                        }
                    },
                )
            }
        }

        if (isOffer && !hasPlus) {
            OnvoButton(
                title = tr("membership.action.explorePlus"),
                onClick = { navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Stories)) },
                kind = ButtonKind.Primary,
                size = ButtonSize.Regular,
                fullWidth = true,
                modifier = Modifier.padding(horizontal = OnvoSpacing.lg),
            )
        }
    }
}
