package me.onvo.feature.agents.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hairline
import me.onvo.design.components.isLargeText
import me.onvo.design.theme.OnvoSpacing

/** The decision at the bottom of a sheet. It stays in place while the text above it scrolls. */
@Composable
internal fun SheetActions(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    Hairline()
    Actions(content)
}

/**
 * A question with its answers. On a low window or with large text the answers come after the text:
 * there they would leave no room to read what somebody agrees to.
 *
 * @param isTall the sheet has a fixed height that the question fills.
 */
@Composable
internal fun ColumnScope.QuestionPage(
    isTall: Boolean,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val height =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        }
    val isInline = isLargeText() || height in 1.dp..<LOW
    Column(Modifier.weight(1f, fill = isTall).fillMaxWidth().verticalScroll(rememberScrollState())) {
        content()
        if (isInline) Actions(actions)
    }
    if (!isInline) SheetActions(actions)
}

@Composable
private fun Actions(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    horizontalAlignment = Alignment.CenterHorizontally,
    content = content,
)

private val LOW: Dp = 520.dp
