package me.onvo.feature.profile.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.PlanReason
import me.onvo.core.text.AppLocale
import me.onvo.core.text.Strings
import me.onvo.design.components.ActionRow
import me.onvo.design.components.CountryPicker
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.CropShape
import me.onvo.design.media.rememberCroppedPhotoInput
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.profile.edit.EditProfileContract.Effect
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.Target
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Sheet
import me.onvo.platform.media.PhotoSpec
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Everything about the own profile on one page.
 *
 * @param onClose leaves the sheet or the page it is on.
 */
@Composable
fun EditProfileRoot(onClose: () -> Unit) {
    val viewModel = koinViewModel<EditProfileViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val address = koinInject<PublicAddress>()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    var asksToLeave by remember { mutableStateOf(false) }
    var picksCountry by rememberSaveable { mutableStateOf(false) }
    var picksLanguage by rememberSaveable { mutableStateOf(false) }
    var limit by remember { mutableStateOf<PlanReason?>(null) }

    val photo =
        rememberCroppedPhotoInput(listOf(CropShape.Round), PhotoSpec.Avatar) {
            viewModel.onIntent(Intent.Use(Target.Photo, it.bytes))
        }
    val cover =
        rememberCroppedPhotoInput(listOf(CropShape.Header), PhotoSpec.Header) {
            viewModel.onIntent(Intent.Use(Target.Cover, it.bytes))
        }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                Effect.Saved -> {
                    haptics.success()
                    toasts.success(Strings.text("settings.profileForm.saved"))
                    onClose()
                }
                Effect.SaveFailed -> haptics.failure()
                Effect.PinFailed -> toasts.error(Strings.text("editProfile.cover.pinError"))
                is Effect.LimitReached -> limit = effect.reason
            }
        }
    }

    val leave = { if (state.hasChanges) asksToLeave = true else onClose() }
    EditProfileScreen(
        state = state,
        onIntent = viewModel::onIntent,
        doors =
            EditDoors(
                onClose = leave,
                onPickPhoto = photo::pick,
                onTakePhoto = if (photo.hasCamera) photo::takePhoto else null,
                onPickCover = cover::pick,
                onCountry = { picksCountry = true },
                onProfileLanguage = { picksLanguage = true },
                publicUrl = address::profile,
            ),
    )
    if (asksToLeave) {
        ConfirmDialog(
            title = tr("editProfile.discard.title"),
            message = null,
            confirmTitle = tr("editProfile.discard.action"),
            onConfirm = onClose,
            onDismiss = { asksToLeave = false },
            isDestructive = true,
            cancelTitle = tr("editProfile.discard.keep"),
        )
    }
    if (picksCountry) {
        OnvoSheet({ picksCountry = false }, SheetStyle.Tall) {
            SheetHeader(tr("settings.account.country"))
            CountryPicker(state.draft?.country, {
                viewModel.onIntent(Intent.Country(it))
                picksCountry = false
            })
        }
    }
    if (picksLanguage) {
        ProfileLanguagePickerSheet(
            selected = state.draft?.profileLanguage,
            onSelect = { code ->
                viewModel.onIntent(Intent.ProfileLanguage(code))
                picksLanguage = false
            },
            onDismiss = { picksLanguage = false },
        )
    }
    limit?.let { reason ->
        val isMonthly = reason == PlanReason.MonthlyUploads
        val title = tr(if (isMonthly) "membership.storage.month" else "membership.storage.full")
        OnvoDialog({ limit = null }, title) {
            Text(title, style = OnvoTheme.type.title2, color = OnvoTheme.colors.text, modifier = Modifier.semantics { heading() })
            Text(
                tr(if (isMonthly) "membership.storage.wait" else "membership.storage.free"),
                style = OnvoTheme.type.callout,
                color = OnvoTheme.colors.textSecondary,
            )
            OnvoButton(tr("common.close"), { limit = null }, kind = ButtonKind.Secondary, fullWidth = true)
        }
    }
}

@Composable
private fun ProfileLanguagePickerSheet(
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val trimmed = query.trim()
    val filtered =
        remember(trimmed) {
            if (trimmed.isEmpty()) {
                AppLocale.all
            } else {
                AppLocale.all.filter { locale ->
                    locale.nativeName.contains(trimmed, ignoreCase = true) ||
                        locale.englishName.contains(trimmed, ignoreCase = true) ||
                        locale.code.contains(trimmed, ignoreCase = true)
                }
            }
        }
    OnvoSheet(onDismiss, SheetStyle.Tall) {
        SheetHeader(tr("settings.profileForm.language"))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            SearchField(query, { query = it }, tr("search.placeholder"), onCancel = { query = "" })
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                if (trimmed.isEmpty()) {
                    item(key = "account-default") {
                        GroupedSection(isRaised = true) {
                            ActionRow(
                                title = tr("settings.profileForm.accountLanguage"),
                                onClick = { onSelect(null) },
                                accessory = if (selected == null) RowAccessory.Check else RowAccessory.None,
                            )
                        }
                    }
                }
                item(key = "locales-list") {
                    GroupedSection(isRaised = true) {
                        for (locale in filtered) {
                            ActionRow(
                                title = locale.nativeName,
                                detail = if (locale.englishName == locale.nativeName) null else locale.englishName,
                                onClick = { onSelect(locale.code) },
                                accessory = if (selected == locale.code) RowAccessory.Check else RowAccessory.None,
                            )
                        }
                    }
                }
            }
        }
    }
}
