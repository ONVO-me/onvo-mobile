package me.onvo.shared.people.ask

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The characters that are left, once there are only a few. */
@Composable
internal fun AskCounter(
    left: Int?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(left != null, modifier, enter = OnvoTheme.motion.appear, exit = OnvoTheme.motion.disappear) {
        val count = left ?: 0
        val spoken = tr("ask.box.left", "count" to count)
        Label(
            "$count",
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                // Not at every letter: that would talk over the person's own words.
                if (count % 10 == 0) liveRegion = LiveRegionMode.Polite
            },
            style = OnvoTheme.type.meta.tabular(),
            color = if (count == 0) OnvoTheme.colors.danger else OnvoTheme.colors.textSecondary,
        )
    }
}

/** What went wrong and can be changed right here. */
@Composable
internal fun AskProblem(
    why: AskRefusal?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(why != null, modifier, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        if (why != null) {
            Hint(
                tr(why.key),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                icon = if (why == AskRefusal.Offline) OnvoIcon.Offline else OnvoIcon.Alert,
                tone = HintTone.Danger,
            )
        }
    }
}

/**
 * The question is on its way out of the hands of the sender: what happens to it now. It says the
 * same whether the question arrived or was dropped, because a block is nobody's business.
 */
@Composable
internal fun AskSentPanel(
    isNamed: Boolean,
    isMember: Boolean,
    onAnother: () -> Unit,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AskPanel(
        icon = OnvoIcon.Check,
        isGood = true,
        title = tr(if (isNamed) "ask.sent" else "ask.box.sent"),
        text =
            tr(
                if (isNamed) {
                    "ask.sent.named"
                } else if (isMember) {
                    "ask.box.follow"
                } else {
                    "ask.sent.guest"
                },
            ),
        modifier = modifier,
    ) {
        if (!isMember) OnvoButton(tr("ask.join.action"), onJoin, size = ButtonSize.Small)
        OnvoButton(tr("ask.sent.another"), onAnother, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}

/** This inbox is closed to the sender. Nothing in the question would change that. */
@Composable
internal fun AskClosedPanel(
    why: AskRefusal,
    isMember: Boolean,
    onBack: () -> Unit,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AskPanel(OnvoIcon.Lock, isGood = false, title = tr(why.key), text = tr("ask.closed.kept"), modifier = modifier) {
        if (why == AskRefusal.MembersOnly && !isMember) OnvoButton(tr("ask.join.action"), onJoin, size = ButtonSize.Small)
        OnvoButton(tr("ask.closed.back"), onBack, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}

@Composable
private fun AskPanel(
    icon: OnvoIcon,
    isGood: Boolean,
    title: String,
    text: String,
    modifier: Modifier,
    actions: @Composable () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        Box(Modifier.size(44.dp).background(if (isGood) colors.action else colors.fill, CircleShape), Alignment.Center) {
            Icon(icon, null, size = 22.dp, tint = if (isGood) colors.onAction else colors.textSecondary)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.md)) {
            Column(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(3.dp),
            ) {
                Text(title, style = OnvoTheme.type.headline, color = colors.text)
                Text(text, style = OnvoTheme.type.callout, color = colors.textSecondary)
            }
            FlowLayout { actions() }
        }
    }
}

/** Who can read an anonymous question, without promising more than ONVO keeps. */
@Composable
internal fun AskPrivacySheet(onDismiss: () -> Unit) {
    OnvoSheet(onDismiss) {
        SheetHeader(tr("ask.box.who.title"))
        AskPrivacyFacts(Modifier.verticalScroll(rememberScrollState()))
    }
}

@Composable
internal fun AskPrivacyFacts(modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Fact(OnvoIcon.Incognito, "ask.box.who.private")
        Fact(OnvoIcon.Globe, "ask.box.who.public")
        Fact(OnvoIcon.MapPin, "ask.who.hints")
        Fact(OnvoIcon.Ban, "ask.who.block")
    }
}

@Composable
private fun Fact(
    icon: OnvoIcon,
    key: String,
) {
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) {
            Icon(icon, null, size = 20.dp, tint = OnvoTheme.colors.text)
        }
        Text(tr(key), Modifier.weight(1f), style = OnvoTheme.type.callout, color = OnvoTheme.colors.text)
    }
}

/** A way in for people who like to ask but do not know what. */
@Composable
internal fun AskPrompts(
    prompts: AskPromptDeck,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, Arrangement.spacedBy(OnvoSpacing.sm)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(
                tr("ask.prompts.title"),
                Modifier.weight(1f).semantics { heading() },
                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.textSecondary,
            )
            OnvoButton(tr("ask.prompts.other"), prompts::shuffle, icon = OnvoIcon.Shuffle, kind = ButtonKind.Plain, size = ButtonSize.Small)
        }
        val motion = OnvoTheme.motion
        AnimatedContent(prompts.shown, transitionSpec = { motion.swap() }, label = "prompts") { keys ->
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
                for (key in keys) {
                    val words = tr(key)
                    PromptRow(words) { onPick(words) }
                }
            }
        }
    }
}

@Composable
private fun PromptRow(
    words: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick)
            .background(OnvoTheme.colors.fill, OnvoShape.lg)
            .heightIn(min = OnvoSize.touch)
            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Text(words, Modifier.weight(1f), style = OnvoTheme.type.callout, color = OnvoTheme.colors.text)
        Icon(OnvoIcon.Plus, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    }
}
