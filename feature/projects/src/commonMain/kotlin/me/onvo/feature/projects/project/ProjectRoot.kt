package me.onvo.feature.projects.project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.text.Strings
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.feature.projects.builds.HistorySheet
import me.onvo.feature.projects.builds.VersionSheet
import me.onvo.feature.projects.editors.EditorSheet
import me.onvo.feature.projects.list.ProjectsSignedOut
import me.onvo.feature.projects.release.CelebrationSheet
import me.onvo.feature.projects.release.ReleaseSheet
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun ProjectRoot(target: Route.Project) {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    if (isMember) {
        MemberProject(target, navigator)
    } else {
        OnvoPage(topBar = { OnvoTopBar("", onBack = navigator::back) }) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { ProjectsSignedOut({ navigator.asMember(SignInReason.Build) {} }) }
        }
    }
}

@Composable
private fun MemberProject(
    target: Route.Project,
    navigator: Navigator,
) {
    val model = koinViewModel<ProjectViewModel>(key = target.toString()) { parametersOf(target) }
    val state by model.state.collectAsStateWithLifecycle()
    val board = koinInject<ProjectBoard>()
    val buildSessions = koinInject<BuildSessionsLookup>()
    val places = rememberProjectPlaces()
    Effects(model, navigator, places)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.onIntent(ProjectIntent.Visible(true)) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { model.onIntent(ProjectIntent.Visible(false)) }
    ProjectScreen(
        state,
        model::onIntent,
        navigator::back,
        places = places,
        onAnalytics = { navigator.open(Route.Analytics(it)) },
        buildSessions = buildSessions,
        onOpenBuildChat = { navigator.open(Route.BuildChat(it)) },
    )
    ProjectSheets(state, model::onIntent) { board.pictureAddress(target.id, it) }
}

@Composable
private fun Effects(
    model: ProjectViewModel,
    navigator: Navigator,
    places: ProjectPlaces,
) {
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val play = koinInject<PlayCenter>()
    val clipboard = koinInject<Clipboard>()
    val share = koinInject<ShareLauncher>()
    val scope = rememberCoroutineScope()
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is ProjectEffect.Tell -> toasts.show(effect.notice)
                is ProjectEffect.Fail -> toasts.error(Strings.text(effect.failure.textKey))
                is ProjectEffect.OpenGame -> navigator.open(Route.Game(effect.id, effect.focus))
                is ProjectEffect.ShareGame -> navigator.present(Sheet.ShareGame(effect.id))
                is ProjectEffect.Copy -> {
                    clipboard.copy(effect.text)
                    toasts.success(Strings.text(effect.doneKey))
                }
                is ProjectEffect.Send -> scope.launch { share.share(effect.url) }
                is ProjectEffect.PlayPrivate -> play.open(PlayRequest(effect.id, previewVersion = effect.version))
                is ProjectEffect.AddFiles -> navigator.present(Sheet.ImportGame(effect.id))
                is ProjectEffect.ConnectAgent -> navigator.present(Sheet.HandToAgent(effect.id))
                is ProjectEffect.ScrollTo -> scope.launch { places.show(effect.place) }
                is ProjectEffect.Feel -> if (effect.isGood) haptics.success() else haptics.failure()
            }
        }
    }
}

/** Everything above the page, from the lowest sheet to the highest. */
@Composable
internal fun ProjectSheets(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
    /** The address of a picture that was picked on this phone. */
    pictureOf: (file: String) -> String?,
) {
    val close = { onIntent(ProjectIntent.CloseSheet) }
    for (sheet in state.sheets) {
        key(sheet) {
            when (sheet) {
                is ProjectSheet.Editor -> OnvoSheet(close, SheetStyle.Tall) { EditorSheet(state, onIntent, pictureOf) }
                ProjectSheet.History -> OnvoSheet(close, SheetStyle.Tall) { HistorySheet(state, onIntent) }
                is ProjectSheet.Version -> OnvoSheet(close, SheetStyle.Tall) { VersionSheet(state, onIntent) }
                ProjectSheet.Step -> OnvoSheet(close, canDismiss = state.release?.isRunning != true) { ReleaseSheet(state, onIntent) }
                ProjectSheet.Code -> OnvoSheet(close) { CodeSheet(state, onIntent) }
                ProjectSheet.Conflict -> OnvoSheet(close, canDismiss = false) { ConflictSheet(state, onIntent) }
                is ProjectSheet.Celebration -> OnvoSheet(close) { CelebrationSheet(state, onIntent) }
            }
        }
    }
    val inEditor = state.editor?.isAsking == true
    if (state.isAskingToDiscard || inEditor) {
        ConfirmDialog(
            tr("studio.edit.discard.title"),
            tr("studio.edit.discard.body"),
            tr("studio.edit.discard.confirm"),
            { onIntent(ProjectIntent.Discard(inEditor)) },
            { onIntent(ProjectIntent.KeepEditing) },
            isDestructive = true,
            cancelTitle = tr("studio.edit.discard.keep"),
        )
    }
}

/** Says that work on a project is finished. */
private fun ToastCenter.show(notice: ProjectNotice) {
    fun words(
        key: String,
        version: Int,
    ) = Strings.text(key, "version" to version)
    when (notice) {
        ProjectNotice.Saved -> success(Strings.text("studio.edit.saved"))
        is ProjectNotice.LinkLive -> success(words("studio.link.done", notice.version))
        ProjectNotice.LinkRemoved -> success(Strings.text("studio.link.removed"))
        ProjectNotice.InReview -> info(Strings.text("ui.status.inReview"))
        ProjectNotice.Approved -> success(Strings.text("studio.store.result.approved"))
        ProjectNotice.ChangesRequested -> info(Strings.text("studio.store.result.changes"))
        is ProjectNotice.Published ->
            if (notice.isUnheard) info(Strings.text("studio.store.done.unreached")) else success(words("studio.store.done", notice.version))
        ProjectNotice.Removed -> success(Strings.text("studio.store.removed"))
        is ProjectNotice.VersionArrived -> success(words("studio.build.arrived", notice.version))
        is ProjectNotice.VersionMade -> success(words("studio.build.arrived", notice.version))
        ProjectNotice.UpToDate -> info(Strings.text("studio.build.upToDate"))
    }
}
