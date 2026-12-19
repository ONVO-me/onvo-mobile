package me.onvo.ui.feature.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.presentation.feature.compose.ComposeContract
import me.onvo.presentation.feature.compose.ComposeViewModel
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Author-originated post composer (`posts.originate`), matching iOS `ComposeView`.
 * Supports audience visibility menu (public/followers/private), Auto + 6 featured categories,
 * mutually exclusive 4:5 cropped photo or movie/tv/song catalog attachment, autofocus, and
 * character limit enforcement.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun ComposeSheet(
    onDismiss: () -> Unit,
    onPosted: (Post) -> Unit,
) {
    val viewModel: ComposeViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current

    DisposableEffect(Unit) {
        onDispose { viewModel.onIntent(ComposeContract.Intent.Reset) }
    }

    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var showCatalogSheet by remember { mutableStateOf(false) }
    var showVisibilityMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }

    val imagePicker = rememberComposerImagePicker(
        enabled = !state.isPosting && state.catalog == null,
        onCropped = { bitmap, jpegBytes ->
            previewBitmap = bitmap
            viewModel.onIntent(ComposeContract.Intent.ImageSelected(jpegBytes))
        },
    )

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is ComposeContract.Effect.Posted -> {
                previewBitmap = null
                onPosted(effect.post)
                onDismiss()
            }
            is ComposeContract.Effect.Error -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    val publicLabel = tr("compose.public")
    val followersLabel = tr("compose.followers")
    val privateLabel = tr("compose.private")
    val autoTopicLabel = tr("compose.autoTopic")
    val featuredCategories = PostCategory.featured
    val categoryLabels = featuredCategories.map { it to tr("topic.${it.slug}") }

    ComposerSheetScaffold(
        title = tr("compose.title"),
        cancelLabel = tr("replyModal.cancel"),
        onCancel = onDismiss,
        actionLabel = if (state.isPosting) tr("compose.posting") else tr("compose.publish"),
        actionEnabled = state.canPost && !imagePicker.isBusy,
        onAction = { viewModel.onIntent(ComposeContract.Intent.Submit) },
        skipPartiallyExpanded = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            ComposerTextField(
                value = state.body,
                onValueChange = { viewModel.onIntent(ComposeContract.Intent.BodyChanged(it)) },
                placeholder = tr("compose.placeholder"),
                textStyle = OnvoFont.title3,
                enabled = !state.isPosting,
                autofocus = true,
                minLines = 4,
            )

            ComposerMediaPreview(
                image = if (state.imageBytes != null) previewBitmap else null,
                enabled = !state.isPosting,
                onRemove = {
                    previewBitmap = null
                    viewModel.onIntent(ComposeContract.Intent.ImageCleared)
                },
            )

            if (state.imageBytes == null) {
                ComposerCatalogButton(
                    selection = state.catalog,
                    enabled = !state.isPosting,
                    onOpenPicker = { showCatalogSheet = true },
                    onClear = { viewModel.onIntent(ComposeContract.Intent.CatalogCleared) },
                )
            }

            // Visibility picker matching iOS `Picker(tr("compose.visibility")) .pickerStyle(.menu)`.
            Box {
                val visibilityLabel = when (state.visibility) {
                    PostVisibility.Public -> publicLabel
                    PostVisibility.Followers -> followersLabel
                    PostVisibility.Private -> privateLabel
                }
                val visibilityIcon = when (state.visibility) {
                    PostVisibility.Public -> CupertinoIcons.globe
                    PostVisibility.Followers -> CupertinoIcons.person2
                    PostVisibility.Private -> CupertinoIcons.lock
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(OnvoRadius.sm))
                        .alpha(if (state.isPosting) 0.5f else 1f)
                        .clickable(
                            enabled = !state.isPosting,
                            role = Role.DropdownList,
                            onClick = { showVisibilityMenu = true },
                        )
                        .padding(vertical = OnvoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    Text(
                        text = tr("compose.visibility"),
                        style = OnvoFont.subheadline,
                        color = OnvoColor.secondaryLabel,
                    )
                    CupertinoIcon(
                        iconCode = visibilityIcon,
                        size = 15.dp,
                        tint = OnvoColor.brand,
                        contentDescription = null,
                    )
                    Text(
                        text = visibilityLabel,
                        style = OnvoFont.subheadline,
                        color = OnvoColor.brand,
                    )
                    CupertinoIcon(
                        iconCode = CupertinoIcons.chevronUpChevronDown,
                        size = 12.dp,
                        tint = OnvoColor.brand,
                        contentDescription = null,
                    )
                }

                val iosVisibilityItems = remember(publicLabel, followersLabel, privateLabel) {
                    listOf(
                        AdaptiveDropDownItem(
                            title = publicLabel,
                            iosIcon = UIKitImage.SystemName("globe"),
                            onClick = {
                                showVisibilityMenu = false
                                viewModel.onIntent(ComposeContract.Intent.VisibilityChanged(PostVisibility.Public))
                            },
                        ),
                        AdaptiveDropDownItem(
                            title = followersLabel,
                            iosIcon = UIKitImage.SystemName("person.2"),
                            onClick = {
                                showVisibilityMenu = false
                                viewModel.onIntent(ComposeContract.Intent.VisibilityChanged(PostVisibility.Followers))
                            },
                        ),
                        AdaptiveDropDownItem(
                            title = privateLabel,
                            iosIcon = UIKitImage.SystemName("lock"),
                            onClick = {
                                showVisibilityMenu = false
                                viewModel.onIntent(ComposeContract.Intent.VisibilityChanged(PostVisibility.Private))
                            },
                        ),
                    )
                }

                AdaptiveDropDown(
                    expanded = showVisibilityMenu,
                    onDismissRequest = { showVisibilityMenu = false },
                    iosItems = iosVisibilityItems,
                    containerColor = OnvoColor.secondarySystemBackground,
                ) {
                    listOf(
                        PostVisibility.Public to publicLabel,
                        PostVisibility.Followers to followersLabel,
                        PostVisibility.Private to privateLabel,
                    ).forEach { (visibility, label) ->
                        DropdownMenuItem(
                            text = { Text(text = label, style = OnvoFont.body, color = OnvoColor.label) },
                            onClick = {
                                showVisibilityMenu = false
                                viewModel.onIntent(ComposeContract.Intent.VisibilityChanged(visibility))
                            },
                        )
                    }
                }
            }
        }

        // Keyboard accessory bar: photo attach (when no catalog) + topic menu + char counter.
        ComposerKeyboardBar {
            if (state.catalog == null) {
                ComposerPhotoPickerButton(
                    enabled = !state.isPosting && !imagePicker.isBusy,
                    onClick = imagePicker.launch,
                )
            }

            Box {
                val activeCategoryLabel = state.category?.let { tr("topic.${it.slug}") } ?: tr("discover.topics")
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(OnvoRadius.sm))
                        .alpha(if (state.isPosting) 0.5f else 1f)
                        .clickable(
                            enabled = !state.isPosting,
                            role = Role.DropdownList,
                            onClick = { showCategoryMenu = true },
                        )
                        .padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.tag,
                        size = 16.dp,
                        tint = OnvoColor.brand,
                        contentDescription = null,
                    )
                    Text(
                        text = activeCategoryLabel,
                        style = OnvoFont.subheadline,
                        color = OnvoColor.brand,
                    )
                }

                val iosCategoryItems = remember(autoTopicLabel, categoryLabels) {
                    buildList {
                        add(
                            AdaptiveDropDownItem(
                                title = autoTopicLabel,
                                onClick = {
                                    showCategoryMenu = false
                                    viewModel.onIntent(ComposeContract.Intent.CategoryChanged(null))
                                },
                            ),
                        )
                        categoryLabels.forEach { (category, label) ->
                            add(
                                AdaptiveDropDownItem(
                                    title = label,
                                    onClick = {
                                        showCategoryMenu = false
                                        viewModel.onIntent(ComposeContract.Intent.CategoryChanged(category))
                                    },
                                ),
                            )
                        }
                    }
                }

                AdaptiveDropDown(
                    expanded = showCategoryMenu,
                    onDismissRequest = { showCategoryMenu = false },
                    iosItems = iosCategoryItems,
                    containerColor = OnvoColor.secondarySystemBackground,
                ) {
                    DropdownMenuItem(
                        text = { Text(text = autoTopicLabel, style = OnvoFont.body, color = OnvoColor.label) },
                        onClick = {
                            showCategoryMenu = false
                            viewModel.onIntent(ComposeContract.Intent.CategoryChanged(null))
                        },
                    )
                    categoryLabels.forEach { (category, label) ->
                        DropdownMenuItem(
                            text = { Text(text = label, style = OnvoFont.body, color = OnvoColor.label) },
                            onClick = {
                                showCategoryMenu = false
                                viewModel.onIntent(ComposeContract.Intent.CategoryChanged(category))
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            ComposerCharCounter(
                length = state.body.length,
                limit = state.charLimit,
                visible = state.showCharCounter,
            )
        }
    }

    if (showCatalogSheet) {
        CatalogSheet(
            onDismiss = { showCatalogSheet = false },
            onPick = { item ->
                previewBitmap = null
                viewModel.onIntent(ComposeContract.Intent.CatalogSelected(item))
            },
        )
    }
}
