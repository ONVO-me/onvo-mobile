package me.onvo.shared.cards.game

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.games.Game

/** What a long press on a game offers: play, save, share, its creator, and a report. */
@Composable
fun gameMenu(
    game: Game,
    taps: GameTaps = gameTaps(),
): List<MenuEntry> = buildList {
    add(MenuEntry(tr(taps.playKey(game)), OnvoIcon.Play) { taps.play(game) })
    // The API keeps no shelf and takes no reports for a private link.
    if (!game.isLink) {
        add(MenuEntry(tr(if (game.isSaved) "games.unsave" else "games.save"), OnvoIcon.Bookmark) { taps.setSaved(game, !game.isSaved) })
    }
    add(MenuEntry(tr("games.share"), OnvoIcon.Share) { taps.share(game) })
    add(MenuEntry(tr("games.menu.creator", "name" to GameWords.creatorName(game)), OnvoIcon.Person) { taps.openCreator(game) })
    if (!taps.isOwn(game) && !game.isLink) {
        add(MenuEntry(tr("games.report.game"), OnvoIcon.Flag, isDestructive = true, startsSection = true) { taps.report(game) })
    }
}

/**
 * Reads a whole card as one element and opens [items] with a long press. For TalkBack the small
 * buttons of the card are actions of that element.
 */
@Composable
internal fun Modifier.cardVoice(
    words: String,
    items: List<MenuEntry>,
    header: String?,
    onOpen: () -> Unit,
    hint: String? = null,
): Modifier = contextMenu(items, header).clearAndSetSemantics {
    contentDescription = words
    role = Role.Button
    onClick(hint) {
        onOpen()
        true
    }
    customActions =
        items.map { entry ->
            CustomAccessibilityAction(entry.title) {
                entry.onClick()
                true
            }
        }
}
