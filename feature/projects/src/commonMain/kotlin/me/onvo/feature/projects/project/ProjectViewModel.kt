package me.onvo.feature.projects.project

import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.result.fold
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.play.PlayStage
import me.onvo.feature.projects.editors.EditorWork
import me.onvo.feature.projects.list.sharedId
import me.onvo.feature.projects.release.Audience
import me.onvo.feature.projects.release.Release
import me.onvo.feature.projects.release.ReleaseState
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.Route

/** One project page with its editors, versions and releases. */
class ProjectViewModel(
    private val target: Route.Project,
    private val models: ProjectModels,
    board: ProjectBoard,
    private val isOnline: StateFlow<Boolean>,
    private val stage: StateFlow<PlayStage>,
    /** The public address of a game or a play link. */
    private val address: (id: String) -> String,
) : MviViewModel<ProjectState, ProjectIntent, ProjectEffect>(ProjectState(id = target.id, isOnline = isOnline.value)) {
    private val model = models.open(target.id)
    private val isVisible = MutableStateFlow(false)
    private var running: Job? = null
    private val now: ProjectState get() = state.value

    private val editors =
        EditorWork(
            model = model,
            board = board,
            scope = viewModelScope,
            editor = { now.editor },
            update = { change -> update { copy(editor = editor?.let(change)) } },
            onEnd = { closeSheet() },
            feel = { send(ProjectEffect.Feel(it)) },
        )

    init {
        take(model.state.value)
        viewModelScope.launch { model.state.collect(::take) }
        viewModelScope.launch { model.notices.collect(::tell) }
        viewModelScope.launch { model.load() }
        viewModelScope.launch {
            isOnline.collect { update { copy(isOnline = it) } }
        }
        viewModelScope.launch { isOnline.drop(1).collect { if (it) model.reload() } }
        viewModelScope.launch { watch() }
        viewModelScope.launch { arrive() }
    }

    override fun onCleared() {
        models.close(model)
    }

    private fun take(next: ProjectModelState) {
        val hasNewConflict = next.conflict != null && now.model.conflict == null
        update { copy(model = next, linkUrl = next.project?.link?.let { address(it.id) }) }
        // The answer matters before anything else, so it takes the place of an open editor.
        if (hasNewConflict) setSheets(listOf(ProjectSheet.Conflict))
    }

    private fun tell(notice: ProjectNotice) {
        val isInStore = notice is ProjectNotice.Published && !notice.isUnheard
        if (isInStore && isFirstRelease) {
            isFirstRelease = false
            setSheets(listOf(ProjectSheet.Celebration(notice.version)))
        } else {
            send(ProjectEffect.Tell(notice))
        }
    }

    private var isFirstRelease = false

    /** Looks for news while somebody looks at the page. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun watch() {
        val isWatching =
            combine(isVisible, isOnline, stage) { visible, online, stage -> visible && online && stage != PlayStage.FullScreen }
        val page = model.state.map { Triple(it.project?.live, it.project?.link != null, it.phase == ProjectModelState.Phase.Missing) }
        // It starts over when the game goes live, and not only half a minute later.
        combine(isWatching, page) { isOn, page -> isOn to page }.distinctUntilChanged().collectLatest { (isOn, page) ->
            if (!isOn || page.third) return@collectLatest
            coroutineScope {
                launch { model.watchAgents() }
                launch { model.watchNumbers() }
            }
        }
    }

    /** Does once what the link asked for. */
    private suspend fun arrive() {
        if (target.section == null && target.version == null) return
        val project = model.state.first { it.project != null }.project ?: return
        // The page opens first, so that people see where they are.
        delay(ARRIVAL)
        val version = target.version
        if (version != null && version in 1..project.latest) return open(ProjectSheet.Version(version))
        val place =
            when (target.section) {
                AppLink.ProjectSection.Link -> ProjectPlace.Link
                AppLink.ProjectSection.Review -> ProjectPlace.Store
                AppLink.ProjectSection.Builds -> ProjectPlace.Builds
                AppLink.ProjectSection.Artwork, AppLink.ProjectSection.Settings -> ProjectPlace.Page
                null -> return
            }
        send(ProjectEffect.ScrollTo(place))
        if (target.section == AppLink.ProjectSection.Artwork) open(ProjectSheet.Editor(EditorKind.Artwork))
    }

    override fun onIntent(intent: ProjectIntent) {
        when (intent) {
            is ProjectIntent.Visible -> {
                isVisible.value = intent.isVisible
                if (!intent.isVisible) model.keepNow()
            }
            ProjectIntent.Refresh ->
                viewModelScope.launch {
                    update { copy(isRefreshing = true) }
                    model.reload()
                    update { copy(isRefreshing = false) }
                    model.readNumbers()
                }
            ProjectIntent.RefreshVersions -> viewModelScope.launch { model.refreshVersions() }
            ProjectIntent.Retry -> viewModelScope.launch { model.load() }
            ProjectIntent.TakeStep -> takeStep()
            ProjectIntent.Preview -> now.project?.let { playVersion(it.latest) }
            ProjectIntent.Share -> now.project?.sharedId?.let { leaveFor(ProjectEffect.ShareGame(it)) }
            ProjectIntent.OpenGame -> now.project?.sharedId?.let { leaveFor(ProjectEffect.OpenGame(it)) }
            ProjectIntent.CopyLink -> now.linkUrl?.let { send(ProjectEffect.Copy(it, "studio.link.copied")) }
            ProjectIntent.SendLink -> now.linkUrl?.let { send(ProjectEffect.Send(it)) }
            ProjectIntent.OpenLink -> now.project?.link?.let { leaveFor(ProjectEffect.OpenGame(it.id)) }
            ProjectIntent.CopyId -> send(ProjectEffect.Copy(target.id, "projects.id.copied"))
            is ProjectIntent.CopyChecksum -> send(ProjectEffect.Copy(intent.checksum, "studio.build.checksum.copied"))
            is ProjectIntent.OpenStore -> leaveFor(ProjectEffect.OpenGame(target.id, intent.focus))
            ProjectIntent.AddFiles -> afterSaving { send(ProjectEffect.AddFiles(target.id)) }
            ProjectIntent.OpenAgent -> afterSaving { send(ProjectEffect.ConnectAgent(target.id)) }
            is ProjectIntent.Open -> open(intent.sheet)
            ProjectIntent.CloseSheet -> askToClose()
            is ProjectIntent.OpenRelease -> openRelease(intent.release)
            is ProjectIntent.Repair -> repair(intent.issue)
            ProjectIntent.Save -> work { model.writer.save() }
            ProjectIntent.AskToDiscard -> update { copy(isAskingToDiscard = true) }
            ProjectIntent.KeepEditing -> {
                editors.keepEditing()
                update { copy(isAskingToDiscard = false) }
            }
            is ProjectIntent.Discard -> {
                if (intent.inEditor) return editors.discard()
                update { copy(isAskingToDiscard = false) }
                viewModelScope.launch { model.discard() }
            }
            ProjectIntent.KeepMine ->
                settle {
                    model.keepMine()
                    model.writer.save()
                }
            ProjectIntent.LoadTheirs ->
                settle {
                    model.discard()
                    null
                }
            ProjectIntent.SaveEditor -> editors.save()
            is ProjectIntent.Change -> editors.change(intent.change)
            is ProjectIntent.ShowLanguage -> editors.show(intent.language)
            ProjectIntent.RemoveTranslation -> editors.removeTranslation()
            is ProjectIntent.ShowAdvanced -> editors.showAdvanced(intent.isShown)
            is ProjectIntent.AddPictures -> editors.addPictures(intent.replacing, intent.read)
            is ProjectIntent.MovePicture -> editors.movePicture(intent.id, intent.to)
            is ProjectIntent.RemovePicture -> editors.removePicture(intent.id)
            ProjectIntent.UndoPictures -> editors.undo()
            is ProjectIntent.BuildShown -> model.loadMoreBuilds(intent.build)
            ProjectIntent.LoadMoreBuilds -> model.loadMoreBuilds()
            ProjectIntent.RetryBuilds -> viewModelScope.launch { model.reload() }
            ProjectIntent.RetryVersion -> now.version?.let { readVersion(it.number) }
            is ProjectIntent.PlayVersion -> playVersion(intent.number)
            is ProjectIntent.Review -> review(intent.number)
            is ProjectIntent.RestartPlayers -> update { copy(release = release?.copy(restarts = intent.restarts)) }
            ProjectIntent.RecountPlayers -> recount()
            ProjectIntent.RunRelease -> runRelease()
        }
    }

    // The page

    private fun takeStep() {
        when (now.model.nextStep) {
            Project.NextStep.AddBuild -> onIntent(ProjectIntent.AddFiles)
            Project.NextStep.FixReview, Project.NextStep.UpdateStore -> send(ProjectEffect.ScrollTo(ProjectPlace.Store))
            Project.NextStep.CreateLink, Project.NextStep.UpdateLink -> openRelease(Release.Link)
            Project.NextStep.Share -> onIntent(ProjectIntent.Share)
            null -> Unit
        }
    }

    /** What everybody can play opens on its public page. A private version runs alone. */
    private fun playVersion(number: Int) {
        if (number < 1) return
        leaveFor(
            if (now.project?.live == number) ProjectEffect.OpenGame(target.id) else ProjectEffect.PlayPrivate(target.id, number),
        )
    }

    private fun leaveFor(effect: ProjectEffect) {
        setSheets(emptyList())
        send(effect)
    }

    /** An import and an agent work with what the server has. */
    private fun afterSaving(next: () -> Unit) {
        if (!now.canWrite) return
        viewModelScope.launch {
            val failure = if (now.model.hasEdits) model.writer.save() else null
            when (failure) {
                null -> {
                    setSheets(emptyList())
                    next()
                }
                // It opens a sheet of its own.
                ProjectFailure.Conflict -> Unit
                else -> send(ProjectEffect.Fail(failure))
            }
        }
    }

    private fun work(steps: suspend () -> ProjectFailure?) {
        if (running?.isActive == true) return
        running =
            viewModelScope.launch {
                val failure = steps()
                if (failure != null && failure != ProjectFailure.Conflict) send(ProjectEffect.Fail(failure))
            }
    }

    // Sheets

    private fun open(sheet: ProjectSheet) {
        when (sheet) {
            is ProjectSheet.Editor -> openEditor(sheet.kind)
            is ProjectSheet.Version -> {
                push(sheet)
                update { copy(version = VersionState(sheet.number)) }
                readVersion(sheet.number)
            }
            else -> push(sheet)
        }
    }

    private fun openEditor(
        kind: EditorKind,
        language: ListingLanguage? = null,
    ) {
        val edits = now.model.edits ?: return
        update { copy(editor = EditorState(kind, start = edits, language = language ?: edits.form.mainLanguage)) }
        // An editor is never above another sheet: closing it leads back to the page.
        setSheets(listOf(ProjectSheet.Editor(kind)))
    }

    private fun push(sheet: ProjectSheet) = setSheets(now.sheets.filterNot { it == sheet } + sheet)

    /** The answer to a swipe, the back button and the cross. */
    private fun askToClose() {
        when (now.sheets.lastOrNull()) {
            is ProjectSheet.Editor -> if (now.isEditorDirty || now.model.work != null) editors.askToClose() else closeSheet()
            ProjectSheet.Step -> if (now.release?.isRunning != true) closeSheet()
            // The person has to decide.
            ProjectSheet.Conflict -> Unit
            else -> closeSheet()
        }
    }

    private fun closeSheet() = setSheets(now.sheets.dropLast(1))

    private fun setSheets(sheets: List<ProjectSheet>) {
        update {
            copy(
                sheets = sheets.toImmutableList(),
                editor = editor.takeIf { sheets.any { it is ProjectSheet.Editor } },
                version = version.takeIf { sheets.any { it is ProjectSheet.Version } },
                release = release.takeIf { ProjectSheet.Step in sheets },
                conflictFailure = conflictFailure.takeIf { ProjectSheet.Conflict in sheets },
            )
        }
        if (now.editor == null) editors.stop()
        model.isInterrupted = sheets.isNotEmpty()
    }

    private fun repair(issue: GameReview.Issue) {
        when (issue.field) {
            "cover" -> openEditor(EditorKind.Artwork)
            "bundle", "archive" -> onIntent(ProjectIntent.AddFiles)
            else -> openEditor(EditorKind.Details, ListingLanguage.of(issue.language))
        }
    }

    /** Ends the question which of two listings counts. */
    private fun settle(steps: suspend () -> ProjectFailure?) {
        if (now.model.work != null) return
        viewModelScope.launch {
            update { copy(conflictFailure = null) }
            val failure = steps()
            if (failure == null) setSheets(emptyList()) else update { copy(conflictFailure = failure) }
        }
    }

    // Versions

    private fun readVersion(number: Int) {
        update { copy(version = version?.copy(problem = null)) }
        viewModelScope.launch {
            val answer = model.build(number)
            update {
                if (version?.number != number) return@update this
                answer.fold(
                    onSuccess = { copy(version = version.copy(build = it)) },
                    onFailure = { copy(version = version.copy(problem = ProjectFailure.of(it))) },
                )
            }
        }
    }

    private fun review(number: Int?) {
        if (!now.canWrite || (number == null && now.model.hasEdits)) return
        update { copy(storeFailure = null, version = version?.copy(failure = null)) }
        viewModelScope.launch {
            val failure = model.writer.review(number) ?: return@launch
            send(ProjectEffect.Feel(isGood = false))
            if (now.version !=
                null
            ) {
                update { copy(version = version?.copy(failure = failure)) }
            } else {
                update { copy(storeFailure = failure) }
            }
        }
    }

    // Releases

    private fun openRelease(release: Release) {
        update { copy(release = ReleaseState(release)) }
        push(ProjectSheet.Step)
        val number = release.number(now.model)
        if (number != null) {
            viewModelScope.launch {
                val build = (model.build(number) as? AppResult.Success)?.value ?: return@launch
                changeRelease(release) { it.copy(build = build) }
            }
        }
        if (release.replaces(now.model)) count(release)
    }

    private fun changeRelease(
        of: Release,
        change: (ReleaseState) -> ReleaseState,
    ) = update { if (release?.release == of) copy(release = change(release)) else this }

    private fun count(release: Release) {
        changeRelease(release) { it.copy(audience = Audience.Checking) }
        viewModelScope.launch {
            val audience =
                when (val answer = model.impact()) {
                    is AppResult.Failure -> Audience.Unknown
                    is AppResult.Success ->
                        when {
                            answer.value.live != now.project?.live -> Audience.Stale
                            answer.value.players == null || answer.value.rooms == null -> Audience.Unknown
                            else -> Audience.Known(answer.value)
                        }
                }
            changeRelease(release) { it.copy(audience = audience) }
        }
    }

    private fun recount() {
        val release = now.release?.release ?: return
        changeRelease(release) { it.copy(audience = Audience.Checking, failure = null) }
        viewModelScope.launch {
            model.reload()
            count(release)
        }
    }

    private fun runRelease() {
        val state = now.release ?: return
        if (!state.canRun(now.model, now.isOnline)) return
        val release = state.release
        val live = now.project?.live
        val replaces = release.replaces(now.model)
        isFirstRelease = release is Release.Publish && live == null
        changeRelease(release) { it.copy(isRunning = true, failure = null) }
        viewModelScope.launch {
            val writer = model.writer
            val failure =
                when (release) {
                    Release.Link -> writer.goLive()
                    is Release.LinkVersion -> writer.setLink(release.version)
                    Release.RemoveLink -> writer.removeLink()
                    is Release.Publish -> writer.publish(release.version, live, restartsPlayers = replaces && state.restarts)
                    Release.Unpublish -> writer.removeFromStore()
                    is Release.Reuse -> writer.reuse(release.version)
                }
            send(ProjectEffect.Feel(isGood = failure == null))
            if (failure == null) {
                // The celebration may have taken its place already.
                if (now.release?.release == release) closeSheet()
            } else {
                isFirstRelease = false
                changeRelease(release) {
                    it.copy(
                        isRunning = false,
                        failure = failure,
                        audience =
                            if (failure ==
                                ProjectFailure.LiveChanged
                            ) {
                                Audience.Stale
                            } else {
                                it.audience
                            },
                    )
                }
            }
        }
    }

    private companion object {
        const val ARRIVAL = 450L
    }
}
