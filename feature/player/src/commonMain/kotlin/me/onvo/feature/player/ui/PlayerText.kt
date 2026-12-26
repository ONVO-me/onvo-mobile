package me.onvo.feature.player.ui

import kotlin.math.ceil
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.feature.player.chat.ChatAvailability
import me.onvo.feature.player.chat.ChatRow
import me.onvo.feature.player.room.RoomActivity
import me.onvo.feature.player.room.RoomLimit
import me.onvo.feature.player.room.RoomPhoto
import me.onvo.feature.player.room.SeatStanding
import me.onvo.feature.player.room.SeatVoice
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait

/** Words of the player that need more than a key. */
object PlayerText {
    private val language: String get() = Strings.language.value

    private fun tr(
        key: String,
        vararg values: Pair<String, Any?>,
    ) = Strings.text("player.$key", *values)

    fun title(game: Game?): String = game?.text(language)?.title.orEmpty()

    /** "3 / 8", in this order in both writing directions. */
    fun fraction(
        used: Int,
        total: Int,
    ): String = OnvoFormat.leftToRight("$used / $total")

    fun handle(username: String): String = OnvoFormat.leftToRight("@$username")

    /** Texts next to each other, without the empty ones. */
    fun line(vararg parts: String?): String = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")

    // Time

    fun time(
        millis: Long,
        is24Hour: Boolean,
    ): String = OnvoFormat.time(Instant.fromEpochMilliseconds(millis), is24Hour)

    fun day(day: ChatRow.Day): String = when (day) {
        ChatRow.Day.Today -> tr("chat.today")
        ChatRow.Day.Yesterday -> tr("chat.yesterday")
        is ChatRow.Day.Earlier -> OnvoFormat.weekday(day.time)
    }

    /** "1 minute 12 seconds left", for TalkBack. */
    fun timeLeft(seconds: Int): String {
        val minutes = seconds / 60
        val rest = seconds % 60
        val words =
            listOfNotNull(
                if (minutes > 0) Strings.plural("player.time.minutes", minutes) else null,
                if (rest > 0 || minutes == 0) Strings.plural("player.time.seconds", rest) else null,
            ).joinToString(" ")
        return tr("a11y.timeLeft", "time" to words)
    }

    // Countries

    fun country(code: String?): OnvoCountry? = code?.let { OnvoCountry.byCode[it.uppercase()] }

    private fun flags(codes: List<String>): String {
        val shown = codes.take(3).mapNotNull { country(it)?.flag }.joinToString("")
        return if (codes.size > 3) "$shown ${OnvoFormat.leftToRight("+${codes.size - 3}")}" else shown
    }

    // Rooms

    fun activity(activity: RoomActivity): String =
        Strings.plural("player.activity", activity.rooms, "playing" to activity.playing, "rooms" to activity.rooms)

    fun roomName(room: RoomListing): String = country(room.creatorCountry)?.let { "${it.flag} ${room.name}" } ?: room.name

    private fun limit(limit: RoomLimit): String = when (limit) {
        is RoomLimit.Countries -> tr("facts.countries") + " " + flags(limit.codes)
        RoomLimit.Locked -> tr("facts.locked")
        RoomLimit.Full -> tr("facts.full")
        RoomLimit.Code -> tr("facts.code")
        RoomLimit.Approval -> tr("facts.approval")
    }

    fun access(room: RoomListing): String = tr(if (room.listed) "facts.public" else "facts.private")

    fun limits(room: RoomListing): String = RoomLimit.all(room).joinToString(" · ") { limit(it) }

    fun facts(
        room: RoomListing,
        showsSeats: Boolean,
    ): String = line(
        tr("facts.playing", "count" to room.playing),
        if (showsSeats) tr("facts.seats", "occupied" to room.occupied, "capacity" to room.capacity) else null,
        limits(room),
    )

    fun plan(
        policy: RoomPolicy,
        is24Hour: Boolean,
    ): String {
        val end = policy.expiresAt?.let { Instant.fromEpochMilliseconds(it.toLong()) }
        return line(
            tr(if (policy.tier == "free") "plan.free" else "plan.plus"),
            if (end == null) {
                tr("plan.noLimit")
            } else {
                tr("plan.ends", "time" to line(OnvoFormat.day(end), OnvoFormat.time(end, is24Hour)))
            },
            if (policy.voiceIncluded) null else tr("plan.voiceOff"),
        )
    }

    fun plan(benefits: RoomBenefits): String {
        val lifetime = benefits.lifetimeSeconds
        return line(
            tr(if (benefits.tier == "free") "plan.free" else "plan.plus"),
            if (lifetime == null) tr("plan.noLimit") else tr("plan.minutes", "minutes" to ceil(lifetime / 60).toInt()),
            Strings.plural("player.plan.hosted", benefits.hostedRooms),
            Strings.plural("player.plan.sessions", benefits.playSessions),
            if (benefits.voiceIncluded) tr("plan.voice", "kbps" to benefits.audioBitrate / 1000) else tr("plan.voiceNeedsPlus"),
            if (benefits.prioritySeconds > 0) tr("plan.priority") else null,
        )
    }

