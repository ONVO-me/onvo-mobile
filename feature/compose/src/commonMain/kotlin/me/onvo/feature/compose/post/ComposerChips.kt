package me.onvo.feature.compose.post

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.PostAudience

/** Who can read it and what it is about, right below the name. */
@Composable
internal fun ComposerChips(
    audience: PostAudience,
    topic: Category?,
    onAudience: (PostAudience) -> Unit,
    onTopic: (Category?) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        MenuChip(
            icon = audience.icon,
            title = tr(audience.titleKey),
            says = tr("feed.a11y.audience", "name" to tr(audience.titleKey)),
            items =
                PostAudience.entries.map { choice ->
                    MenuEntry(
                        title = tr(choice.titleKey),
                        icon = choice.icon,
                        isChecked = choice == audience,
                        detail = tr("feed.composer.audience.${choice.wire}"),
                        onClick = { onAudience(choice) },
                    )
                },
        )
        val automatic = tr("compose.autoTopic")
        MenuChip(
            icon = if (topic == null) OnvoIcon.Sparkles else OnvoIcon.Hashtag,
            title = topic?.let { tr("topic.${it.slug}") } ?: automatic,
            says = tr("discover.topics") + ": " + (topic?.let { tr("topic.${it.slug}") } ?: automatic),
            items =
                listOf(MenuEntry(automatic, isChecked = topic == null, detail = tr("compose.topic.auto"), onClick = { onTopic(null) })) +
                    Category.featured.map { choice ->
                        MenuEntry(tr("topic.${choice.slug}"), isChecked = choice == topic, onClick = { onTopic(choice) })
                    },
        )
    }
}

@Composable
private fun MenuChip(
    icon: OnvoIcon,
    title: String,
    says: String,
    items: List<MenuEntry>,
) {
    var isOpen by remember { mutableStateOf(false) }
    val colors = OnvoTheme.colors
    Box {
        Row(
            Modifier
                .pressable(onClick = { isOpen = true }, shape = OnvoShape.pill)
                .semantics(mergeDescendants = true) { contentDescription = says }
                .background(colors.fill, OnvoShape.pill)
                .heightIn(min = 32.dp)
                .padding(start = 10.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, size = 15.dp, tint = colors.textSecondary)
            Label(
                title,
                Modifier.weight(1f, fill = false),
                style = OnvoTheme.type.caption.copy(fontWeight = OnvoTheme.type.label.fontWeight),
            )
            Icon(OnvoIcon.ChevronDown, null, size = 12.dp, tint = colors.textTertiary)
        }
        OnvoMenu(isOpen, { isOpen = false }, items)
    }
}

internal val PostAudience.icon: OnvoIcon
    get() =
        when (this) {
            PostAudience.Public -> OnvoIcon.Globe
            PostAudience.Followers -> OnvoIcon.People
            PostAudience.Private -> OnvoIcon.Lock
        }

private val PostAudience.titleKey: String get() = "compose.$wire"
