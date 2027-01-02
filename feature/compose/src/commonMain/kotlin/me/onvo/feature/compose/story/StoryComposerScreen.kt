package me.onvo.feature.compose.story

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.stories.StoryProblem
import me.onvo.navigation.Sheet

/** What the composer asks the page around it for. */
internal enum class StoryTool { Library, Camera, Replace, Game, Text, Stickers, Ink, Trim, Plans, ViewLive }

/** The table a story is made on. */
@Composable
internal fun StoryComposerScreen(
    state: StoryState,
    painter: StoryPainter,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
    onEdit: (Sticker) -> Unit,
    path: (String) -> String,
    modifier: Modifier = Modifier,
    writing: String? = null,
    hasCamera: Boolean = true,
    onPresent: (Sheet) -> Unit = {},
    clipLoop: StoryClipLoop? = null,
    isTrimming: Boolean = false,
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(OnvoTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
    ) {
        // A phone on its side has no height to give away, so the controls go beside the picture.
        val isWide = maxWidth > maxHeight * 1.2f
        val isBlank = state.isBlank && state.kind != SavedStory.Kind.Text
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            TopRow(state, onIntent, onTool)
            when {
                isBlank && state.kind == SavedStory.Kind.Photo -> {
                    // Somebody whose story still runs should know before choosing a photo.
                    Notice(state, onIntent, onTool)
                    StoryStart(
                        hasNotice = state.isFull || state.problem != null,
                        me = state.me,
                        onLibrary = { onTool(StoryTool.Library) },
                        onCamera = if (hasCamera) ({ onTool(StoryTool.Camera) }) else null,
                        onText = { onIntent(StoryIntent.ChooseKind(SavedStory.Kind.Text)) },
                        onGame = { onTool(StoryTool.Game) },
                        modifier = Modifier.weight(1f),
                        onPresent = onPresent,
                    )
                }
                isBlank -> {
                    Notice(state, onIntent, onTool)
                    NoGame({ onTool(StoryTool.Game) }, Modifier.weight(1f))
                }
                isWide ->
                    Row(
                        Modifier.weight(1f).padding(horizontal = OnvoSpacing.page),
                        Arrangement.spacedBy(OnvoSpacing.lg, Alignment.CenterHorizontally),
                    ) {
                        StoryStage(
                            state,
                            painter,
                            onIntent,
                            onEdit,
                            Modifier.fillMaxHeight().padding(bottom = OnvoSpacing.sm).aspectRatio(StoryPainter.SHAPE, true),
                            writing,
                            clipLoop = clipLoop,
                            onTapCanvas = { onTool(StoryTool.Text) },
                        )
                        Column(
                            Modifier.widthIn(max = 520.dp).weight(1f, fill = false).fillMaxHeight(),
                            Arrangement.spacedBy(OnvoSpacing.sm, Alignment.Bottom),
                        ) {
                            Notice(state, onIntent, onTool)
                            Tools(state, onIntent, onTool, isTrimming = isTrimming, isRow = true)
                            Choices(state, onIntent, onTool, path, clipLoop, isTrimming)
                            CaptionRow(state, painter, onIntent)
                        }
                    }
                else -> {
                    Notice(state, onIntent, onTool)
                    Upright(state, painter, onIntent, onTool, onEdit, path, writing, clipLoop, isTrimming)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Upright(
    state: StoryState,
    painter: StoryPainter,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
    onEdit: (Sticker) -> Unit,
    path: (String) -> String,
    writing: String?,
    clipLoop: StoryClipLoop?,
    isTrimming: Boolean,
) {
    // Large letters leave a small picture. The tools would cover it then, so they stand below.
    var isSmall by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = OnvoSpacing.sm), Alignment.Center) {
        val height = minOf(maxHeight, maxWidth / StoryPainter.SHAPE)
        val small = height < SMALL_STAGE
        // Once below they stay there: the room they take away must not bring them back.
        LaunchedEffect(small) { if (small) isSmall = true }
        Box(Modifier.aspectRatio(StoryPainter.SHAPE, matchHeightConstraintsFirst = maxWidth / maxHeight > StoryPainter.SHAPE)) {
            StoryStage(
                state,
                painter,
                onIntent,
                onEdit,
                Modifier.fillMaxSize(),
                writing,
                clipLoop = clipLoop,
                onTapCanvas = { onTool(StoryTool.Text) },
            )
            if (!isSmall && !small) {
                Tools(
                    state,
                    onIntent,
                    onTool,
                    isTrimming = isTrimming,
                    modifier = Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.sm),
                )
            }
        }
    }
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (isSmall) {
            Tools(
                state,
                onIntent,
                onTool,
                isTrimming = isTrimming,
                modifier = Modifier.padding(horizontal = OnvoSpacing.sm),
                isRow = true,
            )
        }
        Choices(state, onIntent, onTool, path, clipLoop, isTrimming)
        CaptionRow(state, painter, onIntent)
    }
}

