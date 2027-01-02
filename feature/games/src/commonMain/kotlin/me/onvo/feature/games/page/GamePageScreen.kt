package me.onvo.feature.games.page

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.launch
import me.onvo.design.components.Hint
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.BottomActionBar
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.TopBarState
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.MediaViewerState
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.Game
import me.onvo.feature.games.replies.CommentTaps
import me.onvo.feature.games.replies.GameRepliesSection
import me.onvo.feature.games.replies.RepliesIntent
import me.onvo.feature.games.replies.ReplyPrompts
import me.onvo.feature.games.replies.ReplyPromptsHost
import me.onvo.feature.games.replies.rememberCommentTaps
import me.onvo.navigation.GameFocus
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.navigation.coverDestination
import me.onvo.shared.cards.game.GameWords

/** One game: its art, the way in, who plays it and what they say about it. */
@Composable
internal fun GamePageScreen(
    state: GamePageState,
    onIntent: (GamePageIntent) -> Unit,
    onBack: () -> Unit,
    onCopy: (String) -> Unit,
    scroll: ScrollState = rememberScrollState(),
    buildSessions: BuildSessionsLookup? = null,
) {
    val scope = rememberCoroutineScope()
    val marks = remember { PageMarks() }
    val focus = remember { FocusRequester() }
    val prompts = remember { ReplyPrompts() }
    val viewer = rememberMediaViewer()
    val reply = remember(onIntent) { { intent: RepliesIntent -> onIntent(GamePageIntent.Replies(intent)) } }
    val taps =
        rememberCommentTaps(prompts, onCopy, reply) {
            scope.launch { marks.scrollTo(marks.replies, scroll) }
            focus.requestFocus()
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= WideFrom
        val art = artHeight(maxWidth, maxHeight)
        val density = LocalDensity.current
        val hasArt = state.game != null && !isWide
        val bar =
            remember(density, art, hasArt, scroll) {
                TopBarState {
                    scroll.value -
                        if (hasArt) with(density) { (art - BarSpace).toPx() } else 0f
                }
            }
        val isOnArt by remember(bar, hasArt) { derivedStateOf { hasArt && bar.scrolled <= 0.5f } }
        val content = PageContent(state, onIntent, taps, focus, viewer, marks, scroll, buildSessions)
        OnvoPage(
            topBar = { GamePageBar(state, bar, marks.isAbove(marks.title), isOnArt, onBack, onIntent) },
            bottomBar = { PlayBar(state, marks) { onIntent(GamePageIntent.Play) } },
        ) { padding ->
            marks.top = with(density) { padding.calculateTopPadding().toPx() }
            val game = state.game
            when {
                game != null ->
                    PullToRefresh(
                        state.isRefreshing,
                        { onIntent(GamePageIntent.Refresh) },
                        Modifier.fillMaxSize(),
                        enabled = !state.isGone,
                        topInset = padding.calculateTopPadding(),
                    ) {
                        Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (isWide) content.Wide(game, padding) else content.Tall(game, art)
                            Spacer(Modifier.height(padding.calculateBottomPadding() + OnvoSpacing.xl))
                        }
                    }
                state.phase == GamePagePhase.Loading -> GamePageSkeleton(art)
                else -> GamePageProblem(state, { onIntent(GamePageIntent.Retry) }, Modifier.fillMaxSize().padding(padding))
            }
        }
    }
    ReplyPromptsHost(prompts, state.id, reply)
    LaunchedEffect(state.destination) {
        when (state.destination) {
            GameFocus.Ratings -> marks.scrollTo(marks.ratings, scroll)
            GameFocus.Replies -> marks.scrollTo(marks.replies, scroll)
            else -> return@LaunchedEffect
        }
        onIntent(GamePageIntent.Arrived)
    }
}

/** Most of the picture fits, and there is always room for the name and the button below it. */
private fun artHeight(
    width: Dp,
    height: Dp,
): Dp = min(width * 0.72f, height * 0.42f)

