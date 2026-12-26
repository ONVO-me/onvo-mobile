package me.onvo.feature.share.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.brand.SocialBrand
import me.onvo.design.components.CappedText
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.artEdge
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.share.card.CARD_ASPECT
import me.onvo.feature.share.card.ShareCard
import me.onvo.feature.share.card.ShareCardTemplate
import me.onvo.feature.share.card.rememberCardCamera

/** The picture: the card, its looks and where it can go. */
@Composable
internal fun CardSide(
    state: ShareState,
    onIntent: (ShareIntent) -> Unit,
    onPlans: () -> Unit,
) {
    val camera = rememberCardCamera()
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg), Alignment.CenterHorizontally) {
        val name = tr(state.template.titleKey)
        ShareCard(
            state.template,
            state.card,
            Modifier
                .width(202.dp)
                .clip(OnvoShape.card)
                .artEdge(OnvoShape.card)
                .semantics(mergeDescendants = true) { stateDescription = name },
            camera,
        )
        Looks(state) { onIntent(ShareIntent.Choose(it)) }
        if (state.isLocked) {
            InfoNote(
                tr("membership.cards.title") + "\n" + tr("membership.locked.hint"),
                Modifier.padding(horizontal = OnvoSpacing.page),
                OnvoIcon.Lock,
                NoteTone.Highlight,
                tr("premium.settings.viewPlans"),
                onPlans,
            )
        } else {
            TargetRow {
                val send = { target: CardTarget -> onIntent(ShareIntent.Send(target, camera::picture)) }
                TargetButton(tr("share.instagramStory"), SocialBrand.Instagram, { send(CardTarget.Instagram) })
                TargetButton(tr("share.snapchat"), SocialBrand.Snapchat, { send(CardTarget.Snapchat) })
                TargetButton(tr("share.saveImage"), OnvoIcon.Download, { send(CardTarget.Save) })
                TargetButton(tr("share.shareImage"), OnvoIcon.ShareExternal, { send(CardTarget.More) })
            }
        }
    }
}

/** All looks side by side. A lock marks the ones of Plus, which everybody can try on. */
@Composable
private fun Looks(
    state: ShareState,
    onChoose: (ShareCardTemplate) -> Unit,
) = LazyRow(
    Modifier.fillMaxWidth(),
    rememberLazyListState((state.template.ordinal - 1).coerceAtLeast(0)),
    contentPadding = PaddingValues(horizontal = OnvoSpacing.page),
    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
) {
    items(ShareCardTemplate.entries, key = { it.name }) { template ->
        val isOn = template == state.template
        val isLocked = template.isPremium && !state.hasPlus
        val title = tr(template.titleKey)
        val lockedHint = tr("membership.locked.hint")
        Column(
            Modifier
                .pressable({ onChoose(template) }, haptic = Haptic.Select)
                .clearAndSetSemantics {
                    contentDescription = title
                    role = Role.RadioButton
                    selected = isOn
                    if (isLocked) stateDescription = lockedHint
                },
            Arrangement.spacedBy(6.dp),
            Alignment.CenterHorizontally,
        ) {
            val shape = RoundedCornerShape(OnvoRadius.md)
            Box(
                Modifier
                    .border(2.dp, if (isOn) OnvoTheme.colors.accent else Color.Transparent, RoundedCornerShape(OnvoRadius.md + 4.dp))
                    .padding(4.dp),
            ) {
                ShareCard(template, state.card, Modifier.size(58.dp, 58.dp / CARD_ASPECT).clip(shape).artEdge(shape))
                if (isLocked) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(OnvoSpacing.xs)
                            .size(20.dp)
                            .background(OnvoTheme.colors.action, CircleShape),
                        Alignment.Center,
                    ) { Icon(OnvoIcon.Lock, null, isSolid = true, size = 11.dp, tint = OnvoTheme.colors.onAction) }
                }
            }
            CappedText {
                Label(
                    title,
                    style = OnvoTheme.type.caption.copy(fontWeight = if (isOn) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (isOn) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
                )
            }
        }
    }
}
