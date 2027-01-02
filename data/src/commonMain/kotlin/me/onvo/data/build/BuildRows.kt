package me.onvo.data.build

import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.games.gameManifest
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.CreatorEngagement
import me.onvo.domain.build.CreatorReport
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImage
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameText

internal fun JsonRow.project() = Project(
    id = text("game") ?: missing("game"),
    listing = gameManifest(),
    latest = int("latest") ?: missing("latest"),
    live = int("live"),
    updatedAt = text("updated_at") ?: missing("updated_at"),
    review = row("latest_review")?.gameReview(),
    liveReview = row("live_review")?.gameReview(),
    link = row("play_link")?.gamePlayLink(),
    // Only an answer that is about the whole project has it. See ProjectShelf.
    isListingChanged = flag("draft_changed"),
    galleryLimit = int("gallery_limit"),
    notified = int("notified"),
    pageUrl = text("page_url"),
)

internal fun JsonRow.gameReview() = GameReview(
    version = int("version") ?: missing("version"),
    decision = GameReview.Decision.of(text("decision")),
    issues = texts("issues").map(GameReview::Issue).toImmutableList(),
    reviewedAt = date("reviewed_at"),
    note = text("note"),
    submittedAt = date("submitted_at"),
)

internal fun JsonRow.gamePlayLink() = GamePlayLink(
    id = text("id") ?: missing("id"),
    version = int("version") ?: missing("version"),
    guests = flag("guests", or = false),
)

internal fun JsonRow.gameBuild() = GameBuild(
    game = text("game") ?: missing("game"),
    version = int("version") ?: missing("version"),
    sha256 = text("sha256") ?: missing("sha256"),
    createdAt = date("created_at"),
    manifest = gameManifest(),
    review = row("review")?.gameReview(),
    creator = text("creator"),
    storeStatus = text("store_status"),
)

internal fun JsonRow.gameImpact() = GameImpact(live = int("live"), players = int("players"), rooms = int("rooms"))

internal fun JsonRow.creatorReport(): CreatorReport {
    val totals = row("totals")?.reportMetrics() ?: CreatorReport.Metrics()
    val measured =
        row("timing")?.let { timing ->
            val starts = timing.int("measuredStarts") ?: timing.int("measured_starts")
            val seconds = timing.int("measuredSeconds") ?: timing.int("measured_seconds")
            if (starts != null && seconds != null) CreatorReport.Timing(starts, seconds) else null
        }
    return CreatorReport(
        online = int("online") ?: 0,
        totals = totals,
        timing = measured?.takeIf { it.fits(totals) },
        previous = row("previous")?.reportMetrics() ?: CreatorReport.Metrics(),
        daily = list("daily") { CreatorReport.Day(day = it.text("day") ?: it.missing("day"), metrics = it.reportMetrics()) }.toImmutableList(),
        sources =
            list("sources") {
                CreatorReport.Source(
                    source = it.text("source") ?: it.missing("source"),
                    opens = it.int("opens") ?: 0,
                    starts = it.int("starts") ?: 0,
                    players = it.int("players"),
                )
            }.toImmutableList(),
        retention =
            list("retention") {
                CreatorReport.Retention(
                    day = it.int("day") ?: it.missing("day"),
                    cohort = it.int("cohort") ?: 0,
                    retained = it.int("retained") ?: 0,
                )
            }.toImmutableList(),
        games =
            list("games") {
                CreatorReport.GameRank(
                    game = it.text("game") ?: it.missing("game"),
                    starts = it.int("starts") ?: 0,
                    players = it.int("players") ?: 0,
                    seconds = it.int("seconds") ?: 0,
                )
            }.toImmutableList(),
        versions =
            list("versions") {
                CreatorReport.Version(
                    game = it.text("game").orEmpty(),
                    version = it.int("version") ?: it.missing("version"),
                    starts = it.int("starts") ?: 0,
                    seconds = it.int("seconds") ?: 0,
                    errors = it.int("errors") ?: 0,
                )
            }.toImmutableList(),
        campaigns =
            list("campaigns") {
                CreatorReport.Campaign(
                    id = it.id("id") ?: it.missing("id"),
                    impressions = it.int("impressions") ?: 0,
                    interactions = it.int("interactions") ?: 0,
                    reach = it.int("reach") ?: 0,
                    visits = it.int("visits") ?: 0,
                )
            }.toImmutableList(),
    )
}