/** Where the parts of the page are right now, in pixels from the top of the window. */
@Stable
private class PageMarks {
    var top by mutableFloatStateOf(0f)
    val title = mutableFloatStateOf(Float.MAX_VALUE)
    val play = mutableFloatStateOf(Float.MAX_VALUE)
    val ratings = mutableFloatStateOf(Float.MAX_VALUE)
    val replies = mutableFloatStateOf(Float.MAX_VALUE)
    var isWriting by mutableStateOf(false)

    /** The lower edge of the part has gone under the bar. */
    @Composable
    fun isAbove(mark: FloatState): Boolean = remember(mark) { derivedStateOf { mark.floatValue <= top } }.value

    suspend fun scrollTo(
        mark: FloatState,
        scroll: ScrollState,
    ) {
        if (mark.floatValue == Float.MAX_VALUE) return
        scroll.animateScrollTo((scroll.value + mark.floatValue - top - 24f).toInt())
    }

    fun bottomOf(mark: MutableFloatState) =
        Modifier.onGloballyPositioned { if (it.isAttached) mark.floatValue = it.unclippedTop() + it.size.height }

    fun topOf(mark: MutableFloatState) = Modifier.onGloballyPositioned { if (it.isAttached) mark.floatValue = it.unclippedTop() }
}

@Composable
private fun PlayBar(
    state: GamePageState,
    marks: PageMarks,
    onPlay: () -> Unit,
) {
    val game = state.game
    val isPlayGone = marks.isAbove(marks.play)
    // The capsule of a running game has this place, and so has the keyboard.
    val isVisible = game != null && !state.isGone && isPlayGone && !marks.isWriting && !state.hasCapsule
    BottomActionBar(isVisible = isVisible) {
        if (game != null) PlayBarContent(state, game, onPlay, Modifier.widthIn(max = OnvoSize.readable))
    }
}

