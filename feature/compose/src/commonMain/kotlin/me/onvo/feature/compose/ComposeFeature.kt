package me.onvo.feature.compose

import androidx.compose.runtime.Composable
import me.onvo.feature.compose.outbox.OutboxRoot
import me.onvo.feature.compose.post.ComposeRoot
import me.onvo.feature.compose.story.StoryComposerRoot
import me.onvo.navigation.Feature
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot

/** Writing a post, making a story, and sending both. */
object ComposeFeature : Feature {
    override val modules = listOf(composeModule, composePlatformModule)

    override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.Outbox to { OutboxRoot() })

    override fun SheetScope.sheets() {
        sheet<Sheet.Compose>(SheetStyle.Cover) { ComposeRoot(it.draft) }
        sheet<Sheet.ComposeStory>(SheetStyle.Cover) { StoryComposerRoot(it.draft) }
    }
}
