package me.onvo.feature.player.room

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.feature.player.session.PlayerWords
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCommand

/** A switch of the room. It moves with the finger and goes back when the room refuses. */
enum class RoomSwitch {
    Listed,
    Approval,
    Chat,
    Voice,
    ;

    fun command(isOn: Boolean): RoomCommand = when (this) {
        Listed -> RoomCommand.Listed(isOn)
        Approval -> RoomCommand.Approval(isOn)
        Chat -> RoomCommand.ChatEnabled(isOn)
        Voice -> RoomCommand.VoiceEnabled(isOn)
    }
}

/** What is on its way to the room, and what came of it. */
data class RoomControlState(
    /** Names of running commands, such as `kick/7f2a`. */
    val busy: PersistentSet<String> = persistentSetOf(),
    private val expected: PersistentMap<RoomSwitch, Boolean> = persistentMapOf(),
    val error: String? = null,
    /** Turning on voice needs a room hosted with ONVO Plus. */
    val needsPlus: Boolean = false,
) {
    fun isBusy(name: String): Boolean = name in busy

    fun value(
        item: RoomSwitch,
        now: Boolean,
    ): Boolean = expected[item] ?: now

    internal fun isMoving(item: RoomSwitch) = item in expected

    internal fun expecting(
        item: RoomSwitch,
        value: Boolean?,
    ) = copy(expected = if (value == null) expected.remove(item) else expected.put(item, value))
}

/** Commands to the room, apart from the switches they wait for an answer. It belongs to the main thread. */
class RoomControlModel(
    private val desk: RoomDesk,
    private val scope: CoroutineScope,
    private val haptics: Haptics,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    private val current = MutableStateFlow(RoomControlState())
    val state: StateFlow<RoomControlState> = current.asStateFlow()

    /** Every change sends all channels, so the next one waits for the answer to the last. */
    private var channelQueue: Job? = null
    private var errorTimer: Job? = null

    /** Answers to the last room no longer matter in the next one. */
    private var visit = 0

    fun reset() {
        visit += 1
        errorTimer?.cancel()
        channelQueue?.cancel()
        channelQueue = null
        current.value = RoomControlState()
    }

    fun clearError() {
        errorTimer?.cancel()
        change { copy(error = null) }
    }

    fun set(
        item: RoomSwitch,
        isOn: Boolean,
    ) {
        if (current.value.isMoving(item)) return
        change { expecting(item, isOn) }
        val visit = visit
        scope.launch {
            send(item.command(isOn))
            if (visit == this@RoomControlModel.visit) change { expecting(item, null) }
        }
    }

    /** @param name a command that is still running is not sent twice. */
    fun run(
        name: String,
        command: RoomCommand,
        haptic: Haptic? = null,
    ) {
        if (current.value.isBusy(name)) return
        change { copy(busy = busy.add(name)) }
        val visit = visit
        scope.launch {
            if (send(command) && haptic != null) haptics.play(haptic)
            if (visit == this@RoomControlModel.visit) change { copy(busy = busy.remove(name)) }
        }
    }

    fun edit(edit: ChannelEdit) {
        val previous = channelQueue
        channelQueue =
            scope.launch {
                previous?.join()
                val channels = desk.room?.channels ?: return@launch
                val next = edit.applied(channels)
                if (next != channels) send(RoomCommand.Channels(next))
            }
    }

    private suspend fun send(command: RoomCommand): Boolean {
        val visit = visit
        clearError()
        try {
            desk.perform(command)
        } catch (error: PlayError) {
            if (visit == this.visit) complain(error)
            return false
        }
        if (command is RoomCommand.VoiceEnabled) change { copy(needsPlus = false) }
        return true
    }

    private fun complain(refusal: PlayError) {
        change {
            copy(
                error = PlayerWords.errorText(refusal, inRoom = true),
                needsPlus = needsPlus || refusal.code == "voice_plus_required",
            )
        }
        haptics.failure()
        errorTimer =
            scope.launch {
                sleep(ERROR_STAY)
                change { copy(error = null) }
            }
    }

    private fun change(edit: RoomControlState.() -> RoomControlState) {
        current.value = current.value.edit()
    }

    private companion object {
        val ERROR_STAY = 6.seconds
    }
}
