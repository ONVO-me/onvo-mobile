package me.onvo.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.text.Strings
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.needsBuilder
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.membership.tier
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.feature.studio.chat.BuildDesk
import me.onvo.feature.studio.create.CreateActions
import me.onvo.feature.studio.create.CreateIntent
import me.onvo.feature.studio.create.CreateScreen
import me.onvo.feature.studio.create.CreateViewModel
import me.onvo.feature.studio.handoff.Handoff
import me.onvo.feature.studio.handoff.HandoffDesk
import me.onvo.feature.studio.plan.PlanEffect
import me.onvo.feature.studio.plan.PlanIntent
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.feature.studio.plan.PlanSheet
import me.onvo.feature.studio.plan.PlanViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.media.MediaFiles
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.share.ShareLauncher
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUploads
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Where a new game begins, one step behind Games: a new idea first, with Chats and Build menu in the bar. */
@Composable
internal fun BuildRoot() {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    val desk = koinInject<BuildDesk>()
    val deskState by desk.state.collectAsStateWithLifecycle()

    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = tr("shell.tab.build"),
                onBack = navigator::back,
                isLarge = false,
                actions = {
                    if (isMember) {
                        IconButton(
                            icon = OnvoIcon.Chart,
                            label = tr("studio.tab.analytics"),
                            onClick = { navigator.open(Route.Analytics(null)) },
                        )
                    }
                    if (deskState.isOn) {
                        IconButton(
                            icon = OnvoIcon.Clock,
                            label = tr("build.chats.title"),
                            onClick = { navigator.open(Route.BuildChats) },
                        )
                    }
                    BuildMenuButton()
                },
            )
        },
    ) { padding ->
        CreateRoot(padding)
    }
}

/** Embedded inside the Games tab ("Build" segment), which owns the top bar. */
@Composable
internal fun BuildEmbedded() {
    CreateRoot(PaddingValues(top = OnvoSpacing.lg))
}

/** Trailing overflow menu for Build actions (also slotted into the Games tab bar when Build is active). */
@Composable
internal fun BuildMenuButton() {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    val desk = koinInject<BuildDesk>()
    val deskState by desk.state.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }

    val asMember = { action: () -> Unit -> navigator.asMember(SignInReason.Build, action) }
    val menuItems =
        buildList {
            if (isMember) {
                add(MenuEntry(tr("studio.list.title"), OnvoIcon.Games) { navigator.open(Route.Projects) })
                add(MenuEntry(tr("build.chats.title"), OnvoIcon.Clock) { navigator.open(Route.BuildChats) })
                add(MenuEntry(tr("studio.tab.analytics"), OnvoIcon.Chart) { navigator.open(Route.Analytics(null)) })
            }
            add(
                MenuEntry(
                    tr("build.own.file"),
                    OnvoIcon.Upload,
                    startsSection = isMember,
                ) { asMember { navigator.present(Sheet.ImportGame()) } },
            )
            add(
                MenuEntry(
                    tr("build.own.agent"),
                    OnvoIcon.Sparkles,
                ) { asMember { navigator.open(Route.Settings(AppLink.SettingsSection.Agents)) } },
            )
            if (deskState.isOn) {
                add(
                    MenuEntry(
                        tr("build.own.machine"),
                        OnvoIcon.CloudCheck,
                    ) { asMember { navigator.present(Sheet.BuilderConnect()) } },
                )
            }
        }

    Box {
        IconButton(
            icon = OnvoIcon.More,
            label = tr("inbox.more"),
            onClick = { menuOpen = true },
        )
        OnvoMenu(menuOpen, { menuOpen = false }, menuItems)
    }
}

