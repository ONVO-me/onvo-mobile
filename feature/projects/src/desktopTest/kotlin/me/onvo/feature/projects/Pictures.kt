package me.onvo.feature.projects

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.ListingWords
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoardState
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.build.RoomCollection
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameText
import me.onvo.feature.projects.list.ProjectNumbers
import me.onvo.feature.projects.list.ProjectsScreen
import me.onvo.feature.projects.list.ProjectsSignedOut
import me.onvo.feature.projects.list.ProjectsState
import me.onvo.feature.projects.project.EditorKind
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectModelState
import me.onvo.feature.projects.project.ProjectScreen
import me.onvo.feature.projects.project.ProjectSheet
import me.onvo.feature.projects.project.ProjectSheets
import me.onvo.feature.projects.project.ProjectState
import me.onvo.feature.projects.project.VersionState
import me.onvo.feature.projects.project.Work
import me.onvo.feature.projects.release.Audience
import me.onvo.feature.projects.release.Release
import me.onvo.feature.projects.release.ReleaseState
import me.onvo.navigation.AppLink.ProjectFilter
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Every screen of the projects as a picture, for the eyes: `build/shots`. */
class Pictures {
    // Samples

    private fun listing(
        index: Int,
        pictures: Int = 4,
    ): GameManifest {
        val game = Samples.games[index % Samples.games.size]
        val images = (0 until pictures).map { Samples.games[(index + it) % Samples.games.size].coverUrl }
        return GameManifest(
            title = game.titleEn,
            description = game.taglineEn,
            category = GameCategory.of(game.category) ?: GameCategory.Other,
            capacity = game.maxPlayers,
            images = images.toImmutableList(),
            languages = persistentListOf("en", "ar"),
            translations = persistentMapOf("ar" to GameText(game.titleAr, game.taglineEn)),
        )
    }

    private fun project(
        index: Int,
        latest: Int = 3,
        live: Int? = null,
        link: Int? = null,
        decision: GameReview.Decision? = null,
        isChanged: Boolean = false,
        listing: GameManifest = listing(index),
    ) = Project(
        id = "g-$index",
        listing = listing,
        latest = latest,
        live = live,
        updatedAt = (NOW - (index * 3).days).toString(),
        review = decision?.let { GameReview(latest, it, issues(it), NOW - 1.days) },
        link = link?.let { GamePlayLink("link_" + "7c1e".repeat(10), it, guests = true) },
        isListingChanged = isChanged,
    )

    private fun issues(decision: GameReview.Decision) = if (decision ==
        GameReview.Decision.Approved
    ) {
        persistentListOf()
    } else {
        persistentListOf(GameReview.Issue("cover"), GameReview.Issue("ar.description"))
    }

    private val approved = GameReview.Decision.Approved
    private val projects =
        listOf(
            project(0, latest = 7, live = 7, link = 7, decision = approved),
            project(1, latest = 4, live = 3, decision = approved),
            project(2, latest = 2, link = 2),
            project(3, latest = 5, decision = GameReview.Decision.ChangesRequested),
            project(4, latest = 0, listing = listing(4, pictures = 0)),
            project(5, latest = 1, decision = approved),
        )

    private fun board(
        games: List<Project> = projects,
        filter: ProjectFilter = ProjectFilter.All,
    ) = ProjectsState(
        ProjectBoardState(
            games.toImmutableList(),
            ProjectBoardState.Phase.Loaded,
            isComplete = true,
            edits = persistentMapOf("g-2" to ProjectEdits.of(projects[2])),
        ),
        filter,
        numbers = persistentMapOf("g-0" to ProjectNumbers(18_240, 4.8), "g-1" to ProjectNumbers(912, null)),
    )

