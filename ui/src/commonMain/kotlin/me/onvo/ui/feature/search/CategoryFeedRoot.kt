@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)

package me.onvo.ui.feature.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.presentation.feature.home.ThreadListSource
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.tr
import me.onvo.ui.feature.home.ThreadFeed
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont

@Composable
fun CategoryFeedRoot(
    slug: String,
    onBack: () -> Unit,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = remember(slug) { PostCategory.entries.firstOrNull { it.slug == slug } }
    val title =
        if (category != null) {
            tr("topic.${category.slug}")
        } else {
            slug.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
        }
    val backLabel = tr("common.back")
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Column(modifier = modifier.fillMaxSize()) {
        AdaptiveTopBar(
            title = {
                Text(
                    text = title,
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.chevronBack,
                        size = 20.dp,
                        tint = OnvoColor.brand,
                        contentDescription = backLabel,
                        modifier = Modifier.graphicsLayer { scaleX = if (isRtl) -1f else 1f },
                    )
                }
            },
            iosTitle = title,
            iosLeadingItems =
                listOf(
                    UIKitUIBarButtonItem(
                        image = UIKitImage.SystemName("chevron.backward"),
                        accessibilityLabel = backLabel,
                        onClick = onBack,
                    ),
                ),
        )
        ThreadFeed(
            source = ThreadListSource.Category(slug),
            onOpenThread = onOpenThread,
            onOpenProfile = onOpenProfile,
            emptyTitle = tr("discover.empty"),
            emptyArt = EmptyArt.Discover,
            modifier = Modifier.weight(1f),
        )
    }
}