    /** The one sentence about who can come in. */
    fun accessNote(room: RoomListing): String = tr(
        when {
            room.locked -> "room.noteLocked"
            room.requiresCode -> "room.noteCode"
            room.listed -> "room.notePublic"
            else -> "room.notePrivate"
        },
    )

    // Seats

    private fun standing(standing: SeatStanding): String = tr(
        when (standing) {
            SeatStanding.Reconnecting -> "member.reconnecting"
            SeatStanding.Host -> "member.owner"
            SeatStanding.Moderator -> "member.moderator"
            SeatStanding.Spectator -> "member.spectator"
            SeatStanding.Player -> "member.role"
        },
    )

    /** Everything about a seat below its name. */
    fun seat(
        seat: RoomMember,
        room: RoomSnapshot,
    ): String = line(
        country(seat.country)?.label(language),
        standing(SeatStanding.of(seat, room.hostID)),
        if (seat.ready) tr("member.ready") else null,
        seat.group?.let { id ->
            room.channels.groups
                .firstOrNull { it.id == id }
                ?.label
        },
        seat.role?.let { tr("member.gameRole", "role" to it) },
        when {
            seat.textMuted && seat.voiceMuted -> tr("member.muted")
            seat.textMuted -> tr("member.textMuted")
            seat.voiceMuted -> tr("member.micMuted")
            else -> null
        },
    )

    fun seatVoice(voice: SeatVoice): String = tr(
        when (voice) {
            SeatVoice.Silenced -> "voice.silenced"
            SeatVoice.Speaking -> "voice.speaking"
            SeatVoice.MicOn -> "voice.micOn"
            SeatVoice.Listening -> "voice.listening"
        },
    )

    // Voice

    fun status(status: VoiceStatus): String = tr(
        when (status) {
            VoiceStatus.Off -> "voice.off"
            VoiceStatus.Reconnecting -> "voice.reconnecting"
            is VoiceStatus.Failed -> "voice.offline"
            VoiceStatus.Paused -> "voice.paused"
            VoiceStatus.Connecting -> "voice.connecting"
            VoiceStatus.ListenOnly -> "voice.listenOnly"
            VoiceStatus.Live -> "voice.micOn"
            VoiceStatus.Starting -> "voice.starting"
            VoiceStatus.MicOff -> "voice.micOff"
            VoiceStatus.Interrupted -> "voice.call"
        },
    )

    fun mic(state: MicState): String = tr(
        when (state) {
            MicState.Plus -> "voice.plusLabel"
            MicState.ListenOnly -> "voice.listenOnly"
            MicState.Live -> "voice.muteLabel"
            MicState.Opening -> "voice.cancelLabel"
            MicState.Off, MicState.Hidden -> "voice.turnOnLabel"
        },
    )

    // Waiting

    /** What a state of waiting says, and more about it when there is more to say. */
    fun wait(entry: RoomEntryState): Pair<String, String?> = when (entry) {
        RoomEntryState.Idle -> tr("wait.joining") to null
        is RoomEntryState.Entering -> tr(if (entry.creating) "wait.creating" else "wait.joining") to null
        is RoomEntryState.Waiting ->
            when (val wait = entry.wait) {
                is RoomWait.Queue -> tr("wait.queue", "position" to wait.position) to tr("wait.queueBody")
                is RoomWait.Approval -> tr("wait.approval") to tr("wait.approvalBody")
                RoomWait.Capacity -> tr("wait.capacity") to tr("wait.capacityBody")
            }
    }

    // Chat

    fun conversation(
        target: RoomChatTarget,
        room: RoomSnapshot,
        name: (String) -> String,
    ): String = when (target) {
        RoomChatTarget.Room -> tr("chat.targetRoom")
        RoomChatTarget.Group ->
            tr(
                "chat.targetGroup",
                "group" to
                    room.audience.group
                        ?.label
                        .orEmpty(),
            )
        is RoomChatTarget.Direct -> tr("chat.targetPrivate", "name" to name(target.seat))
    }

    fun placeholder(
        availability: ChatAvailability,
        target: RoomChatTarget,
    ): String = tr(
        when (availability) {
            ChatAvailability.Ready ->
                when (target) {
                    RoomChatTarget.Room -> "chat.messageRoom"
                    RoomChatTarget.Group -> "chat.messageGroup"
                    is RoomChatTarget.Direct -> "chat.messagePrivate"
                }
            ChatAvailability.Muted -> "chat.muted"
            ChatAvailability.Reconnecting -> "presence.reconnecting"
            ChatAvailability.ReadOnly -> "chat.readOnly"
            ChatAvailability.Off -> "chat.off"
        },
    )
}

/** The picture, only from ONVO's own servers. Another one would learn who is in which room. */
val RoomPerson.photo: String? get() = avatarUrl?.takeIf(RoomPhoto::isTrusted)

val RoomPerson.name: String get() = displayName?.takeIf { it.isNotEmpty() } ?: "@$username"

/** The same person for the parts of the app that know accounts. */
val RoomPerson.author: Author
    get() =
        Author(
            id = id,
            username = username,
            displayName = displayName,
            avatarUrl = photo,
            isVerified = isVerified,
            membershipBadge = membershipBadge,
            creatorBadge = creatorBadge,
            badges = badges.orEmpty().toImmutableList(),
        )