private val SMALL_STAGE = 300.dp

/** What belongs to the kind of story. */
@Composable
private fun Choices(
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
    path: (String) -> String,
    clipLoop: StoryClipLoop?,
    isTrimming: Boolean,
) {
    if (isTrimming && state.clip != null && clipLoop != null) {
        StoryTrimBar(
            clip = state.clip!!,
            longestClip = state.longestClip,
            clipLoop = clipLoop,
            onCut = { start, end -> onIntent(StoryIntent.CutClip(start, end)) },
        )
        return
    }
    when (state.kind) {
        SavedStory.Kind.Photo -> {
            val offersPlus = !state.isPlus
            val hasStrip =
                !state.hasClip &&
                    (state.roll.count + state.arriving > 1 || (state.roll.count > 0 && (state.places.hasSeveral || offersPlus)))
            if (hasStrip) {
                StoryStripRow(
                    roll = state.roll,
                    arriving = state.arriving,
                    canAdd = state.room > 0,
                    path = path,
                    onIntent = onIntent,
                    onAdd = { onTool(StoryTool.Library) },
                    modifier = Modifier.padding(horizontal = OnvoSpacing.page),
                    onOpenPlans = if (offersPlus) ({ onTool(StoryTool.Plans) }) else null,
                )
            }
        }
        SavedStory.Kind.Text -> Backgrounds(state.background, { onIntent(StoryIntent.ChooseBackground(it)) })
        SavedStory.Kind.Game -> GameChoices(state, onIntent)
    }
}

/** A story of a game begins with the game. */
@Composable
private fun NoGame(
    onPick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.lg, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(OnvoIcon.Games, null, isSolid = true, size = 56.dp, tint = OnvoTheme.colors.textTertiary)
        Text(tr("compose.story.game"), style = OnvoTheme.type.title2, textAlign = TextAlign.Center)
        OnvoButton(tr("stories.composer.pickGame"), onPick, icon = OnvoIcon.Games, size = ButtonSize.Large)
    }
}

@Composable
private fun TopRow(
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        IconButton(OnvoIcon.Close, tr("common.close"), { onIntent(StoryIntent.Leave) })
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.Center) {
            for (kind in SavedStory.Kind.entries) {
                val isOn = kind == state.kind
                Box(
                    Modifier
                        .pressable(
                            {
                                onIntent(StoryIntent.ChooseKind(kind))
                                if (kind == SavedStory.Kind.Game && state.game == null) onTool(StoryTool.Game)
                            },
                            shape = OnvoShape.pill,
                        ).semantics { selected = isOn }
                        .background(if (isOn) OnvoTheme.colors.fillPressed else Color.Transparent, OnvoShape.pill)
                        .heightIn(min = 36.dp)
                        .padding(horizontal = 14.dp),
                    Alignment.Center,
                ) {
                    Label(
                        tr("stories.composer.${kind.name.lowercase()}"),
                        style = OnvoTheme.type.label,
                        color = if (isOn) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
                    )
                }
            }
        }
        val longest = state.places.days ?: 1
        if (longest > 1) {
            var isOpen by remember { mutableStateOf(false) }
            val says = tr("stories.composer.duration.label")
            Box {
                Row(
                    Modifier
                        .pressable({ isOpen = true }, shape = OnvoShape.pill)
                        .semantics(mergeDescendants = true) { contentDescription = says }
                        .background(OnvoTheme.colors.fill, OnvoShape.pill)
                        .heightIn(min = 36.dp)
                        .padding(horizontal = 12.dp),
                    Arrangement.spacedBy(5.dp),
                    Alignment.CenterVertically,
                ) {
                    Icon(OnvoIcon.Clock, null, size = 15.dp)
                    Label(trPlural("stories.composer.days", state.days), style = OnvoTheme.type.meta)
                }
                OnvoMenu(
                    isOpen,
                    { isOpen = false },
                    (1..longest).map { days ->
                        MenuEntry(
                            trPlural("stories.composer.days", days),
                            isChecked = days == state.days,
                        ) { onIntent(StoryIntent.ChooseDays(days)) }
                    },
                    header = tr("stories.composer.duration"),
                )
            }
        } else {
            // Keeps the kinds in the middle.
            Box(Modifier.size(44.dp))
        }
    }
}

