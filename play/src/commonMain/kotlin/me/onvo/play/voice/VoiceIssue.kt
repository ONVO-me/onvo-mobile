package me.onvo.play.voice

/** Why nobody can be heard, or why the microphone is off. */
enum class VoiceIssue {
    /** The room gave no grant. */
    Access,

    /** The voice service could not be reached. */
    Signal,

    /** The service answered, but no audio could flow. */
    Media,
    Ended,
    Offline,

    MicrophoneDenied,
    MicrophoneMissing,
    MicrophoneBusy,

    /** A call or another app took the microphone for longer than a moment. */
    MicrophoneInterrupted,
    MicrophoneFailed,

    /** It is open, but the room does not get its audio. */
    SendFailed,
    ListenOnly,
}

/** How a [VoiceTransport] reports an issue it knows the name of. */
class VoiceException(
    val issue: VoiceIssue,
    cause: Throwable? = null,
) : Exception(issue.name, cause)
