package me.onvo.feature.stories.ring

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.error.status
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.stories.RingStyle
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.LocalHaptics
import me.onvo.design.media.Avatar
import me.onvo.design.media.PlusRing
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoriesRepository
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Sheet
import me.onvo.shared.people.story.RingChoice
import me.onvo.shared.people.story.RingFace
import org.koin.compose.koinInject

/**
 * Full custom story ring picker modal sheet matching iOS `RingView.swift`.
 * Shows live 124dp avatar preview, 12 color dots (with photo & badge overlays),
 * and an adaptive grid of all 14 ring patterns.
 */
@Composable
internal fun RingSheetRoot(
    trying: String?,
    onClose: () -> Unit,
    session: SessionStore = koinInject(),
    preferences: PreferencesRepository = koinInject(),
    stories: StoriesRepository = koinInject(),
) {
    val sessionState by session.state.collectAsStateWithLifecycle()
    val prefState by preferences.preferences.collectAsStateWithLifecycle()
    val member = sessionState.member
    val me = member?.author
    val hasPlus = member?.permissions?.isPlus == true
    val mark = if (me?.membershipBadge == "creator") BadgeArtwork.Creator else BadgeArtwork.Plus
    val saved = prefState.shown?.ring ?: RingStyle.parse(me?.storyRing)
    val initial = remember(trying, saved) { trying?.let(RingStyle::parse) ?: saved }

    var chosen by remember(initial) { mutableStateOf(initial) }
    var isSaving by remember { mutableStateOf(false) }

    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val colors = OnvoTheme.colors
    val isLarge = isLargeText()
    val paintRowState = rememberLazyListState()

    LaunchedEffect(Unit) {
        preferences.loadPreferences()
    }

    LaunchedEffect(chosen.paint) {
        val idx = RingStyle.Paint.entries.indexOf(chosen.paint)
        if (idx >= 0) paintRowState.animateScrollToItem(idx)
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(title = tr("rings.title"), onClose = onClose)

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = if (isLarge) 110.dp else 76.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            item(key = "preview", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    Crossfade(chosen.pattern, animationSpec = OnvoMotion.fade()) { pattern ->
                        RingFace(
                            style = chosen.copy(pattern = pattern),
                            mark = mark,
                            avatarUrl = me?.avatarUrlLarge ?: me?.avatarUrl,
                            fallbackUrl = me?.avatarUrl,
                            name = me?.name.orEmpty(),
                            isBusiness = me?.isBusiness == true,
                            size = 124.dp,
                        )
                    }
                    Text(
                        text = tr("rings.text"),
                        style = OnvoTheme.type.callout,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 300.dp),
                    )
                }
            }

            item(key = "paints", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    state = paintRowState,
                    contentPadding = PaddingValues(vertical = OnvoSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    items(RingStyle.Paint.entries, key = { it.wire }) { paint ->
                        val isSelected = chosen.paint == paint
                        val label = tr("rings.color.${paint.wire}")
                        Column(
                            Modifier
                                .width(54.dp)
                                .pressable(
                                    onClick = {
                                        haptics?.play(Haptic.Select)
                                        chosen = chosen.copy(paint = paint)
                                    },
                                    label = label,
                                    shape = CircleShape,
                                ).semantics { selected = isSelected },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .then(if (isSelected) Modifier.border(2.dp, colors.ring, CircleShape) else Modifier)
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PlusRing(
                                    style = RingStyle(RingStyle.Pattern.Round, paint),
                                    mark = mark,
                                    size = 38.dp,
                                    address = me?.avatarUrl ?: me?.avatarUrlLarge,
                                    isFull = true,
                                    spinOnAppear = false,
                                )
                                when (paint) {
                                    RingStyle.Paint.Photo ->
                                        Avatar(
                                            url = me?.avatarUrl,
                                            name = me?.name.orEmpty(),
                                            size = 24.dp,
                                            isBusiness = me?.isBusiness == true,
                                        )
                                    RingStyle.Paint.Badge -> BadgeSeal(mark, size = 18.dp)
                                    else -> Unit
                                }
                            }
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
                }
            }

            item(key = "patterns-space", span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(OnvoSpacing.xs))
            }

            items(RingStyle.Pattern.entries, key = { it.wire }, contentType = { "ring-pattern" }) { pattern ->
                val itemStyle = chosen.copy(pattern = pattern)
                RingChoice(
                    style = itemStyle,
                    mark = mark,
                    avatarUrl = me?.avatarUrlLarge ?: me?.avatarUrl,
                    fallbackUrl = me?.avatarUrl,
                    name = me?.name.orEmpty(),
                    isBusiness = me?.isBusiness == true,
                    label = tr("rings.type.${pattern.wire}"),
                    isSelected = chosen.pattern == pattern,
                    faceSize = 56.dp,
                    onClick = {
                        haptics?.play(Haptic.Select)
                        chosen = itemStyle
                    },
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            contentAlignment = Alignment.Center,
        ) {
            val isUnchanged = hasPlus && chosen == saved
            val savedMsg = tr("rings.saved")
            val buttonTitle =
                when {
                    !hasPlus -> tr("membership.action.explorePlus")
                    isUnchanged -> tr("looks.current")
                    else -> tr("rings.use")
                }
            OnvoButton(
                title = buttonTitle,
                onClick = {
                    if (!hasPlus) {
                        navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Stories))
                        return@OnvoButton
                    }
                    if (isSaving || isUnchanged) return@OnvoButton
                    scope.launch {
                        isSaving = true
                        try {
                            when (val result = preferences.setStoryRing(chosen)) {
                                is AppResult.Success -> {
                                    haptics?.play(Haptic.Success)
                                    toasts.info(savedMsg)
                                    stories.refresh(StoriesRepository.Reason.Changed)
                                    onClose()
                                }
                                is AppResult.Failure -> {
                                    if (result.error.status == 403) {
                                        navigator.present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Stories))
                                    } else {
                                        toasts.error(result.error.text())
                                    }
                                }
                            }
                        } finally {
                            isSaving = false
                        }
                    }
                },
                kind = if (isUnchanged) ButtonKind.Secondary else ButtonKind.Primary,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = isSaving,
                enabled = !isUnchanged,
                modifier = Modifier.widthIn(max = 480.dp),
            )
        }
    }
}
