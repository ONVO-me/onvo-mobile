package me.onvo.shared.tools.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr

/** What a question or an answer can carry. One at a time. */
enum class AttachmentTool(
    internal val icon: OnvoIcon,
    internal val key: String,
) {
    Library(OnvoIcon.Image, "editProfile.photo.choose"),
    Camera(OnvoIcon.Camera, "feed.composer.takePhoto"),
    Gif(OnvoIcon.Gif, "composer.gif"),
    Drawing(OnvoIcon.Pencil, "composer.draw"),
    Catalog(OnvoIcon.Music, "composer.catalog"),
    Game(OnvoIcon.Games, "feed.composer.shareGame"),
}

/** The row of buttons below a text field. It scrolls when the phone is narrow or the text large. */
@Composable
fun AttachmentTools(
    tools: List<AttachmentTool>,
    onTool: (AttachmentTool) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for (tool in tools) IconButton(tool.icon, tr(tool.key), { onTool(tool) }, enabled = enabled)
    }
}
