package me.onvo.feature.projects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.math.roundToInt
import kotlin.time.Instant
import me.onvo.core.format.GameFormat
import me.onvo.core.format.OnvoFormat
import me.onvo.core.format.RelativeTime
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.text.uses24HourClock
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameManifest
import me.onvo.feature.projects.project.Work

/** Words that several screens of the projects share. */
internal object StudioText {
    @Composable
    fun title(listing: GameManifest): String = listing.text(LocalLanguage.current).title.ifBlank { tr("studio.new.untitled") }

    @Composable
    fun title(project: Project): String = title(project.listing)

    @Composable
    fun title(build: GameBuild): String = title(build.manifest)

    /** The name while it is edited, in the language of the app if there is one. */
    @Composable
    fun title(form: ListingForm): String {
        val own = ListingLanguage.of(LocalLanguage.current)?.let { form.words(it).title }.orEmpty()
        return own.ifBlank { form.main.title }.ifBlank { tr("studio.new.untitled") }
    }

    @Composable
    fun capacity(listing: GameManifest): String =
        if (listing.isMultiplayer) trPlural("studio.players.max", listing.capacity) else tr("games.card.solo")

    /** "Multiplayer · 1–8 players" */
    @Composable
    fun players(listing: GameManifest): String {
        if (!listing.isMultiplayer) return tr("studio.project.solo")
        val range = GameFormat.players(listing.minPlayers, listing.capacity)
        val players =
            if (listing.minPlayers == listing.capacity) {
                trPlural("games.card.players", listing.capacity, "range" to range)
            } else {
                tr("games.card.players.other", "range" to range)
            }
        return joined(tr("studio.project.multiplayer"), players)
    }

    fun version(number: Int): String = OnvoFormat.leftToRight("v$number")

    @Composable
    @ReadOnlyComposable
    fun date(time: Instant?): String? = time?.let { OnvoFormat.date(it, LocalLanguage.current) }

    @Composable
    fun time(time: Instant?): String? = time?.let { OnvoFormat.dateTime(it, uses24HourClock(), LocalLanguage.current) }

    @Composable
    fun access(guests: Boolean): String = tr(if (guests) "studio.build.guests" else "studio.build.account")

    @Composable
    fun languages(codes: Collection<String>): String {
        val names = ListingLanguage.entries.filter { it.wire in codes }.map { language(it) }
        return if (names.isEmpty()) {
            tr("studio.listing.languages.none")
        } else {
            names.joinToString(
                if (LocalLanguage.current ==
                    "ar"
                ) {
                    "، "
                } else {
                    ", "
                },
            )
        }
    }

    @Composable
    fun language(language: ListingLanguage): String = tr("games.language.${language.wire}")

    fun joined(vararg facts: String?): String = facts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

    /** "Up to 8 players · v3 · Dec 24, 2026" */
    @Composable
    fun facts(
        project: Project,
        isShort: Boolean = false,
    ): String = joined(
        if (isShort) null else capacity(project.listing),
        if (project.latest > 0) version(project.latest) else tr("studio.card.noBuild"),
        date(RelativeTime.parse(project.updatedAt)),
    )

    // States

    @Composable
    fun status(status: Project.Status): String = when (status) {
        is Project.Status.Store ->
            tr(if (status.behind) "studio.status.publishedUpdate" else "studio.status.published", "version" to status.version)
        is Project.Status.Link ->
            tr(
                if (status.behind) "studio.status.linkUpdate" else "studio.status.link",
                "version" to status.version,
            )
        Project.Status.Approved -> tr("studio.status.approved")
        Project.Status.ChangesRequested -> tr("studio.status.changes")
        Project.Status.Draft -> tr("studio.status.draft")
    }

    @Composable
    fun state(state: Project.VersionState): String = tr(
        when (state) {
            Project.VersionState.StoreAndLink -> "studio.build.state.both"
            Project.VersionState.Store -> "studio.build.state.store"
            Project.VersionState.Link -> "studio.build.state.link"
            Project.VersionState.Approved -> "studio.build.state.approved"
            Project.VersionState.ChangesRequested -> "studio.build.state.changes"
            Project.VersionState.Private -> "studio.build.state.private"
        },
    )

    @Composable
    fun issue(issue: GameReview.Issue): String {
        val text =
            tr(
                when (issue.field) {
                    "title" -> "studio.issue.title"
                    "description" -> "studio.issue.description"
                    "cover" -> "studio.issue.cover"
                    // The server renamed it together with the format of a build.
                    "bundle", "archive" -> "studio.issue.bundle"
                    else -> "studio.issue.unknown"
                },
            )
        return when (issue.language) {
            "ar" -> tr("studio.issue.inArabic", "issue" to text)
            "en" -> tr("studio.issue.inEnglish", "issue" to text)
            else -> text
        }
    }

    @Composable
    fun work(work: Work): String = when (work) {
        Work.Saving -> tr("studio.edit.saving")
        is Work.Pictures -> tr("studio.edit.images", "percent" to OnvoFormat.leftToRight("${(work.share * 100).roundToInt()}%"))
        Work.Version -> tr("studio.upload.deploying")
        Work.Review -> tr("studio.store.reviewing")
        is Work.Publishing -> tr("studio.store.publishing", "version" to work.version)
        Work.Link, Work.Unlinking, Work.Removing -> tr("studio.project.working")
    }
}
