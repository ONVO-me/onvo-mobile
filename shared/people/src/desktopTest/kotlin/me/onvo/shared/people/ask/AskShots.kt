package me.onvo.shared.people.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.test.Test
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author
import me.onvo.shared.tools.compose.AttachmentTool
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.QuestionSamples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class AskShots {
    private val member = AskState(me = QuestionSamples.leo)

    private fun shots(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = {
        spec,
        inner,
        ->
        OnvoTheme(spec.isDark, spec.language) { OnvoSheetHost { inner() } }
    }, content = content)

    /** Every face of the box below each other. */
    @Test
    fun box() = shots("ask-box", standardShots + extremeShots) {
        Column(
            Modifier
                .fillMaxSize()
                .background(OnvoTheme.colors.canvas)
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.page),
            Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            val states =
                listOf(
                    AskState(),
                    member.copy(text = "a".repeat(470).chunked(9).joinToString(" ").take(470)),
                    member.copy(
                        text = "What do you play?",
                        attachment = ComposerAttachment.Game(GameRef("m", title = "Mosslight", creator = "leo")),
                    ),
                    member.copy(text = "Hello there", phase = AskPhase.Refused(AskRefusal.Limited)),
                    AskState(phase = AskPhase.Sent(named = false)),
                    member.copy(phase = AskPhase.Sent(named = false)),
                    AskState(phase = AskPhase.Refused(AskRefusal.MembersOnly)),
                    member.copy(text = "Hi", phase = AskPhase.Sending()),
                )
            for (state in states) AskBoxContent(state, {}, {}, {})
        }
    }.let { }

    @Test
    fun editor() {
        editorShot("ask-editor", member, specs = standardShots + extremeShots)
        editorShot("ask-editor-named", member.copy(isNamed = true, text = "How long did the lighting take you?"), QuestionSamples.longName)
        editorShot("ask-editor-guest", AskState())
        editorShot("ask-editor-closed", member.copy(text = "Hi", phase = AskPhase.Refused(AskRefusal.FollowedOnly)))
    }

    private fun editorShot(
        name: String,
        state: AskState,
        person: Author = QuestionSamples.maya,
        specs: List<ShotSpec> = standardShots,
    ) = shots(name, specs) {
        Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) {
            AskEditorContent(person, state, {}, {}, if (state.isMember) AttachmentTool.entries - AttachmentTool.Game else emptyList())
        }
    }

    @Test
    fun privacy() = shots("ask-privacy") {
        Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) { AskPrivacyFacts() }
    }.let { }
}