internal fun JsonRow.creatorEngagement(): CreatorEngagement = CreatorEngagement(
    asOf = int("asOf") ?: int("as_of") ?: 0,
    sessions = int("sessions") ?: 0,
    withTime = int("withTime") ?: int("with_time") ?: 0,
    activeP50Seconds = int("activeP50Seconds") ?: int("active_p50_seconds") ?: 0,
    activeP90Seconds = int("activeP90Seconds") ?: int("active_p90_seconds") ?: 0,
    activeSeconds = int("activeSeconds") ?: int("active_seconds") ?: 0,
    meaningful = int("meaningful") ?: 0,
    peakMinutePlayers = int("peakMinutePlayers") ?: int("peak_minute_players") ?: 0,
    peakMinuteAt = long("peakMinuteAt") ?: long("peak_minute_at") ?: 0L,
    members = int("members") ?: 0,
    memberSeconds = int("memberSeconds") ?: int("member_seconds") ?: 0,
    players = int("players") ?: 0,
    replayers = int("replayers") ?: 0,
    dau = int("dau") ?: 0,
    wau = int("wau") ?: 0,
    mau = int("mau") ?: 0,
    mature7 = int("mature7") ?: 0,
    back7 = int("back7") ?: 0,
    mature30 = int("mature30") ?: 0,
    back30 = int("back30") ?: 0,
    attempted = int("attempted") ?: 0,
    ready = int("ready") ?: 0,
    failed = int("failed") ?: 0,
    cancelled = int("cancelled") ?: 0,
    unresolved = int("unresolved") ?: 0,
    timed = int("timed") ?: 0,
    readyP50Ms = int("readyP50Ms") ?: int("ready_p50_ms") ?: 0,
    readyP95Ms = int("readyP95Ms") ?: int("ready_p95_ms") ?: 0,
    within2s = int("within2s") ?: 0,
    within5s = int("within5s") ?: 0,
    within10s = int("within10s") ?: 0,
    web = int("web") ?: 0,
    ios = int("ios") ?: 0,
    android = int("android") ?: 0,
    desktop = int("desktop") ?: 0,
    network = int("network") ?: 0,
    archive = int("archive") ?: 0,
    runtime = int("runtime") ?: 0,
    timeout = int("timeout") ?: 0,
    exposures = int("exposures") ?: 0,
    opened = int("opened") ?: 0,
    converted = int("converted") ?: 0,
    hourly =
        list("hourly") {
            CreatorEngagement.Hour(
                at = it.long("at") ?: it.missing("at"),
                players = it.int("players") ?: 0,
                attempts = it.int("attempts") ?: 0,
                errors = it.int("errors") ?: 0,
            )
        }.toImmutableList(),
    countries =
        if ("countries" in this) {
            list("countries") {
                CreatorEngagement.Country(
                    country = it.text("country") ?: it.missing("country"),
                    players = it.int("players") ?: 0,
                    starts = it.int("starts") ?: 0,
                    returning = it.int("returning") ?: 0,
                    seconds = it.int("seconds") ?: 0,
                    withTime = it.int("withTime") ?: it.int("with_time") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
    regions =
        if ("regions" in this) {
            list("regions") {
                CreatorEngagement.Region(
                    area = it.text("area") ?: it.missing("area"),
                    players = it.int("players") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
    devices =
        if ("devices" in this) {
            list("devices") {
                CreatorEngagement.Device(
                    family = it.text("family") ?: it.missing("family"),
                    name = it.text("name") ?: it.missing("name"),
                    starts = it.int("starts") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
    rooms =
        row("rooms")?.let { r ->
            CreatorEngagement.Rooms(
                created = r.int("created") ?: 0,
                switches = r.int("switches") ?: 0,
                closed = r.int("closed") ?: 0,
                joins = r.int("joins") ?: 0,
                spectators = r.int("spectators") ?: 0,
                leaves = r.int("leaves") ?: 0,
                reconnects = r.int("reconnects") ?: 0,
                secondPlayer = r.int("secondPlayer") ?: r.int("second_player") ?: 0,
                secondPlayerMs = r.int("secondPlayerMs") ?: r.int("second_player_ms") ?: 0,
                approvalWaits = r.int("approvalWaits") ?: r.int("approval_waits") ?: 0,
                approvalWaitMs = r.int("approvalWaitMs") ?: r.int("approval_wait_ms") ?: 0,
                recovered = r.int("recovered") ?: 0,
                recoveryMs = r.int("recoveryMs") ?: r.int("recovery_ms") ?: 0,
                playerSeconds = r.int("playerSeconds") ?: r.int("player_seconds") ?: 0,
            )
        },
    storage =
        row("storage")?.let { s ->
            CreatorEngagement.Storage(
                read = s.int("read") ?: 0,
                wrote = s.int("wrote") ?: 0,
                both = s.int("both") ?: 0,
            )
        },
    invites =
        if ("invites" in this) {
            list("invites") {
                CreatorEngagement.Invite(
                    channel = it.text("channel") ?: it.missing("channel"),
                    sent = it.int("sent") ?: 0,
                    interested = it.int("interested") ?: 0,
                    joined = it.int("joined") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
    performance =
        row("performance")?.let { p ->
            CreatorEngagement.Performance(
                samples = p.int("samples") ?: 0,
                downloadMs = p.int("downloadMs") ?: p.int("download_ms") ?: 0,
                verifyMs = p.int("verifyMs") ?: p.int("verify_ms") ?: 0,
                mountMs = p.int("mountMs") ?: p.int("mount_ms") ?: 0,
                archiveBytes = p.long("archiveBytes") ?: p.long("archive_bytes") ?: 0L,
                frameSamples = p.int("frameSamples") ?: p.int("frame_samples") ?: 0,
                slowFrames = p.int("slowFrames") ?: p.int("slow_frames") ?: 0,
                taskSamples = p.int("taskSamples") ?: p.int("task_samples") ?: 0,
                slowTasks = p.int("slowTasks") ?: p.int("slow_tasks") ?: 0,
            )
        },
    milestones =
        if ("milestones" in this) {
            list("milestones") {
                CreatorEngagement.Milestone(
                    slot = it.int("slot") ?: it.missing("slot"),
                    started = it.int("started") ?: 0,
                    completed = it.int("completed") ?: 0,
                    failed = it.int("failed") ?: 0,
                    objectives = it.int("objectives") ?: 0,
                    tutorials = it.int("tutorials") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
    releases =
        if ("releases" in this) {
            list("releases") {
                CreatorEngagement.Release(
                    version = it.int("version") ?: it.missing("version"),
                    guests = it.int("guests") ?: 0,
                    free = it.int("free") ?: 0,
                    plus = it.int("plus") ?: 0,
                    creators = it.int("creators") ?: 0,
                )
            }.toImmutableList()
        } else {
            null
        },
)

private fun JsonRow.reportMetrics(): CreatorReport.Metrics = CreatorReport.Metrics(
    opens = int("opens") ?: 0,
    starts = int("starts") ?: 0,
    players = int("players") ?: 0,
    seconds = int("seconds") ?: 0,
    guests = int("guests") ?: 0,
    free = int("free") ?: 0,
    plus = int("plus") ?: 0,
    creators = int("creators") ?: 0,
    multiplayer = int("multiplayer") ?: 0,
    memberLikes = int("memberLikes") ?: int("member_likes") ?: 0,
    rooms = int("rooms") ?: 0,
    joins = int("joins") ?: 0,
    errors = int("errors") ?: 0,
    impressions = int("impressions") ?: 0,
    returning = int("returning") ?: 0,
    saves = int("saves") ?: 0,
    ratings = int("ratings") ?: 0,
    shares = int("shares") ?: 0,
)

// What goes to the server

internal fun NewGame.body(): JsonElement = jsonBody("game" to id, *listing.fields(old = null).toTypedArray())

internal fun GameEdit.body(): JsonElement = jsonBody(
    // Refused when the project was edited somewhere else since it was read.
    "expected_update" to base.updatedAt,
    *listing.fields(old = base.listing).toTypedArray(),
    "gallery" to gallery?.map { it.body() },
)

private fun GameImage.body(): JsonElement = when (this) {
    is GameImage.Existing -> jsonBody("existing" to index)
    is GameImage.Uploaded -> jsonBody("file_id" to fileId)
}

/** Only what differs from [old], because the server keeps every field that is left out. */
private fun GameManifest.fields(old: GameManifest?): List<Pair<String, Any?>> = buildList {
    fun add(
        name: String,
        value: Any,
        before: Any?,
    ) {
        if (old == null || before != value) add(name to value)
    }
    // The texts belong together: a new main language moves them.
    val isMoved = old == null || old.defaultLocale != defaultLocale
    if (isMoved || old?.title != title) add("title" to title)
    if (isMoved || old?.description != description) add("description" to description)
    if (isMoved || old?.translations != translations) add("translations" to translations.mapValues { it.value.body() })
    if (isMoved) add("default_locale" to defaultLocale)

    add("category", category.wire, old?.category?.wire)
    add("online", online, old?.online)
    add("capacity", capacity, old?.capacity)
    add("min_players", minPlayers, old?.minPlayers)
    add("guests", guests, old?.guests)
    add("pointer_lock", pointerLock, old?.pointerLock)
    add("languages", languages.toList(), old?.languages?.toList())
    if (old?.player != player) add("player" to player.body(old?.player))
}

private fun GameText.body() = mapOf("title" to title, "description" to description)

private fun GamePlayerOptions.body(old: GamePlayerOptions?): JsonElement = jsonBody(
    "layout" to layout.wire,
    "orientation" to orientation.wire,
    "room_start" to roomStart.wire,
    // The code of the game depends on it. The server keeps it when it is left out.
    "room_data" to
        roomData
            .takeIf { it != old?.roomData.orEmpty() }
            ?.map { mapOf("name" to it.name, "write" to it.write) },
)

internal fun ArchiveDeclaration.body(): JsonObject = jsonBody(
    "files" to files.map { mapOf("path" to it.path, "bytes" to it.bytes) },
    "size" to size,
    "sha256" to sha256,
    "key_sha256" to keySha256,
)

/** `null` says that nothing is live. Leaving it out would switch the check of the server off. */
internal fun publishBody(
    version: Int,
    expecting: Int?,
    notice: String,
): JsonElement = jsonBody("version" to version, "expectedLive" to (expecting ?: JsonNull), "onUpdate" to notice)
