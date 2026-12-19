package me.onvo.ui.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import kotlinx.coroutines.launch
import me.onvo.domain.feature.profile.User
import me.onvo.platform.storage.LocalFileReader
import me.onvo.platform.system.ImagePicker
import me.onvo.presentation.feature.settings.EditProfileEffect
import me.onvo.presentation.feature.settings.EditProfileViewModel
import me.onvo.presentation.feature.settings.EditableProfileLink
import me.onvo.presentation.feature.settings.ProfileLinkType
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.CropAspect
import me.onvo.ui.common.ImageCropper
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.SocialBrand
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.encodeImageBitmapToJpeg
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Native iOS profile editor (ports `EditProfileView` in `SettingsDetailViews.swift`):
 * centered 92dp avatar with camera badge + 1:1 `ImageCropper` + pixel-correct avatar upload,
 * displayName, firstName, 280-char capped bio with live counter, country, and inline social links
 * supporting all 16 iOS `LinkType`s (fixing iOS bug #12: `linkKeys` includes `title`).
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun ProfileEditRoot(
    onBack: () -> Unit,
    prefill: User? = null,
    viewModel: EditProfileViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val imagePicker: ImagePicker = koinInject()
    val fileReader: LocalFileReader = koinInject()
    val scope = rememberCoroutineScope()

    var croppedPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var cropCandidate by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(prefill) {
        viewModel.prefillAndLoad(prefill)
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            EditProfileEffect.Saved -> ToastCenter.success(trNow("settings.profileForm.saved"))
            is EditProfileEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    val saveLabel = tr("settings.account.save")
    val iosTrailing =
        if (state.isDirty && !state.saving) {
            listOf(UIKitUIBarButtonItem.title(title = saveLabel, onClick = { viewModel.save() }))
        } else {
            emptyList()
        }

    Box(Modifier.fillMaxSize()) {
        SettingsScaffold(
            title = tr("settings.profile.title"),
            onBack = onBack,
            iosTrailingItems = iosTrailing,
            materialActions = {
                when {
                    state.isDirty && state.saving -> {
                        AdaptiveCircularProgressIndicator(
                            modifier = Modifier.padding(end = OnvoSpacing.lg).size(20.dp),
                            color = OnvoColor.brand,
                        )
                    }
                    state.isDirty -> {
                        TextButton(onClick = { viewModel.save() }) {
                            Text(
                                text = saveLabel,
                                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                                color = OnvoColor.brand,
                            )
                        }
                    }
                    state.loading && !state.seeded -> {
                        AdaptiveCircularProgressIndicator(
                            modifier = Modifier.padding(end = OnvoSpacing.lg).size(20.dp),
                            color = OnvoColor.secondaryLabel,
                        )
                    }
                }
            },
        ) { modifier ->
            Column(
                modifier =
                    modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            ) {
                // Avatar header floating on grouped background
                AvatarEditHeader(
                    existingAvatarUrl = state.existingAvatarUrl,
                    croppedPreview = croppedPreview,
                    displayName = state.displayName,
                    onPickAvatar = {
                        scope.launch {
                            val path = imagePicker.pickFromGallery() ?: return@launch
                            val bytes = fileReader.readBytes(path) ?: return@launch
                            val decoded = decodeImageBitmapOrNull(bytes)
                            if (decoded != null) {
                                cropCandidate = decoded
                            } else {
                                ToastCenter.error(trNow("toast.networkError"))
                            }
                        }
                    },
                )

                // Name section
                SettingsGroupCard {
                    SettingsFormField(
                        value = state.displayName,
                        placeholder = tr("settings.profileForm.displayName"),
                        onValueChange = viewModel::onDisplayNameChanged,
                    )
                    SettingsRowDivider()
                    SettingsFormField(
                        value = state.firstName,
                        placeholder = tr("settings.profileForm.firstName"),
                        onValueChange = viewModel::onFirstNameChanged,
                    )
                }

                // Bio section (hard-capped at 280 chars with live counter footer)
                SettingsGroupCard(
                    header = tr("settings.profileForm.bio"),
                    footer = tr("settings.profileForm.bioCount", "count" to state.bio.length),
                ) {
                    SettingsFormField(
                        value = state.bio,
                        placeholder = tr("settings.profileForm.bio"),
                        onValueChange = viewModel::onBioChanged,
                        singleLine = false,
                        minLines = 3,
                        maxLines = 6,
                    )
                }

                // Country section
                SettingsGroupCard {
                    SettingsFormField(
                        value = state.country,
                        placeholder = tr("settings.account.country"),
                        onValueChange = viewModel::onCountryChanged,
                    )
                }

                // Inline editable social links (all 16 iOS LinkTypes)
                SettingsGroupCard(header = tr("settings.profileForm.links")) {
                    state.links.forEachIndexed { index, link ->
                        EditableSocialLinkRow(
                            link = link,
                            onTypeChange = { viewModel.updateLinkType(link.rowId, it) },
                            onUrlChange = { viewModel.updateLinkUrl(link.rowId, it) },
                            onRemove = { viewModel.removeLink(link.rowId) },
                        )
                        if (index < state.links.lastIndex) {
                            SettingsRowDivider()
                        }
                    }
                    if (state.links.isNotEmpty()) {
                        SettingsRowDivider()
                    }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClick = { viewModel.addLink() })
                                .padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    ) {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.plusCircleFill,
                            size = 20.dp,
                            tint = OnvoColor.brand,
                        )
                        Text(
                            text = tr("settings.profileForm.addLink"),
                            style = OnvoFont.body,
                            color = OnvoColor.brand,
                        )
                    }
                }

                Spacer(Modifier.height(OnvoSpacing.xl))
            }
        }

        // Full-screen 1:1 square ImageCropper overlay (matches iOS fullScreenCover)
        cropCandidate?.let { source ->
            ImageCropper(
                image = source,
                aspect = CropAspect.Square,
                targetWidth = 600,
                onCrop = { cropped ->
                    val encoded = encodeImageBitmapToJpeg(cropped, quality = 85)
                    if (encoded != null) {
                        croppedPreview = cropped
                        viewModel.onAvatarCropped(encoded)
                    } else {
                        ToastCenter.error(trNow("toast.networkError"))
                    }
                    cropCandidate = null
                },
                onCancel = { cropCandidate = null },
            )
        }
    }
}

