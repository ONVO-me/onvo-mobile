package me.onvo.shared.people.mention

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.AuthorRing
import me.onvo.shared.people.leftToRight

/**
 * The names for the letters after an @. Put it right above the text field, where the thumb is. The
 * keyboard stays open while somebody chooses, and nothing is drawn while there is nothing to offer.
 */
@Composable
fun MentionSuggestions(
    state: MentionState,
    onPick: (Author) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The last names stay in place while the panel leaves.
    var people by remember { mutableStateOf(state.suggestions) }
    LaunchedEffect(state.suggestions) { if (state.isOpen) people = state.suggestions }
    AnimatedVisibility(
        visible = state.isOpen,
        modifier = modifier,
        enter = fadeIn(OnvoMotion.fade()) + expandVertically(OnvoMotion.control(), Alignment.Bottom),
        exit = fadeOut(OnvoMotion.fade()) + shrinkVertically(OnvoMotion.control(), Alignment.Bottom),
    ) {
        val shown = if (state.isOpen) state.suggestions else people
        val list = rememberLazyListState()
        LaunchedEffect(state.selected, shown) { if (state.selected in shown.indices) list.animateScrollToItem(state.selected) }
        val label = tr("inbox.composer.mentions")
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxWidth()
                    // Four names and a half, so that it is clear that there are more.
                    .heightIn(max = 220.dp)
                    .glass(shape = OnvoShape.xxl)
                    .clip(OnvoShape.xxl)
                    .semantics { contentDescription = label },
            state = list,
        ) {
            itemsIndexed(shown, key = { _, person -> person.id }) { index, person ->
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .pressable(onClick = { onPick(person) })
                        .padding(4.dp)
                        .background(
                            if (index == state.selected && shown.size > 1) OnvoTheme.colors.text.copy(alpha = 0.07f) else Color.Transparent,
                            OnvoShape.xl,
                        ).heightIn(min = OnvoSize.touch - 8.dp)
                        .padding(horizontal = OnvoSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AuthorAvatar(person, size = 30.dp, ring = AuthorRing.None, opens = false)
                    AuthorName(person, Modifier.weight(1f, fill = false), style = OnvoTheme.type.label)
                    Text(
                        "@${person.username}".leftToRight(),
                        color = OnvoTheme.colors.textSecondary,
                        style = OnvoTheme.type.meta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
