package me.onvo.feature.studio.importing

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.onvo.core.format.clippedTo
import me.onvo.core.format.trimmedTo
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.studio.importing.ImportState.Details
import me.onvo.feature.studio.importing.ImportState.Files
import me.onvo.feature.studio.importing.ImportState.Target
import me.onvo.mvi.MviViewModel
import me.onvo.upload.CheckResult
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUploads
import me.onvo.upload.PickedFiles
import me.onvo.upload.UploadTarget

/** From files to a private build. The upload itself belongs to [GameUploads] and goes on without this. */
class ImportViewModel(
    private val request: ImportRequest,
    private val uploads: GameUploads,
    private val builds: BuildRepository,
    session: SessionStore,
) : MviViewModel<ImportState, ImportIntent, ImportEffect>(
        ImportState(
            canChoose = request.canChoose,
            target = request.gameId?.let { id -> builds.peek(id)?.let(Target::Existing) ?: Target.Unknown(id) } ?: Target.New,
        ),
    ) {
    private var picked: PickedFiles? = null
    private var checking: Job? = null
    private var hasOwnTitle = false

    /** Made once, so that a second try can not make a second game. */
    private var newId: String? = null

    init {
        viewModelScope.launch {
            var isFirst = true
            combine(uploads.current, session.state, ::Pair).collect { (upload, session) ->
                val before = state.value.upload
                val phase = upload?.phase
                // A finished one from before says nothing new.
                val isOld = isFirst && phase is GameUpload.Phase.Done
                isFirst = false
                if (isOld) uploads.forget()
                update { copy(upload = upload.takeIf { !isOld }, isMember = session is SessionState.Member) }
                if (isOld || phase == before?.phase) return@collect
                if (phase is GameUpload.Phase.Done) {
                    send(ImportEffect.Done(upload.project, phase.version))
                    uploads.forget()
                }
                if (phase is GameUpload.Phase.Failed && before != null) send(ImportEffect.Failed)
            }
        }
        if (request.gameId != null) readProject(request.gameId)
        request.files?.let(::read)
    }

    override fun onIntent(intent: ImportIntent) {
        when (intent) {
            is ImportIntent.Read -> read(intent.files)
            is ImportIntent.UseEntry -> picked?.let { read(it, intent.path) }
            ImportIntent.RemoveFiles -> removeFiles()
            is ImportIntent.ChooseProject -> update { copy(target = intent.project?.let(Target::Existing) ?: Target.New) }
            ImportIntent.RetryProject -> (state.value.target as? Target.Unknown)?.let { readProject(it.id) }
            is ImportIntent.Rename -> {
                hasOwnTitle = true
                edit { copy(title = intent.title.clippedTo(GameLimits.title)) }
            }
            is ImportIntent.SetCategory -> edit { copy(category = intent.category) }
            is ImportIntent.SetPlayers -> if (intent.count in GamePlan.players) edit { copy(players = intent.count) }
            is ImportIntent.SetCover -> edit { copy(cover = intent.picture) }
            ImportIntent.Send -> send()
            ImportIntent.GoOn -> uploads.goOn()
            ImportIntent.Stop -> uploads.stop()
            ImportIntent.Forget -> {
                uploads.forget()
                newId = null
            }
        }
    }

    private fun edit(change: Details.() -> Details) = update { copy(details = details.change()) }

    // Files

    private fun read(
        files: PickedFiles,
        entry: String? = null,
    ) {
        if (state.value.upload != null) return
        removeFiles()
        picked = files
        update { copy(files = Files.Checking) }
        checking =
            viewModelScope.launch {
                when (val result = uploads.check(files, entry)) {
                    is CheckResult.Ready -> {
                        val game = result.game
                        update {
                            val title = if (hasOwnTitle) details.title else game.suggestedTitle
                            copy(files = Files.Ready(game), details = details.copy(title = title))
                        }
                    }
                    is CheckResult.Refused -> {
                        update { copy(files = Files.Refused(result.fileName, result.refusal)) }
                        send(ImportEffect.Refused)
                    }
                }
            }
    }

    private fun removeFiles() {
        checking?.cancel()
        state.value.game?.let(uploads::discard)
        update { copy(files = Files.None) }
    }

    private fun readProject(id: String) {
        update { copy(target = (target as? Target.Unknown)?.copy(hasFailed = false) ?: target) }
        viewModelScope.launch {
            when (val answer = builds.project(id)) {
                is AppResult.Success -> update { copy(target = Target.Existing(answer.value)) }
                is AppResult.Failure -> update { copy(target = (target as? Target.Unknown)?.copy(hasFailed = true) ?: target) }
            }
        }
    }

    // Sending

    private fun send() {
        val shown = state.value
        val game = shown.game ?: return
        if (!shown.canSend) return
        val target =
            when (val target = shown.target) {
                is Target.Unknown -> return
                is Target.Existing -> UploadTarget.Project(target.project.id, target.project.title)
                Target.New -> {
                    val details = shown.details
                    val title = details.title.trimmedTo(GameLimits.title).ifEmpty { Strings.text("studio.new.untitled") }
                    val id = newId ?: GameID.new(title).also { newId = it }
                    val listing =
                        GameManifest(
                            title = title,
                            category = details.category,
                            online = details.players > 1,
                            capacity = details.players,
                            defaultLocale = Strings.language.value,
                        )
                    UploadTarget.NewGame(id, listing, details.cover?.bytes)
                }
            }
        uploads.start(game, target)
        // They belong to the upload now.
        update { copy(files = Files.None) }
    }

    override fun onCleared() {
        // Closing the sheet leaves an upload alone, but not files that were never sent.
        state.value.game?.let(uploads::discard)
    }
}
