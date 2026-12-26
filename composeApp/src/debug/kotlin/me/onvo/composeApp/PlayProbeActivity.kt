package me.onvo.composeApp

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import me.onvo.domain.play.*
import me.onvo.feature.player.PlayCenterImpl
import me.onvo.feature.player.host.GameHostView
import me.onvo.feature.player.host.PlayerWindow
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.toPlayGame
import org.koin.android.ext.android.inject

/** Drives the engine by hand, before the screens of the player exist. */
class PlayProbeActivity : ComponentActivity() {
    private val center: PlayCenterImpl by inject()
    private var tapped = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) act(intent)
        addOnNewIntentListener { act(it) }
        lifecycleScope.launch {
            center.session.collect { session ->
                Log.i("PROBE", "session ${session?.gameId}")
                launch { session?.state?.distinctUntilChangedBy { listOf(it.phase, it.room?.status, it.entry, it.notice?.text, it.ending) }?.collect {
                    Log.i("PROBE", "+${SystemClock.elapsedRealtime() - tapped}ms phase=${it.phase} room=${it.room?.name}/${it.room?.status}/${it.room?.members?.size} entry=${it.entry} notice=${it.notice?.text} ending=${it.ending} error=${it.entryError}")
                } }
                launch { session?.voice?.state?.collect { Log.i("PROBE", "voice link=${it.link} mic=${it.mic} open=${it.openMics} listeners=${it.listeners} speaking=${it.speaking} issue=${it.micIssue} out=${it.output} int=${it.isInterrupted} paused=${it.isPaused}") } }
            }
        }
        lifecycleScope.launch { center.returnable.collect { Log.i("PROBE", "returnable $it") } }
        lifecycleScope.launch { center.stage.collect { Log.i("PROBE", "stage $it") } }
        setContent { Probe() }
    }

    private fun act(intent: Intent) {
        tapped = SystemClock.elapsedRealtime()
        val game = intent.getStringExtra("play")
        when (intent.getStringExtra("do")) {
            "login" -> lifecycleScope.launch {
                val auth: me.onvo.domain.account.AuthRepository by inject()
                Log.i("PROBE", "login ${auth.signIn(intent.getStringExtra("user").orEmpty(), "password123")::class.simpleName}")
            }
            "cancel" -> center.cancelRoomEntry()
            "sound" -> center.session.value?.let { it.setSettings(it.state.value.settings.copy(sound = !it.state.value.settings.sound)) }
            "crash" -> lifecycleScope.launch { center.session.value?.let { Log.i("PROBE", "phase ${it.phase}") } }
            "remove" -> lifecycleScope.launch { Log.i("PROBE", "removed ${center.removeDownload(game.orEmpty())}") }
            "minimize" -> center.minimize()
            "expand" -> center.expand()
            "close" -> center.close()
            "back" -> center.takeSeatBack()
            "leave" -> lifecycleScope.launch { center.leaveRoom() }
            "end" -> lifecycleScope.launch { Log.i("PROBE", "end ${center.endRoom()}") }
            "mic" -> center.session.value?.voice?.toggleMic()
            "reload" -> center.session.value?.reload()
            "prefetch" -> game?.let(center::prefetch)
            "create" -> game?.let { center.createRoom(RoomOptions("Probe room"), it) }
            "join" -> game?.let { center.join(intent.getStringExtra("room").orEmpty(), it) }
            else -> game?.let(center::play)
        }
    }

    @Composable
    private fun Probe() {
        val stage by center.stage.collectAsState()
        val session by center.session.collectAsState()
        val state = session?.state?.collectAsState()?.value
        PlayerWindow(stage, state?.game?.toPlayGame()?.orientation, state?.phase !is PlayPhase.Failed, center::expand)
        Box(Modifier.fillMaxSize().background(Color(0xFF20242E))) {
            if (stage == PlayStage.FullScreen) state?.host?.let { GameHostView(it, Modifier.fillMaxSize()) }
            Row(Modifier.statusBarsPadding().padding(8.dp)) {
                BasicText("${stage.name} ${state?.phase} ${state?.room?.name ?: "-"}", style = TextStyle(Color.White, 10.sp), modifier = Modifier.background(Color(0x80000000)).clickable { if (stage == PlayStage.FullScreen) center.minimize() else center.expand() }.padding(6.dp))
            }
        }
    }
}
