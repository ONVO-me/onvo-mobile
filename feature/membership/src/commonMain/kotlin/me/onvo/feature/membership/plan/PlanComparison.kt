package me.onvo.feature.membership.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.components.Hairline
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership
import me.onvo.feature.membership.plan.PlanRow.Cell

private val tiers: List<Membership?> = listOf(null, Membership.Plus, Membership.Creator)

private val Membership?.nameKey: String get() = this?.titleKey ?: "membership.plan.free"

/** The plans side by side. The column of [current] stands out. */
@Composable
internal fun PlanComparison(
    current: Membership?,
    isRaised: Boolean,
    modifier: Modifier = Modifier,
) {
    val isLarge = isLargeText()
    Column(modifier.fillMaxWidth().cardSurface(isRaised = isRaised).padding(vertical = OnvoSpacing.lg)) {
        Text(
            tr("membership.table.title"),
            Modifier.padding(horizontal = OnvoSpacing.lg).padding(bottom = OnvoSpacing.md).semantics { heading() },
            style = OnvoTheme.type.title2,
            color = OnvoTheme.colors.text,
        )
        // Large words take the line for themselves and the values stand below, each with its plan.
        if (!isLarge) Line(null) { for (tier in tiers) Value(tier, current, isFirst = true) { Name(tier, current) } }
        PlanTable.rows.forEachIndexed { index, row ->
            if (index > 0 && isLarge) Hairline(Modifier.padding(horizontal = OnvoSpacing.lg))
            val isLast = index == PlanTable.rows.lastIndex
            if (isLarge) {
                LargeRow(
                    row,
                    current,
                )
            } else {
                Line(row) { for (tier in tiers) Value(tier, current, isLast = isLast) { Mark(row.cell(tier)) } }
            }
        }
    }
}

@Composable
private fun Cell.words(): String = when (this) {
    Cell.No -> tr("membership.table.no")
    Cell.Yes -> tr("membership.table.yes")
    is Cell.Amount -> value.toString()
    is Cell.Words -> tr(key)
    is Cell.Seal -> tr("membership.table.yes")
}

@Composable
private fun PlanRow.spoken(): String = tr(titleKey) + ". " + tiers.map { tr(it.nameKey) + ": " + cell(it).words() }.joinToString(", ")

@Composable
private fun Line(
    row: PlanRow?,
    cells: @Composable RowScope.() -> Unit,
) {
    val words = row?.spoken()
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(if (words != null) Modifier.clearAndSetSemantics { contentDescription = words } else Modifier.clearAndSetSemantics {})
            .padding(start = OnvoSpacing.lg, end = OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row?.let { tr(it.titleKey) }.orEmpty(),
            Modifier.weight(1.5f).padding(top = 10.dp, bottom = 10.dp, end = OnvoSpacing.sm),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.text,
        )
        cells()
    }
}

@Composable
private fun RowScope.Value(
    tier: Membership?,
    current: Membership?,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    content: @Composable () -> Unit,
) {
    val end = OnvoRadius.lg
    val shape =
        RoundedCornerShape(
            topStart = if (isFirst) end else 0.dp,
            topEnd = if (isFirst) end else 0.dp,
            bottomStart = if (isLast) end else 0.dp,
            bottomEnd = if (isLast) end else 0.dp,
        )
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(if (tier == current) OnvoTheme.colors.accentSoft else Color.Transparent, shape)
            .heightIn(min = 40.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Name(
    tier: Membership?,
    current: Membership?,
    style: TextStyle = OnvoTheme.type.caption,
) = Text(
    tr(tier.nameKey),
    style = style.copy(fontWeight = FontWeight.SemiBold),
    color = if (tier == current) OnvoTheme.colors.accent else OnvoTheme.colors.textSecondary,
    textAlign = TextAlign.Center,
)

@Composable
private fun Mark(cell: Cell) {
    val colors = OnvoTheme.colors
    when (cell) {
        Cell.No -> Text("–", style = OnvoTheme.type.callout, color = colors.textTertiary)
        Cell.Yes -> Icon(OnvoIcon.Check, label = null, size = 18.dp, tint = colors.text)
        is Cell.Seal -> BadgeSeal(cell.tier.seal, size = 20.dp)
        else ->
            Text(
                cell.words(),
                style =
                    OnvoTheme.type.meta
                        .copy(fontWeight = FontWeight.SemiBold)
                        .tabular(),
                color = colors.text,
                textAlign = TextAlign.Center,
            )
    }
}

@Composable
private fun LargeRow(
    row: PlanRow,
    current: Membership?,
) {
    val words = row.spoken()
    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = words }
            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
    ) {
        Text(
            tr(row.titleKey),
            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.text,
        )
        for (tier in tiers) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Name(tier, current, OnvoTheme.type.meta) }
                Mark(row.cell(tier))
            }
        }
    }
}
