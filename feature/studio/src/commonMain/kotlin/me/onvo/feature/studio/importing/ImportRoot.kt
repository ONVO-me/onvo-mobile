package me.onvo.feature.studio.importing

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.Toast
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.CropShape
import me.onvo.design.media.rememberCroppedPhotoInput
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.navigation.AppTab
import me.onvo.navigation.BuildSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SignInReason
import me.onvo.platform.media.PhotoSpec
import me.onvo.upload.PickedFiles
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun ColumnScope.ImportRoot(gameId: String?) {
    val navigator = LocalNavigator.current
    // A file from another app may become a new game or a version of an old one.
    val request =
        remember {
            val file = if (gameId == null) navigator.importFile.take() else null
            ImportRequest(gameId, file?.let(::PickedFiles), canChoose = file != null)
        }
    val model = koinViewModel<ImportViewModel> { parametersOf(request) }
    val state by model.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val play = koinInject<PlayCenter>()
    val close by rememberUpdatedState(LocalSheetDismiss.current)
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    val picking = rememberFilePicking { model.onIntent(ImportIntent.Read(it)) }
    val cover =
        rememberCroppedPhotoInput(listOf(CropShape.Cover), PhotoSpec.GameImage) {
            model.onIntent(ImportIntent.SetCover(PlanPicture(it.bytes)))
        }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is ImportEffect.Done -> {
                    haptics.play(Haptic.Success)
                    val test =
                        Toast.Action(Strings.text("games.play.short")) {
                            play.open(PlayRequest(effect.game, previewVersion = effect.version))
                        }
                    toasts.success(Strings.text("studio.upload.done", "version" to effect.version), test)
                    close?.invoke()
                    // The page of the project lies below already.
                    if (gameId == null) {
                        navigator.show(BuildSection.Projects)
                        navigator.open(Route.Project(effect.game), AppTab.Build)
                    }
                }
                ImportEffect.Refused, ImportEffect.Failed -> haptics.play(Haptic.Failure)
            }
        }
    }
    ImportSheet(
        state,
        onIntent = { intent ->
            if (intent == ImportIntent.Send && !state.isMember) {
                navigator.asMember(SignInReason.Build) { model.onIntent(intent) }
            } else {
                model.onIntent(intent)
            }
        },
        picking,
        onChooseProject = { navigator.asMember(SignInReason.Build) { isChoosing = true } },
        onChooseCover = cover::pick,
    )
    if (isChoosing) {
        OnvoSheet({ isChoosing = false }, SheetStyle.Half) {
            ProjectChoiceRoot {
                model.onIntent(ImportIntent.ChooseProject(it))
                isChoosing = false
            }
        }
    }
}