@Composable
private fun CreateRoot(padding: PaddingValues) {
    val navigator = LocalNavigator.current
    val create = koinViewModel<CreateViewModel>()
    val plan = koinViewModel<PlanViewModel>()
    val desk = koinInject<BuildDesk>()
    val membership = koinInject<MembershipRepository>()
    val toasts = LocalToasts.current
    val createState by create.state.collectAsStateWithLifecycle()
    val planState by plan.state.collectAsStateWithLifecycle()
    val deskState by desk.state.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val media = koinInject<MediaFiles>()
    val reduceMotion = LocalReduceMotion.current
    var isPickingGame by rememberSaveable { mutableStateOf(false) }
    var isAskingToStartOver by rememberSaveable { mutableStateOf(false) }
    var isStartingBuild by remember { mutableStateOf(false) }
    val photos =
        rememberPhotoPicker { chosen ->
            scope.launch {
                val photo = media.preparePhoto(chosen.first(), PhotoSpec.Message).getOrNull()
                plan.onIntent(PlanIntent.AddPicture(photo?.let { PlanPicture(it.bytes) }))
            }
        }

    LifecycleResumeEffect(create) {
        create.onIntent(CreateIntent.Appear)
        plan.onIntent(PlanIntent.LookForProject)
        scope.launch { desk.load(again = membership.tier == Membership.Creator) }
        onPauseOrDispose { plan.onIntent(PlanIntent.KeepNow) }
    }
    PlanEffects(plan)
    LaunchedEffect(navigator, planState.isLoaded) {
        if (!planState.isLoaded) return@LaunchedEffect
        navigator.remix.value.collect { game ->
            if (game == null) return@collect
            navigator.remix.take()
            plan.onIntent(PlanIntent.Remix(GamePlan.Reference(game)))
            scroll.scrollTo(0)
        }
    }

    val asMember = { action: () -> Unit -> navigator.asMember(SignInReason.Build, action) }
    val startBuildChat = {
        asMember {
            if (!isStartingBuild) {
                isStartingBuild = true
                scope.launch {
                    try {
                        if (!desk.isOn) desk.load(again = true)
                        if (!desk.isOn) {
                            if (membership.tier != Membership.Creator) {
                                navigator.present(Sheet.Membership(AppLink.Plan.Creator, MembershipTopic.Builder))
                            } else {
                                toasts.error(Strings.text("build.closed"))
                            }
                            return@launch
                        }
                        when (val started = desk.start(planState.plan.idea, planState.picture?.bytes, planState.plan.reference)) {
                            is AppResult.Success -> {
                                plan.onIntent(PlanIntent.StartOver)
                                navigator.open(Route.BuildChat(started.value.id))
                            }
                            is AppResult.Failure -> {
                                when {
                                    started.error.needsBuilder -> navigator.present(Sheet.BuilderConnect(isIdeaWaiting = true))
                                    membership.tier != Membership.Creator ->
                                        navigator.present(Sheet.Membership(AppLink.Plan.Creator, MembershipTopic.Builder))
                                    else -> toasts.error(started.error.refusal?.message ?: Strings.text("common.error"))
                                }
                            }
                        }
                    } finally {
                        isStartingBuild = false
                    }
                }
            }
        }
    }
    CreateScreen(
        state = createState,
        plan = planState,
        deskState = deskState,
        stateOfSession = desk::stateOf,
        onIntent = { intent ->
            create.onIntent(intent)
            if (intent == CreateIntent.Refresh) scope.launch { desk.load(again = true) }
        },
        onPlan = plan::onIntent,
        actions =
            CreateActions(
                onGame = { isPickingGame = true },
                onPicture = photos::pick,
                onStartOver = { isAskingToStartOver = true },
                onOpenChat = { id -> navigator.open(Route.BuildChat(id)) },
                onOpenAllChats = { navigator.open(Route.BuildChats) },
                onStartBuild = startBuildChat,
                onPicked = { scope.launch { if (reduceMotion) scroll.scrollTo(0) else scroll.animateScrollTo(0) } },
            ),
        padding = padding,
        scroll = scroll,
    ) { Notices(createState.isMember, navigator) }

    if (planState.step != null) {
        OnvoSheet({ plan.onIntent(PlanIntent.Close) }, SheetStyle.Tall) {
            PlanSheet(planState) { intent ->
                // A brief belongs to nobody. A draft and an agent need an account.
                if (intent == PlanIntent.Send || intent == PlanIntent.Draft) asMember { plan.onIntent(intent) } else plan.onIntent(intent)
            }
        }
    }
    if (isPickingGame) {
        GamePicker(
            onPick = { plan.onIntent(PlanIntent.Remix(GamePlan.Reference(it))) },
            onDismiss = { isPickingGame = false },
            allowsRooms = false,
        )
    }
    if (isAskingToStartOver) {
        ConfirmDialog(
            title = tr("studio.create.startOver.title"),
            message = tr("studio.create.startOver.body"),
            confirmTitle = tr("studio.create.startOver"),
            onConfirm = {
                isAskingToStartOver = false
                haptics.play(Haptic.Thud)
                plan.onIntent(PlanIntent.StartOver)
            },
            onDismiss = { isAskingToStartOver = false },
            isDestructive = true,
        )
    }
}

/** What waits above the idea: a file from another app, or an upload that goes on. */
@Composable
private fun Notices(
    isMember: Boolean,
    navigator: Navigator,
) {
    val file by navigator.importFile.value.collectAsStateWithLifecycle()
    val uploads = koinInject<GameUploads>()
    val upload by uploads.current.collectAsStateWithLifecycle()
    val play = koinInject<PlayCenter>()
    LaunchedEffect(file, isMember) {
        // The sheet takes the file. A running upload is shown first, and the file waits behind it.
        if (file != null && isMember) navigator.present(Sheet.ImportGame())
    }
    Column {
        AnimatedVisibility(file != null && !isMember) {
            InfoNote(
                tr("studio.create.file.guest"),
                Modifier.readable().padding(bottom = OnvoSpacing.lg),
                icon = OnvoIcon.DocumentZip,
                tone = NoteTone.Highlight,
                actionTitle = tr("studio.list.signedOut.action"),
                onAction = { navigator.asMember(SignInReason.Build) {} },
            )
        }
        upload?.let { shown ->
            UploadCapsule(
                shown,
                onOpen = {
                    if (shown.phase is GameUpload.Phase.Done) {
                        uploads.forget()
                        navigator.open(Route.Project(shown.project))
                    } else {
                        navigator.present(Sheet.ImportGame())
                    }
                },
                onPlay = {
                    uploads.forget()
                    play.open(PlayRequest(shown.project, previewVersion = it))
                },
                Modifier.readable().padding(bottom = OnvoSpacing.lg),
            )
        }
    }
}

@Composable
private fun PlanEffects(plan: PlanViewModel) {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val sharing = koinInject<ShareLauncher>()
    val desk = koinInject<HandoffDesk>()
    LaunchedEffect(plan) {
        plan.effects.collect { effect ->
            when (effect) {
                is PlanEffect.Toast -> toasts.info(Strings.text(effect.textKey))
                is PlanEffect.Share ->
                    if (!sharing.share(effect.text, effect.title, effect.picture?.bytes)) toasts.error(Strings.text("common.error"))
                is PlanEffect.HandOver -> {
                    desk.put(Handoff(effect.briefing, plan.state.value.picture))
                    navigator.present(Sheet.HandToAgent(effect.briefing.game))
                }
                is PlanEffect.OpenProject -> {
                    haptics.play(Haptic.Success)
                    navigator.open(Route.Project(effect.game))
                }
                PlanEffect.Failed -> haptics.play(Haptic.Failure)
            }
        }
    }
}
