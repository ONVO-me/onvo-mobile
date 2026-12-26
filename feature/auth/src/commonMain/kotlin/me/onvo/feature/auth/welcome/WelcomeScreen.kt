package me.onvo.feature.auth.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.brand.OnvoWordmark
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.auth.parts.AuthColumn
import me.onvo.feature.auth.parts.ProviderButtons
import me.onvo.feature.auth.parts.authSurface
import me.onvo.feature.auth.parts.titleKey
import me.onvo.feature.auth.signin.KnownFace
import me.onvo.feature.auth.signin.SignInIntent
import me.onvo.feature.auth.signin.SignInState

/** What the first page can open outside of the sign-in. */
interface WelcomeLinks {
    /** A page of our site, such as `/terms`. */
    fun page(path: String)

    fun support()
}

/** The first page: what ONVO is or why an account helps, and the ways in. */
@Composable
fun WelcomeScreen(
    state: SignInState,
    links: WelcomeLinks,
    onIntent: (SignInIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().background(authSurface)) {
        val isWide = maxWidth >= 600.dp && maxWidth > maxHeight
        if (isWide) {
            Row {
                ArtWall(authSurface, Modifier.weight(1f).fillMaxHeight(), fadesBelow = false)
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { WaysIn(state, links, onIntent) }
            }
        } else {
            ArtOverWords(isSheet = state.reason != null) { WaysIn(state, links, onIntent) }
        }
        Tools(state, links, onIntent)
    }
}

/** The art takes what the words leave. When they need the whole screen, there is none. */
@Composable
private fun ArtOverWords(
    isSheet: Boolean,
    words: @Composable () -> Unit,
) {
    val surface = authSurface
    Layout(
        content = {
            Box { words() }
            ArtWall(surface, fadesAbove = isSheet)
        },
    ) { (words, art), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val shownWords = words.measure(loose)
        val room = constraints.maxHeight - shownWords.height
        val overlap = 52.dp.roundToPx()
        val shownArt = if (room > 88.dp.roundToPx()) art.measure(constraints.copy(minHeight = room + overlap, maxHeight = room + overlap)) else null
        layout(constraints.maxWidth, constraints.maxHeight) {
            shownArt?.place(0, 0)
            shownWords.place(0, room, zIndex = 1f)
        }
    }
}

@Composable
private fun WaysIn(
    state: SignInState,
    links: WelcomeLinks,
    onIntent: (SignInIntent) -> Unit,
) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val face = state.face.takeUnless { showsAll }
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .widthIn(max = AuthColumn)
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.xl)
            .padding(top = OnvoSpacing.lg, bottom = OnvoSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(face, transitionSpec = { fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade()) }) { shown ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (shown == null) Promise(state) else FaceHeader(shown)
                val waiting = state.registration
                if (waiting != null && shown == null) {
                    WaitingRegistration(waiting.email, onIntent, Modifier.padding(top = OnvoSpacing.xl))
                }
                if (shown == null) {
                    AllWays(state, onIntent, Modifier.padding(top = OnvoSpacing.xl))
                } else {
                    FaceWays(state, shown, onIntent, { showsAll = true }, Modifier.padding(top = OnvoSpacing.xl))
                }
            }
        }
        if (state.reason == null) {
            OnvoButton(
                title = tr("auth.welcome.browse"),
                onClick = { onIntent(SignInIntent.Leave) },
                kind = ButtonKind.Plain,
                enabled = !state.isAtWork,
                modifier = Modifier.padding(top = OnvoSpacing.xs),
            )
        }
        Terms(links, Modifier.padding(vertical = OnvoSpacing.sm))
    }
}