@Composable
private fun AvatarEditHeader(
    existingAvatarUrl: String?,
    croppedPreview: ImageBitmap?,
    displayName: String,
    onPickAvatar: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = OnvoSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Box(
            modifier =
                Modifier
                    .size(92.dp)
                    .clickable(role = Role.Button, onClick = onPickAvatar),
            contentAlignment = Alignment.BottomEnd,
        ) {
            if (croppedPreview != null) {
                Image(
                    bitmap = croppedPreview,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .border(0.5.dp, OnvoColor.label.copy(alpha = 0.06f), CircleShape),
                )
            } else {
                Avatar(
                    url = existingAvatarUrl,
                    name = displayName.ifEmpty { "?" },
                    size = 92.dp,
                )
            }
            Box(
                modifier =
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(OnvoColor.brand)
                        .border(2.dp, OnvoColor.systemGroupedBackground, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.cameraFill,
                    size = 12.dp,
                    tint = Color.White,
                )
            }
        }
        Text(
            text = tr("settings.profileForm.changePhoto"),
            style = OnvoFont.footnote.copy(fontWeight = FontWeight.Medium),
            color = OnvoColor.brand,
            modifier = Modifier.clickable(role = Role.Button, onClick = onPickAvatar),
        )
    }
}

@OptIn(ExperimentalNativraUiApi::class)
@Composable
private fun EditableSocialLinkRow(
    link: EditableProfileLink,
    onTypeChange: (ProfileLinkType) -> Unit,
    onUrlChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.lg, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box {
            Row(
                modifier =
                    Modifier
                        .clickable(role = Role.DropdownList) { expanded = true }
                        .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = SocialBrand.painter(link.type.kind),
                    contentDescription = link.type.label,
                    tint = SocialBrand.glyphColor(link.type.kind),
                    modifier = Modifier.size(22.dp),
                )
                CupertinoIcon(
                    iconCode = CupertinoIcons.chevronDown,
                    size = 10.dp,
                    tint = OnvoColor.secondaryLabel,
                )
            }

            AdaptiveDropDown(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                iosItems =
                    ProfileLinkType.entries.map { candidate ->
                        AdaptiveDropDownItem(
                            title = candidate.label,
                            onClick = {
                                onTypeChange(candidate)
                                expanded = false
                            },
                        )
                    },
            ) {
                ProfileLinkType.entries.forEach { candidate ->
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                painter = SocialBrand.painter(candidate.kind),
                                contentDescription = null,
                                tint = SocialBrand.glyphColor(candidate.kind),
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        text = { Text(candidate.label, style = OnvoFont.body) },
                        onClick = {
                            onTypeChange(candidate)
                            expanded = false
                        },
                    )
                }
            }
        }

        SettingsFormField(
            value = link.url,
            placeholder = link.type.label,
            onValueChange = onUrlChange,
            modifier = Modifier.weight(1f),
            horizontalPadding = 0.dp,
            verticalPadding = 6.dp,
        )

        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(28.dp),
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.minusCircleFill,
                size = 18.dp,
                tint = OnvoColor.destructive,
                contentDescription = tr("hours.remove"),
            )
        }
    }
}

@Composable
internal fun SettingsFormField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    horizontalPadding: Dp = OnvoSpacing.lg,
    verticalPadding: Dp = 13.dp,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = OnvoFont.body,
                color = OnvoColor.placeholderText,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = OnvoFont.body.copy(color = OnvoColor.label),
            cursorBrush = SolidColor(OnvoColor.brand),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
