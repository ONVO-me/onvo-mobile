package me.onvo.feature.games.page

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.TopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.Relation
import me.onvo.shared.people.rememberPeopleActions
import me.onvo.shared.people.rememberRelation

/**
 * The bar floats over the art. Its glass and the name of the game come once the art has scrolled
 * away.
 */
@Composable
internal fun GamePageBar(
    state: GamePageState,
    bar: TopBarState,
    showsTitle: Boolean,
    isOnArt: Boolean,
    onBack: () -> Unit,
    onIntent: (GamePageIntent) -> Unit,
) {
    val navigator = LocalNavigator.current
    val game = state.game
    val surface = if (isOnArt) IconButtonSurface.GlassClear else IconButtonSurface.Plain
    // White icons on art, in the light theme too.
    OnvoTheme(isDark = isOnArt || OnvoTheme.colors.isDark, LocalLanguage.current, reduceMotion = OnvoTheme.motion.isReduced) {
        OnvoTopBar(
            game?.let { GameWords.title(it) }.orEmpty(),
            onBack = onBack,
            isOverArt = isOnArt,
            state = bar,
            titleContent = {
                AnimatedVisibility(
                    showsTitle && game != null,
                    enter = fadeIn(OnvoTheme.motion.fade()),
                    exit = fadeOut(OnvoTheme.motion.fade()),
                ) {
                    // The page has the same words as its heading.
                    Label(
                        game?.let { GameWords.title(it) }.orEmpty(),
                        Modifier.clearAndSetSemantics {},
                        OnvoTheme.type.headline,
                        OnvoTheme.colors.text,
                    )
                }
            },
        ) {
            if (game == null || state.isGone) return@OnvoTopBar
            if (!state.isLink) {
                IconButton(
                    OnvoIcon.Bookmark,
                    tr(if (game.isSaved) "games.unsave" else "games.save"),
                    { onIntent(GamePageIntent.ToggleSaved) },
                    surface = surface,
                    isOn = game.isSaved,
                )
            }
            if (state.isCreator) {
                IconButton(OnvoIcon.Share, tr("games.share"), { navigator.present(Sheet.ShareGame(game.id)) }, surface = surface)
            }
            if (state.canReport) MoreButton(state, game, surface)
        }
    }
}

@Composable
private fun MoreButton(
    state: GamePageState,
    game: Game,
    surface: IconButtonSurface,
) {
    val navigator = LocalNavigator.current
    val people = rememberPeopleActions()
    val creator = state.creator ?: game.maker()
    val isBlocked = rememberRelation(creator) == Relation.Blocked
    var isOpen by remember { mutableStateOf(false) }
    var asksToBlock by rememberSaveable { mutableStateOf(false) }
    val report = {
        // Nobody but the creator can take a link down, so the report is about the person.
        val sheet = if (state.isLink) Sheet.Report(ReportKind.User, game.creatorProfile.id) else Sheet.Report(ReportKind.Game, game.id)
        navigator.asMember(SignInReason.General) { navigator.present(sheet) }
    }
    Box {
        IconButton(OnvoIcon.More, tr("share.more"), { isOpen = true }, surface = surface)
        OnvoMenu(
            isOpen,
            { isOpen = false },
            buildList {
                if (!state.isCreator && !state.isLink) {
                    add(
                        MenuEntry(tr("feedback.title"), OnvoIcon.Chat) {
                            navigator.asMember(SignInReason.General) { navigator.present(Sheet.Feedback(game.id, game.title)) }
                        },
                    )
                }
                add(MenuEntry(tr(if (state.isLink) "games.report.creator" else "games.report.game"), OnvoIcon.Flag, onClick = report))
                when {
                    // Without an account there is no list of blocked people.
                    !state.isMember -> Unit
                    isBlocked ->
                        add(
                            MenuEntry(tr("postMenu.unblock", "username" to game.creator), OnvoIcon.Ban) {
                                people.setBlocked(creator, false)
                            },
                        )
                    else ->
                        add(
                            MenuEntry(tr("postMenu.block", "username" to game.creator), OnvoIcon.Ban, isDestructive = true) {
                                asksToBlock = true
                            },
                        )
                }
            },
        )
    }
    if (asksToBlock) {
        BlockDialog(creator, onDismiss = { asksToBlock = false }) {
            asksToBlock = false
            people.setBlocked(creator, true)
        }
    }
}

/** The person as far as the card of the game knows them. */
internal fun Game.maker() = Author(
    id = creatorProfile.id,
    username = creator,
    displayName = creatorProfile.displayName,
    avatarUrl = creatorProfile.avatarUrl,
)
