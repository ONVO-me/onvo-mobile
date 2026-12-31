package me.onvo.feature.chat.composer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.glass.glass
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author

/**
 * Glass action card replacing the composer while a direct conversation is an unaccepted message
 * request (`thread.isRequest && thread.lock == null`).
 */
@Composable
internal fun ChatRequestBar(
    person: Author?,
    isAccepting: Boolean,
    onDelete: () -> Unit,
    onAccept: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().glass(shape = OnvoShape.card).padding(OnvoSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        ) {
            Text(
                tr("inbox.request.title", "name" to (person?.name ?: tr("inbox.someone"))),
                style = OnvoTheme.type.headline.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.text,
                textAlign = TextAlign.Center,
            )
            Text(
                tr("inbox.request.body"),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            OnvoButton(
                title = tr("inbox.request.delete"),
                onClick = onDelete,
                modifier = Modifier.weight(1f),
                kind = ButtonKind.Destructive,
                size = ButtonSize.Large,
                enabled = !isAccepting,
            )
            OnvoButton(
                title = tr("inbox.request.accept"),
                onClick = onAccept,
                modifier = Modifier.weight(1f),
                kind = ButtonKind.Primary,
                size = ButtonSize.Large,
                isLoading = isAccepting,
            )
        }
    }
}