/** The sections of the page. A phone stacks them, and a wide window sets two columns. */
private class PageContent(
    private val state: GamePageState,
    private val onIntent: (GamePageIntent) -> Unit,
    private val taps: CommentTaps,
    private val focus: FocusRequester,
    private val viewer: MediaViewerState,
    private val marks: PageMarks,
    private val scroll: ScrollState,
    private val buildSessions: BuildSessionsLookup?,
) {
    @Composable
    fun Tall(
        game: Game,
        art: Dp,
    ) {
        val pictures = gamePictures(game)
        GameArtHeader(game, art, { scroll.value.toFloat() }, viewer, { viewer.open(pictures) })
        val side = Modifier.padding(horizontal = OnvoSpacing.page).widthIn(max = PhoneColumn)
        Column(
            Modifier.overlap(28.dp).fillMaxWidth(),
            Arrangement.spacedBy(OnvoSpacing.section),
            Alignment.CenterHorizontally,
        ) {
            Column(side, Arrangement.spacedBy(OnvoSpacing.lg)) {
                GameTitleBlock(state, game, marks.bottomOf(marks.title))
                if (!state.isOnline) SavedNote()
                if (!state.isGone) GameActions(state, game, onIntent, play = marks.bottomOf(marks.play), buildSessions = buildSessions)
            }
            if (state.isGone) {
                GameGoneNote(state.isLink, side)
                return@Column
            }
            Facts(game, OnvoSpacing.page)
            GameDescription(game, side.fillMaxWidth())
            GameScreenshots(game, viewer, OnvoSpacing.page)
            if (game.online) Rooms(game, side)
            if (!state.isLink) {
                Ratings(game, side)
                Replies(game, side)
            }
            Info(game, side)
            MoreGamesRail(game, state.more, OnvoSpacing.page)
        }
    }

    @Composable
    fun Wide(
        game: Game,
        padding: PaddingValues,
    ) {
        val pictures = gamePictures(game)
        val cover = game.cover.orEmpty()
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            GameArtBackdrop(game, Modifier.matchParentSize())
            Row(
                Modifier
                    .wideColumn()
                    .padding(top = padding.calculateTopPadding() + OnvoSpacing.lg, bottom = OnvoSpacing.xl),
                Arrangement.spacedBy(OnvoSpacing.xxl),
                Alignment.CenterVertically,
            ) {
                CoverImage(
                    game.cover,
                    GameWords.title(game),
                    Modifier
                        .weight(1.1f)
                        .coverDestination(OnvoShape.card)
                        .mediaViewerSource(viewer, cover, OnvoRadius.card)
                        .pressable(enabled = pictures.isNotEmpty(), shape = OnvoShape.card, onClick = { viewer.open(pictures) }),
                    radius = OnvoRadius.card,
                    isCritical = true,
                )
                Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.lg)) {
                    GameTitleBlock(state, game, marks.bottomOf(marks.title))
                    if (state.isGone) {
                        GameGoneNote(state.isLink)
                    } else {
                        GameActions(state, game, onIntent, play = marks.bottomOf(marks.play), buildSessions = buildSessions)
                    }
                }
            }
        }
        if (state.isGone) return
        Column(Modifier.wideColumn(), Arrangement.spacedBy(OnvoSpacing.section)) {
            if (!state.isOnline) SavedNote()
            Facts(game, 0.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xxl)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.section)) {
                    GameDescription(game)
                    GameScreenshots(game, viewer, 0.dp)
                    if (game.online) Rooms(game)
                    if (!state.isLink) Replies(game)
                }
                Column(Modifier.width(360.dp), Arrangement.spacedBy(OnvoSpacing.section)) {
                    if (!state.isLink) Ratings(game)
                    Info(game)
                }
            }
            MoreGamesRail(game, state.more, 0.dp)
        }
    }

    @Composable
    private fun Facts(
        game: Game,
        margin: Dp,
    ) = GameFacts(state, game, { onIntent(GamePageIntent.Arrive(GameFocus.Ratings)) }, margin = margin)

    @Composable
    private fun Rooms(
        game: Game,
        modifier: Modifier = Modifier,
    ) = GameRoomsSection(state, game, { onIntent(GamePageIntent.RetryRooms) }, modifier)

    @Composable
    private fun Ratings(
        game: Game,
        modifier: Modifier = Modifier,
    ) = GameRatingsCard(state, game, { onIntent(GamePageIntent.Rate(it)) }, modifier.then(marks.topOf(marks.ratings)))

    @Composable
    private fun Replies(
        game: Game,
        modifier: Modifier = Modifier,
    ) = GameRepliesSection(
        game,
        state.replies,
        taps,
        focus,
        modifier.then(marks.topOf(marks.replies)).onFocusChanged { marks.isWriting = it.hasFocus },
    )

    @Composable
    private fun Info(
        game: Game,
        modifier: Modifier = Modifier,
    ) {
        val navigator = LocalNavigator.current
        Column(modifier, Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterHorizontally) {
            GameInfoCard(state, game, { onIntent(GamePageIntent.RemoveDownload) })
            if (state.canReport && !state.isLink) {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    OnvoButton(
                        tr("feedback.title"),
                        { navigator.asMember(SignInReason.General) { navigator.present(Sheet.Feedback(game.id, game.title)) } },
                        icon = OnvoIcon.Chat,
                        kind = ButtonKind.Plain,
                        size = ButtonSize.Small,
                    )
                    OnvoButton(
                        tr("games.report.game"),
                        { navigator.asMember(SignInReason.General) { navigator.present(Sheet.Report(ReportKind.Game, game.id)) } },
                        icon = OnvoIcon.Flag,
                        kind = ButtonKind.Plain,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

/** The page shows what the phone kept from the last visit. */
@Composable
private fun SavedNote() = Hint(tr("games.offline.saved"), icon = OnvoIcon.Offline)

/** Reads the place even when it is scrolled out of the window. */
private fun LayoutCoordinates.unclippedTop(): Float = localToRoot(Offset.Zero).y

@Composable
private fun Modifier.wideColumn() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    .padding(horizontal = OnvoSpacing.xl)
    .widthIn(max = OnvoSize.wide)
    .fillMaxWidth()

/** Starts [by] higher, on the part of the art that has melted into the page. */
private fun Modifier.overlap(by: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = by.roundToPx()
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
}

private val WideFrom = 840.dp
private val PhoneColumn = 720.dp

/** The bar and an average status bar. */
private val BarSpace = 96.dp
