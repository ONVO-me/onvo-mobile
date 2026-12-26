package me.onvo.shared.tools

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.AudioBar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.platform.media.SoundPlayer
import me.onvo.platform.media.VoiceCapture
import me.onvo.shared.tools.voice.MicrophoneAnswer
import me.onvo.shared.tools.voice.RecordingBar
import me.onvo.shared.tools.voice.Waveform
import me.onvo.shared.tools.voice.rememberMicrophone
import org.koin.compose.koinInject

/** Longer than anybody listens to, and still a small file. */
private const val LONGEST_MS = 10 * 60_000L

/**
 * A bar in the place of the text field. It starts to record at once and asks for the microphone first.
 *
 * Leaving the app ends the recording and keeps what was said, because Android closes the
 * microphone then.
 */
@Composable
fun VoiceRecorder(
    onDone: (VoiceNote) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    capture: VoiceCapture = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val elapsed by capture.elapsedMs.collectAsStateWithLifecycle()
    var phase by remember { mutableStateOf(RecorderPhase.Waiting) }
    val levels = remember { mutableStateListOf<Float>() }

    fun finish() {
        if (phase != RecorderPhase.Recording) return
        phase = RecorderPhase.Waiting
        scope.launch {
            val file = capture.stop()
            if (file == null) {
                phase = RecorderPhase.TooShort
            } else {
                haptics.success()
                onDone(VoiceNote(file.path, file.mime, file.durationMs, Waveform.of(levels)))
            }
        }
    }

    val microphone =
        rememberMicrophone { answer ->
            when (answer) {
                MicrophoneAnswer.Allowed ->
                    scope.launch {
                        levels.clear()
                        phase = if (capture.start()) RecorderPhase.Recording else RecorderPhase.Broken
                        if (phase == RecorderPhase.Recording) haptics.select()
                    }
                MicrophoneAnswer.Denied -> phase = RecorderPhase.Denied
                MicrophoneAnswer.Blocked -> phase = RecorderPhase.Blocked
            }
        }
    LaunchedEffect(microphone) { microphone.ask() }
    LaunchedEffect(phase) { if (phase == RecorderPhase.Recording) capture.elapsedMs.collect { levels += capture.level.value } }
    LaunchedEffect(elapsed >= LONGEST_MS) { if (elapsed >= LONGEST_MS) finish() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { finish() }
    // Without this the microphone would stay open when the chat closes.
    DisposableEffect(capture) { onDispose { capture.cancel() } }

    val cancel = {
        capture.cancel()
        onCancel()
    }
    if (phase == RecorderPhase.Recording || phase == RecorderPhase.Waiting) {
        RecordingBar(elapsed, levels, phase == RecorderPhase.Recording, ::finish, cancel, modifier)
    } else {
        RecorderNote(phase, { if (phase == RecorderPhase.Blocked) microphone.openSettings() else microphone.ask() }, cancel, modifier)
    }
}

internal enum class RecorderPhase { Waiting, Recording, TooShort, Broken, Denied, Blocked }

/** Why nothing is being recorded, and what helps. */
@Composable
internal fun RecorderNote(
    phase: RecorderPhase,
    onAction: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (words, action) =
        when (phase) {
            RecorderPhase.TooShort -> "tools.voice.tooShort" to "tools.voice.again"
            RecorderPhase.Denied -> "tools.voice.denied" to "tools.voice.allow"
            RecorderPhase.Blocked -> "tools.voice.blocked" to "tools.voice.settings"
            else -> "tools.voice.broken" to "tools.voice.again"
        }
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(OnvoIcon.Close, tr("common.close"), onClose)
        Text(
            tr(words),
            Modifier.weight(1f).padding(horizontal = OnvoSpacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
        )
        OnvoButton(tr(action), onAction, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}

/**
 * Plays a voice note.
 *
 * @param id a name that is unique on the screen, such as the ID of the message.
 * @param source an https address or the path of a file.
 */
@Composable
fun VoiceNotePlayer(
    id: String,
    source: String,
    durationMs: Long,
    waveform: ImmutableList<Float>,
    modifier: Modifier = Modifier,
    /** True on the lemon bubble of the own messages. */
    isOwn: Boolean = false,
    player: SoundPlayer = koinInject(),
) {
    val state by player.state.collectAsStateWithLifecycle()
    val position by player.position.collectAsStateWithLifecycle()
    val isMine = state.id == id
    val color = if (isOwn) OnvoTheme.colors.onAction else OnvoTheme.colors.text
    // A note that scrolls away goes on. One whose chat is closed does not, see SoundPlayer.stop().
    AudioBar(
        isPlaying = isMine && state.isPlaying,
        positionMs = if (isMine) position else 0,
        durationMs = state.durationMs.takeIf { isMine && it > 0 } ?: durationMs,
        onToggle = { player.toggle(id, source) },
        onSeek = { place ->
            // Jumping in a note that is not loaded yet starts it.
            if (!isMine) player.toggle(id, source)
            player.seekTo(place)
        },
        modifier = modifier,
        levels = waveform,
        isLoading = isMine && state.isLoading,
        color = color,
    )
}
