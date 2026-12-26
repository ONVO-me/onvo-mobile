package me.onvo.feature.games.page

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.ContentText
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route

/**
 * What the creator says about the game. Shown in the language of the app where the creator wrote
 * it, with the way back to the words it was written in first.
 */
@Composable
internal fun GameDescription(
    game: Game,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val translated = game.text(LocalLanguage.current).description.trim()
    val original = game.description.trim()
    if (translated.isEmpty() && original.isEmpty()) return
    var showsOriginal by rememberSaveable(game.id) { mutableStateOf(false) }
    Column(modifier.animateContentSize(OnvoTheme.motion.layout()), Arrangement.spacedBy(OnvoSpacing.xs)) {
        ContentText(
            if (showsOriginal) original else translated.ifEmpty { original },
            maxLines = 4,
            isExpandable = true,
            onMention = { navigator.open(Route.Profile(it)) },
            onLink = navigator::openUrl,
        )
        if (translated.isNotEmpty() && original.isNotEmpty() && translated != original) {
            OnvoButton(
                tr(if (showsOriginal) "games.page.translation" else "games.page.original"),
                { showsOriginal = !showsOriginal },
                icon = OnvoIcon.Language,
                kind = ButtonKind.Plain,
                size = ButtonSize.Small,
            )
        }
    }
}