    private fun page(
        project: Project,
        change: (ProjectState) -> ProjectState = { it },
    ): ProjectState {
        val builds =
            (project.latest downTo 1).map { number ->
                val review =
                    if (number ==
                        project.latest
                    ) {
                        project.review
                    } else {
                        GameReview(number, approved, persistentListOf(), NOW - (number * 2).days)
                    }
                GameBuild(
                    project.id,
                    number,
                    "9f2c4e7ab1d0".repeat(5) + "0000",
                    NOW - ((project.latest - number) * 2 + 1).days,
                    project.listing,
                    review,
                )
            }
        val model =
            ProjectModelState(
                ProjectModelState.Phase.Ready,
                project,
                ProjectEdits.of(project),
                builds = PagedState(builds.toImmutableList(), PagedPhase.Loaded),
                card =
                    project.live?.let { live ->
                        Game(
                            project.id,
                            live,
                            manifest = project.listing,
                            publishedAt = NOW - 40.days,
                            creator = "nora",
                            creatorProfile = GameCreator("p-1"),
                            plays = 18_240,
                            ratingAverage = 4.8,
                            ratingCount = 212,
                            replyCount = 96,
                        )
                    },
                impact = GameImpact(project.live, 23, 6),
                hasAskedNumbers = true,
            )
        return change(ProjectState(project.id, model, linkUrl = project.link?.let { "https://onvo.test/games/share/" + it.id }))
    }

    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) { content() }

    // The list

    @Composable
    private fun ListPage(state: ProjectsState) = OnvoPage(topBar = { OnvoTopBar("Build") }) { ProjectsScreen(state, {}, it) }

    @Test
    fun list() {
        picture("list", standardShots + extremeShots) { ListPage(board()) }
    }

    @Test
    fun listStates() {
        val one = listOf(ShotSpec())
        picture("list-empty", standardShots) { ListPage(board(emptyList())) }
        picture(
            "list-suggestions",
            standardShots,
        ) { ListPage(board(listOf(projects[2], projects[3], projects[4]), ProjectFilter.Published)) }
        picture("list-nothing", one) { ListPage(board().copy(search = "zzz")) }
        picture("list-loading", one) { ListPage(ProjectsState(ProjectBoardState(phase = ProjectBoardState.Phase.Loading))) }
        picture(
            "list-failed",
            one,
        ) { ListPage(ProjectsState(ProjectBoardState(phase = ProjectBoardState.Phase.Failed(ProjectServer.refused(500))))) }
        picture("list-guest", one) { OnvoPage(topBar = { OnvoTopBar("Build") }) { ProjectsSignedOut({}, Modifier.padding(it)) } }
        picture(
            "list-chosen",
            listOf(ShotSpec(), ShotSpec(width = 1280, height = 800, isDark = false)),
        ) { ListPage(board().copy(chosen = "g-1")) }
    }

    // The page

    @Composable
    private fun Page(state: ProjectState) {
        ProjectScreen(state, {}, {})
        ProjectSheets(state, {}) { null }
    }

    private val tall = listOf(ShotSpec(height = 2900), ShotSpec(height = 2900, isDark = false), ShotSpec(height = 2900, language = "ar"))

    @Test
    fun page() {
        picture("page", standardShots + extremeShots) { Page(page(projects[0])) }
        picture("page-all", tall) { Page(page(projects[0])) }
        picture("page-draft", tall.take(1)) { Page(page(projects[4])) }
        picture("page-changes", tall.drop(1)) { Page(page(projects[3])) }
        picture("page-approved", tall.take(1)) { Page(page(projects[5])) }
        picture("page-large", listOf(ShotSpec(width = 320, height = 5200, fontScale = 2f))) { Page(page(projects[1])) }
    }

    @Test
    fun pageStates() {
        val one = listOf(ShotSpec())
        val edited =
            page(projects[2]) { state ->
                val edits = checkNotNull(state.model.edits)
                state.copy(
                    model =
                        state.model.copy(
                            edits = edits.copy(form = edits.form.copy(capacity = 3)),
                            isRestored = true,
                            work = Work.Pictures(0.42f),
                        ),
                )
            }
        picture("page-edited", standardShots) { Page(edited) }
        picture("page-loading", one) { Page(ProjectState()) }
        picture("page-missing", one) { Page(ProjectState(model = ProjectModelState(ProjectModelState.Phase.Missing))) }
        picture(
            "page-failed",
            one,
        ) { Page(ProjectState(model = ProjectModelState(ProjectModelState.Phase.Failed(ProjectServer.refused(500))))) }
        picture("page-offline", one) { Page(page(projects[1]).copy(isOnline = false)) }
    }

    // Editors

    private fun editor(
        kind: EditorKind,
        project: Project = projects[0],
        change: (EditorState) -> EditorState = { it },
    ) = page(project) { state ->
        val edits = checkNotNull(state.model.edits)
        state.copy(sheets = persistentListOf(ProjectSheet.Editor(kind)), editor = change(EditorState(kind, edits)))
    }

    @Test
    fun editors() {
        val specs = standardShots + extremeShots.first()
        picture("edit-details", specs + extremeShots.last()) { Page(editor(EditorKind.Details)) }
        picture("edit-details-arabic", standardShots) { Page(editor(EditorKind.Details) { it.copy(language = ListingLanguage.Arabic) }) }
        picture("edit-players", specs) { Page(editor(EditorKind.Players)) }
        picture("edit-display", specs) { Page(editor(EditorKind.Display)) }
        picture("edit-artwork", specs + extremeShots.last()) { Page(editor(EditorKind.Artwork) { it.copy(undo = persistentListOf()) }) }
        picture("edit-artwork-empty", standardShots.take(2)) { Page(editor(EditorKind.Artwork, projects[4])) }
    }

    @Test
    fun editorProblems() {
        val broken =
            editor(EditorKind.Players).let { state ->
                val edits = checkNotNull(state.model.edits)
                val rules = persistentListOf(RoomCollection("cards", "owner"), RoomCollection("Bad Name", "host"))
                state.copy(
                    model = state.model.copy(edits = edits.copy(form = edits.form.copy(collections = rules))),
                    editor = state.editor?.copy(showsAdvanced = true, showsProblems = true, failure = ProjectFailure.Server),
                )
            }
        picture("edit-players-advanced", listOf(ShotSpec(height = 1500), ShotSpec(height = 1500, language = "ar"))) { Page(broken) }
        val unnamed =
            editor(EditorKind.Details).let { state ->
                val edits = checkNotNull(state.model.edits)
                state.copy(
                    model = state.model.copy(edits = edits.copy(form = edits.form.copy(arabic = ListingWords("", "وصف بلا اسم")))),
                    editor = state.editor?.copy(language = ListingLanguage.Arabic, showsProblems = true),
                )
            }
        picture("edit-details-problem", standardShots.take(2)) { Page(unnamed) }
    }

    // Versions and releases

    private fun release(
        release: Release,
        project: Project,
        change: (ReleaseState) -> ReleaseState = { it },
    ) = page(project) {
        it.copy(
            sheets = persistentListOf(ProjectSheet.Step),
            release =
                change(
                    ReleaseState(
                        release,
                        it.model.builds.items
                            .first(),
                    ),
                ),
        )
    }

    @Test
    fun releases() {
        picture("release-link", standardShots + extremeShots.first()) { Page(release(Release.Link, projects[3])) }
        val known = Audience.Known(GameImpact(3, 23, 6))
        picture("release-publish", standardShots + extremeShots.last()) {
            Page(release(Release.Publish(4), projects[1]) { it.copy(audience = known) })
        }
        picture("release-stale", listOf(ShotSpec())) {
            Page(release(Release.Publish(4), projects[1]) { it.copy(audience = Audience.Stale, failure = ProjectFailure.LiveChanged) })
        }
        picture("release-remove", standardShots) { Page(release(Release.Unpublish, projects[0])) }
        val party = page(projects[0]) { it.copy(sheets = persistentListOf(ProjectSheet.Celebration(7))) }
        picture("celebration", standardShots + extremeShots.first()) { Page(party) }
    }

    @Test
    fun versions() {
        val project = projects[1]
        picture("history", standardShots + extremeShots.first()) {
            Page(page(projects[0]) { it.copy(sheets = persistentListOf(ProjectSheet.History)) })
        }
        val old = page(project) { it.copy(sheets = persistentListOf(ProjectSheet.Version(2)), version = VersionState(2)) }
        picture("version", standardShots + extremeShots.first()) { Page(old) }
        picture(
            "code",
            standardShots + extremeShots.first(),
        ) { Page(page(projects[0]) { it.copy(sheets = persistentListOf(ProjectSheet.Code)) }) }
        picture("conflict", standardShots) { Page(page(projects[0]) { it.copy(sheets = persistentListOf(ProjectSheet.Conflict)) }) }
    }

    private companion object {
        val NOW = Instant.parse("2026-12-25T09:00:00Z")
    }
}
