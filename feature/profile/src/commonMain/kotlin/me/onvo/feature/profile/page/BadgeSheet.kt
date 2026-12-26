package me.onvo.feature.profile.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeMeaning
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** What the seals next to a name stand for. */
@Composable
internal fun BadgeSheet(
    marks: List<BadgeMark>,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(OnvoSpacing.xl).padding(top = OnvoSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (mark in marks) {
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BadgeSeal(mark, size = if (marks.size == 1) 84.dp else 60.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(mark.meaning.key), color = OnvoTheme.colors.text, style = OnvoTheme.type.title, textAlign = TextAlign.Center)
                    if (mark.meaning.isAward) {
                        Text(tr("badge.award"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
                    }
                }
            }
        }
    }
}

private val BadgeMeaning.isAward: Boolean
    get() =
        when (this) {
            BadgeMeaning.Arcade, BadgeMeaning.Crown, BadgeMeaning.Play -> true
            BadgeMeaning.Plus, BadgeMeaning.Creator, BadgeMeaning.Onvo, BadgeMeaning.Verified -> false
        }