/** What stands in the way of sharing, with the way out. */
@Composable
private fun Notice(
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
) {
    val problem = state.problem ?: StoryProblem.Limit.takeIf { state.isFull }
    val clipTooLong = state.clipIsTooLong && state.longestClip != null
    AnimatedVisibility(
        problem != null || state.isRestored || clipTooLong,
        enter = OnvoTheme.motion.unfold,
        exit = OnvoTheme.motion.fold,
    ) {
        Row(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs)
                .background(if (problem == null && !clipTooLong) OnvoTheme.colors.fill else OnvoTheme.colors.dangerSoft, OnvoShape.xl)
                .padding(start = OnvoSpacing.md, end = OnvoSpacing.xs, top = OnvoSpacing.xs, bottom = OnvoSpacing.xs),
            Arrangement.spacedBy(OnvoSpacing.sm),
            Alignment.CenterVertically,
        ) {
            val text =
                when {
                    problem != null ->
                        if (problem == StoryProblem.Limit && state.places.hasSeveral) {
                            trPlural("stories.composer.full", state.places.live)
                        } else {
                            StoryProblems.text(problem)
                        }
                    clipTooLong -> tr("stories.video.tooLong", "time" to storyClock(state.longestClip!!))
                    else -> tr("feed.composer.draft.restored")
                }
            Text(text, Modifier.weight(1f).padding(vertical = 6.dp), style = OnvoTheme.type.meta)
            when {
                problem == null && clipTooLong ->
                    OnvoButton(
                        tr("stories.video.trim"),
                        { onTool(StoryTool.Trim) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                problem == null ->
                    OnvoButton(
                        tr("feed.composer.draft.discard"),
                        { onIntent(StoryIntent.StartOver) },
                        kind = ButtonKind.Plain,
                        size = ButtonSize.Small,
                    )
                problem.needsOtherGame ->
                    OnvoButton(
                        tr("stories.composer.changeGame"),
                        { onTool(StoryTool.Game) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                problem == StoryProblem.Limit && state.live != null ->
                    OnvoButton(
                        tr("compose.story.view"),
                        { onTool(StoryTool.ViewLive) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                problem == StoryProblem.NeedsPlan ->
                    OnvoButton(tr("compose.failed.plan"), { onTool(StoryTool.Plans) }, kind = ButtonKind.Secondary, size = ButtonSize.Small)
                else -> IconButton(OnvoIcon.Close, tr("common.close"), { onIntent(StoryIntent.DismissProblem) }, size = 36.dp)
            }
        }
    }
}

/** Beside the thumb, over the picture they change. */
@Composable
private fun Tools(
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
    isTrimming: Boolean = false,
    modifier: Modifier = Modifier,
    isRow: Boolean = false,
) {
    val photo = state.roll.current.takeIf { state.kind == SavedStory.Kind.Photo }
    if (state.kind == SavedStory.Kind.Photo && photo == null) return
    val tools: @Composable () -> Unit = { ToolButtons(state, photo, isTrimming, onIntent, onTool) }
    if (isRow) {
        Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { tools() }
    } else {
        Column(modifier, Arrangement.spacedBy(6.dp)) { tools() }
    }
}

@Composable
private fun ToolButtons(
    state: StoryState,
    photo: StoryPhoto?,
    isTrimming: Boolean,
    onIntent: (StoryIntent) -> Unit,
    onTool: (StoryTool) -> Unit,
) {
    if (state.kind == SavedStory.Kind.Game) {
        Tool(OnvoIcon.SwapHorizontal, tr("stories.composer.changeGame")) { onTool(StoryTool.Game) }
        Tool(OnvoIcon.Trash, tr("replyModal.removeMedia")) { onIntent(StoryIntent.RemoveGame) }
    } else {
        Tool(OnvoIcon.Text, tr("stories.composer.text")) { onTool(StoryTool.Text) }
        Tool(OnvoIcon.Sticker, tr("compose.story.stickers")) { onTool(StoryTool.Stickers) }
        Tool(OnvoIcon.Brush, tr("compose.tool.drawing")) { onTool(StoryTool.Ink) }
        if (photo != null) {
            if (state.clip != null) {
                Tool(OnvoIcon.Crop, tr("stories.video.trim"), isOn = isTrimming) { onTool(StoryTool.Trim) }
            }
            Tool(
                if (state.showsWholePhoto) OnvoIcon.Expand else OnvoIcon.Minimize,
                tr(if (state.showsWholePhoto) "stories.composer.fill" else "stories.composer.fit"),
            ) {
                onIntent(StoryIntent.ToggleWholePhoto)
            }
            Tool(OnvoIcon.Games, tr("stories.composer.pickGame"), isOn = photo.game != null) {
                if (photo.game == null) onTool(StoryTool.Game) else onIntent(StoryIntent.RemoveGame)
            }
            Tool(OnvoIcon.Image, tr("stories.composer.changePhoto")) { onTool(StoryTool.Replace) }
        }
    }
}

@Composable
private fun Tool(
    icon: OnvoIcon,
    label: String,
    isOn: Boolean = false,
    onClick: () -> Unit,
) = IconButton(icon, label, onClick, surface = IconButtonSurface.GlassClear, isOn = isOn, tint = OnvoTheme.colors.ring, size = 42.dp)

@Composable
private fun Backgrounds(
    selected: StoryBackground,
    onPick: (StoryBackground) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page),
        Arrangement.spacedBy(6.dp),
    ) {
        for (background in StoryBackground.entries) {
            val label = tr(background.textKey)
            val isOn = background == selected
            val stops = background.stops.map { (place, color) -> place to Color(color) }.toTypedArray()
            Box(
                Modifier
                    .pressable({ onPick(background) }, shape = CircleShape, scale = 0.9f)
                    .semantics {
                        contentDescription = label
                        this.selected = isOn
                    }.size(44.dp)
                    .border(if (isOn) 2.5.dp else 0.dp, if (isOn) OnvoTheme.colors.ring else Color.Transparent, CircleShape)
                    .padding(5.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush
                            .verticalGradient(*stops),
                        CircleShape,
                    ),
            )
        }
    }
}

/** What the card of a game says and shows. */
@Composable
private fun GameChoices(
    state: StoryState,
    onIntent: (StoryIntent) -> Unit,
) {
    val ref = state.game ?: return
    val live = state.liveGame
    val images = live?.images.orEmpty()
    if (images.size > 1) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page),
            Arrangement.spacedBy(8.dp),
        ) {
            for ((index, image) in images.withIndex()) {
                val isOn = index == ref.shot
                val label = if (index == 0) tr("stories.composer.cover") else tr("stories.composer.screenshot", "n" to index)
                RemoteImage(
                    image,
                    label,
                    Modifier
                        .pressable({ onIntent(StoryIntent.UseShot(index, image)) }, shape = OnvoShape.md)
                        .semantics { selected = isOn }
                        .size(84.dp, 48.dp)
                        .border(if (isOn) 2.5.dp else 0.dp, if (isOn) OnvoTheme.colors.ring else Color.Transparent, OnvoShape.md)
                        .padding(if (isOn) 4.dp else 0.dp),
                )
            }
        }
    }
    if (ref.kind != GameShareKind.Room && live?.isMultiplayer == true && !live.isLink) {
        Row(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(8.dp)) {
            for (kind in listOf(GameShareKind.Game, GameShareKind.Invite)) {
                OnvoButton(
                    tr(if (kind == GameShareKind.Game) "invite.as.game" else "invite.as.play"),
                    { onIntent(StoryIntent.ShareGameAs(kind)) },
                    kind = if (kind == ref.kind) ButtonKind.Inverse else ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            }
        }
        if (ref.kind == GameShareKind.Invite) {
            Text(
                tr("invite.as.play.help"),
                Modifier.padding(horizontal = OnvoSpacing.page),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
            )
        }
    }
}

/** The words for this story, and the one button that ends all of it. */
@Composable
private fun CaptionRow(
    state: StoryState,
    painter: StoryPainter,
    onIntent: (StoryIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    var text by remember { mutableStateOf(state.caption) }
    LaunchedEffect(state.textEdition, state.roll.selected, state.kind) { text = state.caption }
    val field: @Composable (Modifier) -> Unit = { modifier ->
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                onIntent(StoryIntent.Write(it))
            },
            modifier = modifier.background(colors.fill, OnvoShape.xxl).padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
            textStyle = OnvoTheme.type.callout.copy(color = colors.text, textDirection = TextDirection.Content),
            maxLines = 4,
            cursorBrush = SolidColor(colors.ring),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { field ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) {
                        if (text.isEmpty()) {
                            Text(
                                tr(state.promptKey),
                                style = OnvoTheme.type.callout,
                                color = colors.textTertiary,
                                maxLines = 1,
                            )
                        }
                        field()
                    }
                    if (state.left <= 60) {
                        val says =
                            if (state.left <
                                0
                            ) {
                                trPlural("feed.composer.over", -state.left)
                            } else {
                                trPlural("feed.composer.left", state.left)
                            }
                        Label(
                            "${state.left}",
                            Modifier.semantics { contentDescription = says },
                            style = OnvoTheme.type.caption.tabular(),
                            color = if (state.left < 0) colors.danger else colors.textSecondary,
                        )
                    }
                }
            },
        )
    }
    val place = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm)
    // With large letters the button alone fills a line.
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(place, Arrangement.spacedBy(OnvoSpacing.sm)) {
            field(Modifier.fillMaxWidth())
            ShareButton(state, painter, onIntent, Modifier.fillMaxWidth())
        }
    } else {
        Row(place, Arrangement.spacedBy(OnvoSpacing.sm), Alignment.Bottom) {
            field(Modifier.weight(1f))
            ShareButton(state, painter, onIntent)
        }
    }
}

@Composable
private fun ShareButton(
    state: StoryState,
    painter: StoryPainter,
    onIntent: (StoryIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = if (state.kind == SavedStory.Kind.Photo) state.roll.count else 1
    val title = if (count > 1) trPlural("stories.composer.shareSeveral", count) else tr("stories.post")
    OnvoButton(
        title,
        { onIntent(StoryIntent.Share(painter)) },
        icon = OnvoIcon.Send,
        isLoading = state.isPreparing,
        enabled = state.canShare && !state.isFull,
        modifier = modifier.heightIn(min = 48.dp),
    )
}

/** What the empty field asks for. */
private val StoryState.promptKey: String
    get() =
        when (kind) {
            SavedStory.Kind.Text -> "stories.composer.textPlaceholder"
            SavedStory.Kind.Photo -> "stories.captionPlaceholder"
            SavedStory.Kind.Game ->
                when (game?.kind) {
                    GameShareKind.Invite -> "invite.ask.play"
                    GameShareKind.Room -> "invite.ask.room"
                    else -> "invite.ask.game"
                }
        }
