package me.onvo.ui.feature.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitNavigationBarConfiguration
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import me.onvo.domain.repository.CatalogItem
import me.onvo.ui.common.CatalogLabel
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)
@Composable
internal fun ComposerSheetScaffold(
    title: String,
    cancelLabel: String,
    onCancel: () -> Unit,
    actionLabel: String? = null,
    actionEnabled: Boolean = false,
    onAction: (() -> Unit)? = null,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = OnvoColor.systemBackground,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val brandColor = OnvoColor.brand
    val labelColor = OnvoColor.label

    AdaptiveBottomSheet(
        onDismissRequest = onCancel,
        adaptiveSheetState = sheetState,
        containerColor = containerColor,
        contentColor = labelColor,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerColor)
                .imePadding(),
        ) {
            val iosLeading = remember(cancelLabel, onCancel) {
                listOf(UIKitUIBarButtonItem.title(title = cancelLabel, onClick = onCancel))
            }
            val iosTrailing = remember(actionLabel, actionEnabled, onAction) {
                if (actionLabel != null && onAction != null) {
                    listOf(UIKitUIBarButtonItem.title(title = actionLabel, enabled = actionEnabled, onClick = onAction))
                } else {
                    emptyList()
                }
            }
            AdaptiveTopBar(
                title = {
                    Text(
                        text = title,
                        style = OnvoFont.headline,
                        color = labelColor,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onCancel) {
                        Text(
                            text = cancelLabel,
                            style = OnvoFont.body,
                            color = brandColor,
                        )
                    }
                },
                actions = {
                    if (actionLabel != null && onAction != null) {
                        TextButton(
                            onClick = onAction,
                            enabled = actionEnabled,
                        ) {
                            Text(
                                text = actionLabel,
                                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                                color = if (actionEnabled) brandColor else OnvoColor.tertiaryLabel,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = containerColor,
                    titleContentColor = labelColor,
                ),
                iosTitle = title,
                iosLeadingItems = iosLeading,
                iosTrailingItems = iosTrailing,
                iosConfiguration = UIKitNavigationBarConfiguration(
                    prefersLargeTitles = false,
                    isTranslucent = true,
                    titleColor = labelColor,
                    tintColor = brandColor,
                ),
            )
            HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            content()
        }
    }
}

@Composable
internal fun ComposerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle = OnvoFont.title3,
    enabled: Boolean = true,
    autofocus: Boolean = true,
    minLines: Int = 3,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autofocus) {
        if (autofocus) {
            focusRequester.requestFocus()
        }
    }
    val resolvedStyle = textStyle.autoDirection().copy(
        color = OnvoColor.label,
        textAlign = TextAlign.Start,
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        textStyle = resolvedStyle,
        cursorBrush = SolidColor(OnvoColor.brand),
        minLines = minLines,
        maxLines = maxLines,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        decorationBox = { innerTextField ->
            Box(modifier = Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(color = OnvoColor.placeholderText),
                    )
                }
                innerTextField()
            }
        },
    )
}

/**
 * Matches iOS `MediaPreview`: 180 pt cropped image preview with a top-trailing
 * `xmark.circle.fill` remove button.
 */
@Composable
internal fun ComposerMediaPreview(
    image: ImageBitmap?,
    onRemove: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (image == null) return
    val shape = RoundedCornerShape(OnvoRadius.lg)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(shape),
    ) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = tr("replyModal.removeMedia"),
                    onClick = onRemove,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.xmarkCircleFill,
                size = 24.dp,
                tint = Color.White,
                contentDescription = tr("replyModal.removeMedia"),
            )
        }
    }
}

/**
 * Matches iOS `CatalogButton`: opens [CatalogSheet] when tapped; renders [CatalogLabel] +
 * trailing clear button when a catalog item is attached.
 */
@Composable
internal fun ComposerCatalogButton(
    selection: CatalogItem?,
    enabled: Boolean,
    onOpenPicker: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        if (selection != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onOpenPicker),
            ) {
                CatalogLabel(
                    title = selection.title,
                    subtitle = selection.subtitle,
                    artworkUrl = selection.artworkUrl,
                )
            }
            IconButton(
                onClick = onClear,
                enabled = enabled,
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.xmarkCircleFill,
                    size = 20.dp,
                    tint = OnvoColor.secondaryLabel,
                    contentDescription = tr("replyModal.removeMedia"),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(OnvoRadius.sm))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onOpenPicker)
                    .padding(vertical = OnvoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.tvMusicNote,
                    size = 18.dp,
                    tint = OnvoColor.brand,
                    contentDescription = null,
                )
                Text(
                    text = tr("media.catalog"),
                    style = OnvoFont.subheadline,
                    color = OnvoColor.brand,
                )
            }
        }
    }
}

/**
 * Photo attachment icon button matching iOS `MediaPickerButton` (`photo.badge.plus`, 22 pt, brand).
 */
@Composable
internal fun ComposerPhotoPickerButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
    ) {
        CupertinoIcon(
            iconCode = CupertinoIcons.photoOnRectangle,
            size = 22.dp,
            tint = if (enabled) OnvoColor.brand else OnvoColor.tertiaryLabel,
            contentDescription = tr("compose.attachPhoto"),
        )
    }
}

/**
 * Accessory toolbar pinned above the software keyboard (matching iOS `ToolbarItemGroup(placement: .keyboard)`).
 */
@Composable
internal fun ComposerKeyboardBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OnvoColor.secondarySystemBackground)
                .heightIn(min = 48.dp)
                .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            content = content,
        )
    }
}

/**
 * Character counter shown when approaching or exceeding [limit]. Turns destructive red when
 * over limit and displays a localized warning message when exceeded.
 */
@Composable
internal fun ComposerCharCounter(
    length: Int,
    limit: Int,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val isOver = length > limit
    val counterColor = if (isOver) OnvoColor.destructive else OnvoColor.secondaryLabel
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
    ) {
        if (isOver) {
            Text(
                text = tr("compose.charLimitExceeded", "limit" to limit),
                style = OnvoFont.caption1,
                color = OnvoColor.destructive,
            )
            Spacer(Modifier.width(OnvoSpacing.xs))
        }
        Text(
            text = "$length/$limit",
            style = OnvoFont.caption1.copy(
                fontWeight = if (isOver) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = counterColor,
        )
    }
}