/** What waits behind the sign-in. */
@Composable
private fun ColumnScope.Promise(state: SignInState) {
    val reason = state.reason
    Rising(0) { OnvoWordmark(height = 30.dp, tint = OnvoTheme.colors.text) }
    Rising(1, Modifier.padding(top = OnvoSpacing.lg)) {
        Text(
            text = tr(reason?.titleKey ?: "auth.slider.games.title"),
            style = if (reason == null) OnvoTheme.type.display else OnvoTheme.type.largeTitle,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
    }
    Rising(2, Modifier.padding(top = 6.dp)) {
        Text(
            text = tr(if (reason == null) "auth.slider.games.desc" else "auth.reason.text"),
            style = OnvoTheme.type.body,
            color = OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FaceHeader(face: KnownFace) {
    Avatar(url = face.avatarUrl, name = face.name, size = 88.dp)
    Text(
        text = tr("auth.login.title"),
        style = OnvoTheme.type.largeTitle,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = OnvoSpacing.lg).semantics { heading() },
    )
    Text(
        text = tr("auth.face.text"),
        style = OnvoTheme.type.body,
        color = OnvoTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun FaceWays(
    state: SignInState,
    face: KnownFace,
    onIntent: (SignInIntent) -> Unit,
    onOther: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoButton(
            title = tr("auth.face.continue", "name" to face.name),
            onClick = { onIntent(SignInIntent.ContinueAsFace) },
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.running != null || state.isBusy || state.isChoosingSaved,
        )
        OnvoButton(
            title = tr("auth.face.other"),
            onClick = onOther,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
            enabled = !state.isAtWork,
        )
    }
}

@Composable
private fun AllWays(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OnvoButton(
            title = tr("auth.welcome.email"),
            onClick = { onIntent(SignInIntent.StartWithEmail) },
            icon = OnvoIcon.Mail,
            size = ButtonSize.Large,
            fullWidth = true,
            enabled = !state.isAtWork,
        )
        ProviderButtons(
            providers = state.ways,
            running = state.running,
            enabled = !state.isAtWork,
            onStart = { onIntent(SignInIntent.Start(it)) },
            lastWay = state.lastWay,
        )
    }
}

/** The app was closed while a code was on its way. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaitingRegistration(
    email: String,
    onIntent: (SignInIntent) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth().background(OnvoTheme.colors.accentSoft, OnvoShape.card).padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(tr("auth.resume.title"), style = OnvoTheme.type.headline, modifier = Modifier.semantics { heading() })
        Text(tr("auth.resume.text", "email" to email), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        FlowRow(Modifier.padding(top = OnvoSpacing.sm), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(tr("auth.resume.action"), { onIntent(SignInIntent.Resume) }, kind = ButtonKind.Inverse)
            OnvoButton(tr("auth.resume.discard"), { onIntent(SignInIntent.Discard) }, kind = ButtonKind.Plain)
        }
    }
}

/** Above the art: closing the sheet, and help. */
@Composable
private fun Tools(
    state: SignInState,
    links: WelcomeLinks,
    onIntent: (SignInIntent) -> Unit,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (state.reason != null) {
            IconButton(OnvoIcon.Close, tr("common.close"), { onIntent(SignInIntent.Leave) }, surface = IconButtonSurface.GlassClear)
        } else {
            Box(Modifier)
        }
        Box {
            IconButton(OnvoIcon.More, tr("auth.menu.title"), { isMenuOpen = true }, surface = IconButtonSurface.GlassClear)
            OnvoMenu(
                isOpen = isMenuOpen,
                onDismiss = { isMenuOpen = false },
                items = persistentListOf(
                    MenuEntry(tr("auth.menu.terms"), OnvoIcon.Document) { links.page("/terms") },
                    MenuEntry(tr("auth.menu.privacy"), OnvoIcon.Shield) { links.page("/privacy") },
                    MenuEntry(tr("auth.menu.support"), OnvoIcon.Support) { links.support() },
                ),
            )
        }
    }
}

@Composable
private fun Terms(
    links: WelcomeLinks,
    modifier: Modifier,
) {
    val source = tr("auth.welcome.terms")
    val link = TextLinkStyles(SpanStyle(color = OnvoTheme.colors.text, textDecoration = TextDecoration.Underline))
    val text = remember(source, link) { linked(source, link, links::page) }
    Text(text, modifier, OnvoTheme.colors.textSecondary, style = OnvoTheme.type.caption, textAlign = TextAlign.Center)
}

/** Reads `[words](/path)`. */
internal fun linked(
    source: String,
    style: TextLinkStyles,
    onOpen: (String) -> Unit,
): AnnotatedString =
    buildAnnotatedString {
        var at = 0
        for (match in markdownLink.findAll(source)) {
            append(source, at, match.range.first)
            val (words, path) = match.destructured
            withLink(LinkAnnotation.Clickable(path, style) { onOpen(path) }) { append(words) }
            at = match.range.last + 1
        }
        append(source, at, source.length)
    }

private val markdownLink = Regex("""\[([^\]]+)]\((/[^)\s]*)\)""")

/** The words come up one after the other, once. */
@Composable
private fun Rising(
    place: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var hasRisen by rememberSaveable { mutableStateOf(false) }
    val isStill = LocalReduceMotion.current
    val way = remember { Animatable(if (hasRisen || isStill) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!hasRisen) kotlinx.coroutines.delay(80L * place)
        way.animateTo(1f, OnvoMotion.layout())
        hasRisen = true
    }
    Box(
        modifier.graphicsLayer {
            alpha = way.value.coerceIn(0f, 1f)
            translationY = (1f - way.value) * 18.dp.toPx()
        },
    ) { content() }
}
