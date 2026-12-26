package me.onvo.feature.share.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.brand.SocialBrand
import me.onvo.design.brand.SocialMark
import me.onvo.design.components.CappedText
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Round buttons beside each other. They scroll when they do not fit. */
@Composable
internal fun TargetRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.sm),
    Arrangement.spacedBy(OnvoSpacing.xs),
    content = content,
)

/** An app to share with. */
@Composable
internal fun TargetButton(
    title: String,
    brand: SocialBrand,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Target(title, onClick, modifier) { SocialMark(brand, size = 52.dp, onDisc = true) }

/** Something to do with what is shared. */
@Composable
internal fun TargetButton(
    title: String,
    icon: OnvoIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Target(title, onClick, modifier) { TargetDisc(icon) }

@Composable
private fun TargetDisc(icon: OnvoIcon) =
    Box(Modifier.size(52.dp).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) { Icon(icon, null, size = 23.dp) }

@Composable
private fun Target(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier,
    mark: @Composable () -> Unit,
) = Column(
    modifier.width(82.dp).pressable(onClick = onClick),
    Arrangement.spacedBy(OnvoSpacing.sm),
    Alignment.CenterHorizontally,
) {
    mark()
    CappedText {
        Label(
            title,
            Modifier.fillMaxWidth(),
            OnvoTheme.type.caption,
            OnvoTheme.colors.textSecondary,
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}
