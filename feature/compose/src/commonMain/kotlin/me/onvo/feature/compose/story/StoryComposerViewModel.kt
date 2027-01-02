package me.onvo.feature.compose.story

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.PastedGame
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.media.VideoFile
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StoryPlaces
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StorySize
import me.onvo.feature.compose.logic.SavedGame
import me.onvo.feature.compose.outbox.StoryOutbox
import me.onvo.feature.compose.picture.decodePicture
import me.onvo.feature.compose.picture.encodeJpeg
import me.onvo.feature.compose.picture.encodePng
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.store.isDraft
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.Handover
import me.onvo.navigation.ShareKind
import me.onvo.navigation.StoryDraft
import me.onvo.platform.media.PlatformMedia

/** Loads the cover of a sticker, so that it can be drawn into the picture. */
fun interface CoverLoader {
    suspend fun load(url: String): ImageBitmap?
}

/**
 * A new story while it is made. Each kind keeps its work when the person looks at another one. The
 * [outbox] sends the finished pictures after the composer closed.
 */
class StoryComposerViewModel(
    private val shelf: Shelf<SavedStory>,
    private val outbox: StoryOutbox,
    private val stories: StoriesRepository,
    private val games: GamesRepository,
    private val session: SessionStore,
    private val covers: CoverLoader,
    private val reopened: Handover<String>,
    private val afterwards: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val uploads: UploadsRepository? = null,
) : MviViewModel<StoryState, StoryIntent, StoryEffect>(StoryState()) {
    private var id = Shelf.newId()
    private var hasStarted = false
    private var isOver = false
    private var given = SavedStory()
    private var kept: SavedStory? = null

    /** The photo that [StoryState.photo] shows. */
    private var shown: String? = null

    private var saving: Job? = null
    private var decoding: Job? = null
    private var replacing: Job? = null
    private var following: Job? = null

    /** One large photo after the other, or the memory would not do. */
    private val table = Mutex()

    init {
        viewModelScope.launch {
            combine(session.state, stories.tray) { now, tray ->
                val member = now.member
                val own =
                    tray
                        .rings(member?.id)
                        .own
                        ?.stories
                        .orEmpty()
                val isPlus = member?.permissions?.isPlus == true
                Pair(
                    Triple(
                        member?.author,
                        own.lastOrNull(),
                        StoryPlaces(own.size, if (isPlus) PLUS_PLACES else 1, if (isPlus) PLUS_DAYS else null),
                    ),
                    isPlus,
                )
            }.collect { (triple, isPlus) ->
                val (me, live, places) = triple
                update {
                    copy(
                        me = me ?: this.me,
                        live = live,
                        places = places,
                        isPlus = isPlus,
                        days = days.coerceIn(1, places.days ?: 1),
                    )
                }
            }
        }
        viewModelScope.launch { stories.refresh() }
    }

    override fun onIntent(intent: StoryIntent) {
        when (intent) {
            is StoryIntent.Open -> open(intent.draft)
            is StoryIntent.ChooseKind -> change { copy(kind = intent.kind, problem = null) }
            is StoryIntent.Write -> write(intent.text)
            is StoryIntent.AddPhotos -> add(intent.photos)
            is StoryIntent.AddVideo -> addVideo(intent.uri)
            is StoryIntent.CutClip -> cutClip(intent.start, intent.end)
            is StoryIntent.ReplacePhoto -> replace(intent.photo)
            is StoryIntent.SelectPhoto -> {
                change { copy(roll = roll.select(intent.id), textEdition = textEdition + 1) }
                showCurrent()
            }
            is StoryIntent.RemovePhoto -> removePhoto(intent.id)
            is StoryIntent.MovePhoto -> change { copy(roll = roll.move(intent.id, intent.place), problem = null) }
            is StoryIntent.Frame -> frame(intent)
            is StoryIntent.SetFits -> change { copy(roll = roll.change { copy(fits = intent.fits, place = null) }) }
            is StoryIntent.SetPlacement -> setPlacement(intent.place)
            StoryIntent.ToggleWholePhoto -> toggleWholePhoto()
            is StoryIntent.PutSticker -> {
                decorate { with(intent.sticker) }
                loadCovers()
            }
            is StoryIntent.RaiseSticker -> decorate { raised(intent.id) }
            is StoryIntent.RemoveSticker -> decorate { without(intent.id) }
            is StoryIntent.SetInk -> decorate { copy(ink = intent.ink) }
            is StoryIntent.PickGame -> pick(intent.ref)
            StoryIntent.RemoveGame -> removeGame()
            is StoryIntent.ShareGameAs -> change { copy(game = game?.copy(kind = intent.kind), problem = null) }
            is StoryIntent.UseShot -> change { copy(game = game?.copy(shot = intent.index, image = intent.image ?: game.image)) }
            is StoryIntent.ChooseBackground -> change { copy(background = intent.background) }
            is StoryIntent.ChooseDays -> change { copy(days = intent.days.coerceIn(1, places.days ?: 1)) }
            StoryIntent.StartOver -> startOver()
            is StoryIntent.Share -> share(intent.painter)
            is StoryIntent.ReplaceLive -> {
                update { copy(asksAboutReplacing = false) }
                finish(intent.painter, replaces = state.value.live?.id)
            }
            StoryIntent.KeepLive -> update { copy(asksAboutReplacing = false) }
            StoryIntent.DismissProblem -> update { copy(problem = null) }
            StoryIntent.Leave -> leave()
            StoryIntent.SaveAndLeave -> close()
            StoryIntent.DiscardAndLeave -> discard()
            StoryIntent.KeepEditing -> update { copy(asksAboutLeaving = false) }
            StoryIntent.Pause -> saveNow()
        }
    }

    /** The file of a photo in the row. */
    fun path(photo: String): String = shelf.path(photo)

    // Start

    private fun open(draft: StoryDraft) {
        if (hasStarted) return
        hasStarted = true
        viewModelScope.launch {
            shelf.open(session.me?.id)
            val entry = entry()
            if (entry != null) show(entry)
            saved[ENTRY] = id
            val game = draft.gameId
            // After the system ended the app, the card is in the draft already, maybe with changes.
            if (game != null && saved.get<Boolean>(GIVEN) != true) {
                val room = draft.room
                val kind = if (room != null) GameShareKind.Room else draft.kind.toDomain()
                val ref = games.peek(game)?.let { GameRef.of(it, kind, room?.id) } ?: GameRef(game, kind, room = room?.id)
                update { copy(kind = SavedStory.Kind.Game, game = ref) }
                saved[GIVEN] = true
            }
            if (entry == null) given = content
            update { copy(isLoading = false) }
            follow()
        }
    }

    /** The last draft, or a story that did not get through. */
    private fun entry(): Saved<SavedStory>? {
        reopened.take()?.let { wanted -> shelf[wanted]?.let { return it } }
        saved.get<String>(ENTRY)?.let { last ->
            id = last
            return shelf[last]
        }
        return shelf.entries.value.firstOrNull { it.isDraft || it.status is Status.Failed }
    }

    private fun show(entry: Saved<SavedStory>) {
        id = entry.id
        val problem = (entry.status as? Status.Failed)?.let { StoryProblems.read(it.problem) }
        val story = entry.content.copy(parcel = null)
        val index = (problem as? StoryProblem.PhotoFailed)?.index
        val roll =
            story.roll.photos
                .getOrNull(index ?: -1)
                ?.let { story.roll.select(it.id) } ?: story.roll
        update {
            copy(
                kind = story.kind,
                words = story.words,
                textEdition = textEdition + 1,
                game = story.game?.ref?.takeUnless { problem?.needsOtherGame == true },
                roll = roll,
                background = story.background,
                textDecor = story.decor,
                days = story.days.coerceIn(1, places.days ?: 1),
                problem = problem,
                isRestored = problem == null && !story.isEmpty,
            )
        }
        kept = content
        showCurrent()
        loadCovers()
        if (!entry.isDraft) viewModelScope.launch { shelf.put(entry.copy(status = Status.Draft, content = content)) }
    }

    // Words

    private fun write(text: String) {
        val old = state.value.caption
        if (text == old) return
        change {
            if (kind == SavedStory.Kind.Photo &&
                roll.current != null
            ) {
                copy(roll = roll.change { copy(caption = text) })
            } else {
                copy(words = text)
            }
        }
        if (state.value.kind != SavedStory.Kind.Game) return
        // A pasted address of a game is the card.
        val found =
            PastedGame.trailing(text)?.takeIf { it.game.share != null && (text.length - old.length > 1 || text.last().isWhitespace()) }
                ?: return
        update { copy(words = found.caption, textEdition = textEdition + 1) }
        pick(found.game.ref)
    }

    // The game

    private fun pick(ref: GameRef) {
        change {
            if (kind == SavedStory.Kind.Photo && roll.current != null) {
                // A photo can only name a game. An invitation in it would be one that nobody can answer.
                copy(
                    roll =
                        roll.change {
                            copy(
                                game = SavedGame(GameRef(ref.id, title = ref.title, image = ref.image, creator = ref.creator)),
                            )
                        },
                )
            } else {
                copy(kind = SavedStory.Kind.Game, game = ref, problem = null)
            }
        }
        follow()
    }

    private fun removeGame() = change {
        if (kind ==
            SavedStory.Kind.Photo
        ) {
            copy(roll = roll.change { copy(game = null) })
        } else {
            copy(game = null, liveGame = null, problem = null)
        }
    }

    /** The pictures of the game, and whether it can be played together. */
    private fun follow() {
        val ref = state.value.game ?: return
        following?.cancel()
        update { copy(liveGame = games.peek(ref.id)) }
        following =
            viewModelScope.launch {
                val game = (games.load(ref.id) as? AppResult.Success)?.value ?: return@launch
                update {
                    val now = this.game
                    if (now?.id != game.id) return@update this
                    // A card from an address has no name and no picture yet.
                    val filled = if (now.title == null) GameRef.of(game, now.kind, now.room, now.shot) else now
                    val wasGiven = given.game == SavedGame(now)
                    if (wasGiven) given = given.copy(game = SavedGame(filled))
                    copy(liveGame = game, game = filled)
                }
            }
    }

    // Photos

    /** They stand in the row one after the other, in the order they were chosen. */
    private fun add(photos: List<suspend () -> ByteArray?>) {
        val chosen = photos.take(state.value.room.coerceAtLeast(if (state.value.roll.isEmpty) 1 else 0))
        if (chosen.isEmpty() || isOver) return
        update { copy(kind = SavedStory.Kind.Photo, arriving = arriving + chosen.size, problem = null) }
        viewModelScope.launch {
            var isFirst = true
            for (source in chosen) {
                val photo = keep(source)
                update { copy(arriving = arriving - 1) }
                if (photo == null) {
                    send(StoryEffect.Say("stories.composer.photoError"))
                    continue
                }
                val first = isFirst
                change {
                    val added = roll.add(listOf(photo), caption = words)
                    // The first one comes on the table. The others arrive while it is looked at.
                    copy(
                        roll = if (first) added else added.select(roll.selected ?: photo.id),
                        textEdition = if (first) textEdition + 1 else textEdition,
                    )
                }
                if (isFirst) showCurrent()
                isFirst = false
            }
        }
    }

    private fun addVideo(uri: String) {
        if (!state.value.roll.isEmpty || state.value.isReadingClip || isOver) return
        update { copy(kind = SavedStory.Kind.Photo, isReadingClip = true, problem = null) }
        viewModelScope.launch {
            val file = PlatformMedia.files.copyVideoToTemp(uri)
            if (file == null) {
                update { copy(isReadingClip = false) }
                send(StoryEffect.Say("stories.video.openError"))
                return@launch
            }
            val facts = PlatformMedia.video.inspect(file)
            val firstFrame = if (facts != null) PlatformMedia.video.frame(file, atSeconds = 0.1, maxPixels = 1920) else null
            val photo = if (firstFrame != null) keep { firstFrame } else null
            if (facts == null || photo == null || isOver) {
                PlatformMedia.files.deleteFile(file)
                update { copy(isReadingClip = false) }
                if (!isOver) send(StoryEffect.Say("stories.video.openError"))
                return@launch
            }
            val longest = state.value.longestClip
            val initialEnd = if (longest != null) min(facts.durationSec, longest) else facts.durationSec
            val draft =
                StoryClipDraft(
                    file = file,
                    width = facts.width,
                    height = facts.height,
                    duration = facts.durationSec,
                    start = 0.0,
                    end = initialEnd,
                )
            update {
                val added = roll.add(listOf(photo), caption = words)
                copy(
                    roll = added,
                    clips = (clips + (photo.id to draft)).toPersistentMap(),
                    isReadingClip = false,
                    textEdition = textEdition + 1,
                )
            }
            showCurrent()
            askClipLimit(file, facts.fileName, facts.mime, facts.bytes, facts.durationSec, facts.width, facts.height)
        }
    }

    private fun askClipLimit(
        file: String,
        name: String,
        mime: String,
        bytes: Long,
        duration: Double,
        width: Int,
        height: Int,
    ) {
        val repo = uploads ?: return
        viewModelScope.launch {
            val req = VideoFile(name = name, size = max(1L, bytes), mime = mime, duration = duration, width = width, height = height)
            val rules = (repo.permitVideo(req, UploadKind.StoryVideo) as? AppResult.Success)?.value?.video ?: return@launch
            val limit = rules.maxSeconds.toDouble()
            update {
                val updatedClips =
                    clips.mapValues { (_, clip) ->
                        if (clip.length > limit) clip.copy(end = min(clip.duration, clip.start + limit)) else clip
                    }.toPersistentMap()
                copy(longestClip = limit, clips = updatedClips)
            }
        }
    }

    private fun cutClip(
        start: Double,
        end: Double,
    ) {
        val selected = state.value.roll.selected ?: return
        val existing = state.value.clips[selected] ?: return
        val clampedStart = max(0.0, min(start, existing.duration - StoryClipDraft.SHORTEST))
        var clampedEnd = min(existing.duration, max(end, clampedStart + StoryClipDraft.SHORTEST))
        val longest = state.value.longestClip
        if (longest != null && clampedEnd - clampedStart > longest) {
            clampedEnd = min(existing.duration, clampedStart + longest)
        }
        val next = existing.copy(start = clampedStart, end = clampedEnd)
        update { copy(clips = (clips + (selected to next)).toPersistentMap()) }
    }

    private fun setPlacement(place: StoryPlacement) {
        val clamped =
            SavedPlacement.of(
                place.copy(
                    scale = place.scale.coerceIn(StoryPlacement.SCALES.start, StoryPlacement.SCALES.endInclusive),
                    x = place.x.coerceIn(-0.95, 0.95),
                    y = place.y.coerceIn(-0.95, 0.95),
                ),
            )
        if (state.value.roll.current == null || state.value.roll.current?.place == clamped) return
        change { copy(roll = roll.change { copy(place = clamped) }) }
    }

    private fun toggleWholePhoto() {
        val bmp = state.value.photo ?: return
        val photoSize = StorySize(bmp.width.toDouble(), bmp.height.toDouble())
        val next = if (state.value.showsWholePhoto) StoryPlacement.FILLED else StoryPlacement.fitted(photoSize, StoryAlignment.CANVAS)
        setPlacement(next)
    }

    private fun replace(source: suspend () -> ByteArray?) {
        val currentId = state.value.roll.current?.id ?: return add(listOf(source))
        replacing?.cancel()
        replacing =
            viewModelScope.launch {
                val photo = keep(source) ?: return@launch send(StoryEffect.Say("stories.composer.photoError"))
                dropClip(currentId)
                change { copy(roll = roll.replaceCurrent(photo.id, photo.ratio), problem = null) }
                showCurrent()
            }
    }

    private fun dropClip(id: String) {
        val clip = state.value.clips[id] ?: return
        update { copy(clips = (clips - id).toPersistentMap()) }
        afterwards.launch { PlatformMedia.files.deleteFile(clip.file) }
    }

    private fun dropAllClips() {
        val all = state.value.clips.values.toList()
        if (all.isEmpty()) return
        update { copy(clips = persistentMapOf()) }
        afterwards.launch { all.forEach { PlatformMedia.files.deleteFile(it.file) } }
    }

    /** Writes a chosen photo to a file, upright and without what the camera noted about the place. */
    private suspend fun keep(source: suspend () -> ByteArray?): StoryPhoto? {
        val file =
            table.withLock {
                withContext(worker) {
                    val photo = source()?.let { decodePicture(it, LONGEST) } ?: return@withContext null
                    photo.encodeJpeg(92) to photo.width.toFloat() / photo.height
                }
            } ?: return null
        return shelf.addFile(file.first, "jpg")?.let { StoryPhoto(it, ratio = file.second) }
    }

    private fun removePhoto(id: String) {
        dropClip(id)
        change {
            // The last one leaves its words here.
            val words = if (roll.count == 1) roll.current?.caption?.ifBlank { null } ?: words else words
            // The message counts the photos as they stood.
            copy(roll = roll.remove(id), words = words, problem = null, textEdition = textEdition + 1)
        }
        showCurrent()
    }

    private fun frame(by: StoryIntent.Frame) {
        val photo = state.value.roll.current ?: return
        if (photo.fits) return
        val framing = Framing(photo.ratio, StoryPainter.SHAPE)
        val moved = framing.panned(photo.part ?: framing.middle, by.dx, by.dy)
        change { copy(roll = roll.change { copy(part = framing.zoomed(moved, by.zoom, by.atX, by.atY)) }) }
    }

    private fun showCurrent() {
        val current = state.value.roll.current
        if (current == null) {
            shown = null
            decoding?.cancel()
            update { copy(photo = null, behind = null) }
            return
        }
        if (shown == current.id) return
        shown = current.id
        decoding?.cancel()
        decoding =
            viewModelScope.launch {
                val file = shelf.read(current.id)
                val (photo, tiny) =
                    withContext(worker) {
                        file?.let { decodePicture(it, ON_SCREEN) to decodePicture(it, StoryPainter.TINY) } ?: (null to null)
                    }
                if (shown != current.id) return@launch
                if (photo == null) removePhoto(current.id) else update { copy(photo = photo, behind = tiny) }
            }
    }

    // Stickers

    private fun decorate(make: StoryDecor.() -> StoryDecor) = change {
        if (kind == SavedStory.Kind.Photo) copy(roll = roll.change { copy(decor = decor.make()) }) else copy(textDecor = textDecor.make())
    }

    private fun loadCovers() {
        val now = state.value
        val wanted = (now.roll.photos.flatMap { it.decor.stickers } + now.textDecor.stickers).mapNotNull { it.picture }.toSet()
        for (url in wanted - now.covers.keys) {
            viewModelScope.launch {
                val cover = covers.load(url) ?: return@launch
                update { copy(covers = (covers + (url to cover)).toPersistentMap()) }
            }
        }
    }

    // The draft

    private val content: SavedStory
        get() = state.value.run { SavedStory(kind, words, game?.let(::SavedGame), roll, background, textDecor, days) }

    private val asksBeforeLeaving: Boolean
        get() = content.let { !it.isEmpty && !it.sameAs(given) && !it.sameAs(kept) }

    /** Looking at another kind or photo is no change. */
    private fun SavedStory.sameAs(other: SavedStory?): Boolean =
        other != null && copy(kind = other.kind, roll = roll.copy(selected = other.roll.selected)) == other

    private fun change(make: StoryState.() -> StoryState) {
        update(make)
        if (state.value.isLoading || isOver || state.value.hasClip) return
        saving?.cancel()
        saving =
            viewModelScope.launch {
                delay(SAVE_PAUSE)
                save(id, content)
            }
    }

    private fun saveNow() {
        if (state.value.isLoading || isOver || state.value.hasClip) return
        saving?.cancel()
        val id = id
        val content = content
        afterwards.launch { save(id, content) }
    }

    private suspend fun save(
        id: String,
        content: SavedStory,
    ) {
        if (content.isEmpty || content.sameAs(given)) {
            shelf.remove(id, forGood = false)
        } else {
            shelf.put(Saved(id, session.me?.id, content = content))
        }
    }

    private fun startOver() {
        val old = id
        saving?.cancel()
        dropAllClips()
        id = Shelf.newId()
        saved[ENTRY] = id
        kept = null
        given = SavedStory()
        update {
            StoryState(
                me = me,
                isLoading = false,
                places = places,
                isPlus = isPlus,
                live = live,
                covers = persistentMapOf(),
                textEdition = textEdition + 1,
            )
        }
        showCurrent()
        viewModelScope.launch { shelf.remove(old) }
    }

    // Sharing

    private fun share(painter: StoryPainter) {
        val now = state.value
        if (!now.canShare) return
        val photos = if (now.kind == SavedStory.Kind.Photo) now.roll.count else 1
        when {
            now.isFull -> update { copy(problem = StoryProblem.Limit) }
            photos > now.places.free -> update { copy(problem = StoryProblem.TooMany(now.places.free)) }
            now.places.replaces -> update { copy(asksAboutReplacing = true) }
            else -> finish(painter, replaces = null)
        }
    }

    /** Draws the pictures and hands everything over. */
    private fun finish(
        painter: StoryPainter,
        replaces: String?,
    ) {
        if (!state.value.canShare) return
        saving?.cancel()
        update { copy(isPreparing = true, problem = null) }
        val story = content
        val covers = state.value.covers
        val activeClips = state.value.clips
        val resolvedPlace = state.value.placement
        viewModelScope.launch {
            val singlePhoto = story.roll.photos.singleOrNull()
            val singleClip = if (story.kind == SavedStory.Kind.Photo && singlePhoto != null) activeClips[singlePhoto.id] else null
            if (singlePhoto != null && singleClip != null) {
                val posterFile =
                    shelf.read(singlePhoto.id)?.let { bytes ->
                        draw {
                            val large = decodePicture(bytes, LONGEST) ?: return@draw null
                            val needsBehind =
                                singlePhoto.place?.toDomain()?.let {
                                    !it.covers(StoryAlignment.CANVAS, StorySize(large.width.toDouble(), large.height.toDouble()))
                                } ?: singlePhoto.fits
                            painter.picture(
                                large,
                                if (needsBehind) decodePicture(bytes, StoryPainter.TINY) else null,
                                singlePhoto,
                                covers,
                            )
                        }
                    } ?: return@launch prepareFailed(StoryProblem.VideoUploadFailed)
                val overlayFile =
                    if (!singlePhoto.decor.isEmpty) {
                        val png = withContext(worker) { painter.overlay(singlePhoto.decor, covers)?.encodePng() }
                        if (png != null && png.isNotEmpty()) shelf.addFile(png, "png") else null
                    } else {
                        null
                    }
                val videoParcel =
                    SavedVideoParcel(
                        id = "${singlePhoto.id}/${singleClip.start}/${singleClip.end}",
                        file = singleClip.file,
                        width = singleClip.width,
                        height = singleClip.height,
                        duration = singleClip.duration,
                        start = singleClip.start,
                        end = singleClip.end,
                        place = SavedPlacement.of(resolvedPlace),
                        posterFile = posterFile,
                        overlayFile = overlayFile,
                        caption = singlePhoto.sentCaption,
                    )
                // Ownership of the video file transfers to StoryOutbox.
                update { copy(clips = persistentMapOf()) }
                isOver = true
                val parcel = SavedParcel(days = story.days.takeIf { it > 1 }, replaces = replaces, video = videoParcel)
                val entry = Saved(id, session.me?.id, content = story.copy(parcel = parcel))
                afterwards.launch { outbox.send(entry) }
                send(StoryEffect.Sent)
                return@launch
            }
            val frames =
                when (story.kind) {
                    SavedStory.Kind.Game -> emptyList()
                    SavedStory.Kind.Text -> {
                        val file =
                            draw { painter.picture(story.background, story.decor, covers) }
                                ?: return@launch prepareFailed(StoryProblem.UploadFailed)
                        listOf(SavedParcel.Frame(file, StoryWords.joined(story.words, story.decor.mentions)))
                    }
                    SavedStory.Kind.Photo ->
                        story.roll.photos.mapIndexed { index, photo ->
                            val file =
                                shelf.read(photo.id)?.let { bytes ->
                                    draw {
                                        val large = decodePicture(bytes, LONGEST) ?: return@draw null
                                        val needsBehind =
                                            photo.place?.toDomain()?.let {
                                                !it.covers(
                                                    StoryAlignment.CANVAS,
                                                    StorySize(large.width.toDouble(), large.height.toDouble()),
                                                )
                                            } ?: photo.fits
                                        painter.picture(
                                            large,
                                            if (needsBehind) decodePicture(bytes, StoryPainter.TINY) else null,
                                            photo,
                                            covers,
                                        )
                                    }
                                } ?: return@launch prepareFailed(StoryProblem.PhotoFailed(index))
                            SavedParcel.Frame(file, photo.sentCaption)
                        }
                }
            isOver = true
            val parcel = SavedParcel(frames, story.days.takeIf { it > 1 }, replaces)
            val entry = Saved(id, session.me?.id, content = story.copy(parcel = parcel))
            afterwards.launch { outbox.send(entry) }
            send(StoryEffect.Sent)
        }
    }

    private suspend fun draw(picture: () -> ImageBitmap?): String? {
        val file = withContext(worker) { picture()?.encodeJpeg() } ?: return null
        return shelf.addFile(file, "jpg")
    }

    private fun prepareFailed(problem: StoryProblem) = update { copy(isPreparing = false, problem = problem) }

    // The end

    private fun leave() {
        when {
            state.value.isPreparing -> Unit
            asksBeforeLeaving -> update { copy(asksAboutLeaving = true) }
            else -> close()
        }
    }

    private fun close() {
        saveNow()
        isOver = true
        update { copy(asksAboutLeaving = false) }
        send(StoryEffect.Close)
    }

    private fun discard() {
        isOver = true
        saving?.cancel()
        dropAllClips()
        update { copy(asksAboutLeaving = false) }
        val id = id
        afterwards.launch { shelf.remove(id) }
        send(StoryEffect.Close)
    }

    override fun onCleared() {
        if (!isOver && state.value.hasClip) dropAllClips()
        saveNow()
    }

    private companion object {
        const val ENTRY = "entry"
        const val GIVEN = "given"
        val SAVE_PAUSE = 500.milliseconds

        /** More than the finished picture needs, so that a photo can be enlarged. */
        const val LONGEST = 2560
        const val ON_SCREEN = 1920

        const val PLUS_PLACES = StoryParcel.MOST_PICTURES
        const val PLUS_DAYS = 3

        fun ShareKind.toDomain(): GameShareKind = when (this) {
            ShareKind.Game -> GameShareKind.Game
            ShareKind.Invite -> GameShareKind.Invite
            ShareKind.Room -> GameShareKind.Room
        }
    }
}
