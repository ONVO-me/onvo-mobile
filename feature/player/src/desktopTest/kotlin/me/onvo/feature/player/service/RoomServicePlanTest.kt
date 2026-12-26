package me.onvo.feature.player.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoomServicePlanTest {
    private val room =
        OngoingRoom(
            gameId = "moss",
            gameTitle = "Moss",
            artUrl = null,
            roomId = "room",
            roomName = "Treehouse",
            people = 2,
            isMicOn = null,
            hasVoice = false,
            isPaused = false,
            isReconnecting = false,
            isHost = false,
        )

    @Test
    fun aRoomWithVoiceRunsFromTheStart() {
        val voice = room.copy(hasVoice = true, isMicOn = false)
        assertEquals(ServiceKind.Voice, serviceKind(voice, isInBackground = false))
        assertEquals(ServiceKind.Microphone, serviceKind(voice.copy(isMicOn = true), isInBackground = true))
        assertEquals(ServiceKind.Voice, serviceKind(voice.copy(isMicOn = null), isInBackground = true))
    }

    @Test
    fun aRoomWithoutVoiceNeedsNothingWhileItIsOnScreen() {
        assertNull(serviceKind(room, isInBackground = false))
        assertEquals(ServiceKind.Glance, serviceKind(room, isInBackground = true))
        assertNull(serviceKind(null, isInBackground = true))
    }
}
