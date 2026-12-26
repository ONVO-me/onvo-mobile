package me.onvo.feature.player.sheet

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.games.Game
import me.onvo.feature.player.session.GraphicsOption
import me.onvo.feature.player.session.PlaySettings
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerReport
import me.onvo.feature.player.ui.PlayerState
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.RoomPerson

/** How the game looks, sounds and answers on this device, and the ways out of it. */
@Composable
internal fun GameSettingsPage(
    state: PlayerState,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) = PanelPage {
    AdaptiveRow(2) { index, modifier ->
        if (index == 0) {
            OnvoButton(
                tr("player.settings.resume"),
                { onIntent(PlayerIntent.Show(null)) },
                modifier,
                OnvoIcon.Play,
                size = ButtonSize.Large,
            )
        } else {
            OnvoButton(
                tr("player.bar.minimize"),
                {
                    onIntent(PlayerIntent.Show(null))
                    onIntent(PlayerIntent.Minimize)
                },
                modifier,
                OnvoIcon.ChevronDown,
                ButtonKind.Secondary,
                ButtonSize.Large,
            )
        }
    }
    val settings = state.session.settings
    val change = { next: PlaySettings -> onIntent(PlayerIntent.Settings(next)) }
    GroupedSection(isRaised = true) {
        ToggleRow(
            tr("player.settings.sound"),
            settings.sound,
            { change(settings.copy(sound = it)) },
            icon = if (settings.sound) OnvoIcon.Speaker else OnvoIcon.SpeakerOff,
        )
        if (state.isOnline) {
            ToggleRow(
                tr("player.settings.floatingChat"),
                state.chrome.showsFloatingChat,
                { onIntent(PlayerIntent.FloatingChat(it)) },
                icon = OnvoIcon.Chat,
            )
        }
        val isCollapsed = state.chrome.isCollapsed
        ActionRow(
            tr(if (isCollapsed) "player.settings.expand" else "player.settings.collapse"),
            { onIntent(PlayerIntent.Collapse(!isCollapsed)) },
            icon = if (isCollapsed) OnvoIcon.Expand else OnvoIcon.Minimize,
        )
    }
    if (state.session.graphicsOptions.isNotEmpty()) {
        GroupedSection(title = tr("player.settings.graphics"), isRaised = true) {
            for (option in state.session.graphicsOptions) {
                GraphicsRow(option, option.value(settings)) { change(settings.copy(graphics = settings.graphics + (option.wire to it))) }
            }
        }
    }
    if (state.session.hasLook) {
        // Games only learn the direction, 1 or -1.
        GroupedSection(title = tr("player.settings.camera"), isRaised = true) {
            ToggleRow(tr("player.settings.invertX"), settings.lookX < 0, { change(settings.copy(lookX = if (it) -1.0 else 1.0)) })
            ToggleRow(tr("player.settings.invertY"), settings.lookY < 0, { change(settings.copy(lookY = if (it) -1.0 else 1.0)) })
        }
    }
    GameActions(state, prompts, onIntent)
    OnvoButton(
        tr("player.bar.close"),
        {
            onIntent(PlayerIntent.Show(null))
            onIntent(PlayerIntent.Close)
        },
        Modifier.fillMaxWidth(),
        OnvoIcon.Close,
        ButtonKind.Destructive,
        ButtonSize.Large,
    )
}

@Composable
private fun GameActions(
    state: PlayerState,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) = GroupedSection(isRaised = true) {
    ActionRow(tr("player.load.reload"), { onIntent(PlayerIntent.Reload) }, icon = OnvoIcon.Refresh)
    val game = state.game?.takeUnless { state.session.isPreview }
    if (game != null && game.isLink) {
        // A private link has no page in the Store. The service takes a report about its maker.
        ActionRow(tr("games.report.creator"), { prompts.report = PlayerReport.OfPlayer(game.maker) }, icon = OnvoIcon.Flag)
    } else if (game != null) {
        ActionRow(tr("player.settings.share"), { onIntent(PlayerIntent.ShareGame) }, icon = OnvoIcon.Share)
        ActionRow(
            tr("player.settings.gamePage"),
            { onIntent(PlayerIntent.OpenGamePage) },
            icon = OnvoIcon.Games,
            accessory = RowAccessory.Chevron,
        )
        ActionRow(tr("player.settings.reportGame"), { prompts.report = PlayerReport.OfGame(game.id) }, icon = OnvoIcon.Flag)
    }
    if (state.room == null && state.session.hasSoloSave) {
        ActionRow(tr("player.settings.reset"), { prompts.asksToReset = true }, icon = OnvoIcon.Trash, isDestructive = true)
    }
}

private val Game.maker: RoomPerson
    get() = RoomPerson(creatorProfile.id, creator, creatorProfile.displayName, creatorProfile.avatarUrl)

/** One quality choice of the game: a switch, or a menu with its levels. */
@Composable
private fun GraphicsRow(
    option: GraphicsOption,
    value: GraphicsValue,
    onChange: (GraphicsValue) -> Unit,
) {
    val title = tr("player.settings.${option.wire}")
    if (value is GraphicsValue.Flag) {
        ToggleRow(title, value.value, { onChange(GraphicsValue.Flag(it)) })
    } else {
        val names = option.values.filterIsInstance<GraphicsValue.Choice>().map { it to tr("player.settings.${it.name}") }
        ChoiceRow(title, value, names, onChange)
    }
}
