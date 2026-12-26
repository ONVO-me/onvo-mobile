package me.onvo.feature.profile.edit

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
import me.onvo.core.text.Strings
import me.onvo.design.components.CountryPicker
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
                onPreview = { state.original?.let { navigator.present(Sheet.Page(address.profile(it.username))) } },
                onCountry = { picksCountry = true },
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
