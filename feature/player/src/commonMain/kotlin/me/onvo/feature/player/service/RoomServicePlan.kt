package me.onvo.feature.player.service

/** What keeps the app running for a room. */
enum class ServiceKind {
    /** The room has the audio of the phone. Lasts for as long as the voice does. */
    Voice,

    /** Voice with an open microphone. The system shows that it is on. */
    Microphone,

    /**
     * A room without voice while the player looks at something else. The system allows a few
     * minutes, and no kind of service exists for more.
     */
    Glance,
}

/** Null when nothing has to go on outside the app. */
internal fun serviceKind(
    room: OngoingRoom?,
    isInBackground: Boolean,
): ServiceKind? = when {
    room == null -> null
    room.hasVoice && room.isMicOn == true -> ServiceKind.Microphone
    room.hasVoice -> ServiceKind.Voice
    isInBackground -> ServiceKind.Glance
    else -> null
}
