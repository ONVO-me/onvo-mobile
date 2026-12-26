package me.onvo.feature.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameManifest
import me.onvo.feature.studio.create.AgentStatus
import me.onvo.feature.studio.create.CreateActions
import me.onvo.feature.studio.create.CreateScreen
import me.onvo.feature.studio.create.CreateState
import me.onvo.feature.studio.create.RemixShelf
import me.onvo.feature.studio.fresh.NewGameSheet
import me.onvo.feature.studio.fresh.NewGameState
import me.onvo.feature.studio.handoff.HandoffSheet
import me.onvo.feature.studio.handoff.HandoffStage
import me.onvo.feature.studio.handoff.HandoffState
import me.onvo.feature.studio.importing.FilePicking
import me.onvo.feature.studio.importing.ImportSheet
import me.onvo.feature.studio.importing.ImportState
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.feature.studio.plan.PlanSheet
import me.onvo.feature.studio.plan.PlanState
import me.onvo.feature.studio.plan.PlanStep
import me.onvo.navigation.BuildSection
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots
import me.onvo.upload.EntryChoice
import me.onvo.upload.GameUpload
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal
import me.onvo.upload.UploadRest

private val large = listOf(ShotSpec(fontScale = 2f))
private val tablet = listOf(ShotSpec(width = 1280, height = 800, density = 1.5f))

private fun picture(
    name: String,
    specs: List<ShotSpec> = standardShots,
    content: @Composable () -> Unit,
) = shoot(name, specs, theme = { spec, body -> OnvoTheme(spec.isDark, spec.language) { body() } }, content = content)

private fun sheet(
    name: String,
    specs: List<ShotSpec> = standardShots,
    content: @Composable ColumnScope.() -> Unit,
) = picture(name, specs) { Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet).padding(top = 12.dp), content = content) }

private fun art(): PlanPicture {
    val image = BufferedImage(320, 200, BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply {
        paint = GradientPaint(0f, 0f, Color(0x2B, 0x1A, 0x66), 320f, 200f, Color(0xF2, 0x7A, 0x54))
        fillRect(0, 0, 320, 200)
    }
    return PlanPicture(ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())
}

/** Pictures to look at. They fail only when a screen can not be drawn. */
internal class Pictures {
    private val idea = "A calm racing game through a neon city at night. The road grows as long as you keep the rhythm of the music."
    private val shelf =
        RemixShelf.Loaded(
            persistentListOf(game("night_run", "Night Run"), game("tiny_farm", "Tiny Farm"), game("orbit", "Orbit Drift")),
        )
    private val plan =
        GamePlan(
            idea = idea,
            title = "Neon Rhythm",
            category = GameCategory.Racing,
            reference = GamePlan.Reference("night_run", "Night Run"),
        ).with(GamePlan.Topic.Goal, "Stay on the road for as long as you can.")
            .with(GamePlan.Topic.Style, "Dark streets, wet asphalt and pink light.")
            .copy(saves = GamePlan.Saves.Cloud)

    @Composable
    private fun Create(
        state: CreateState,
        plan: PlanState,
        notice: @Composable () -> Unit = {},
    ) = BuildFrame(BuildSection.Create, {}) { CreateScreen(state, plan, {}, {}, CreateActions(), it, notice = notice) }

    @Test
    fun create() {
        val state = CreateState(shelf, AgentStatus.None, isMember = true)
        picture("create-empty") { Create(state, PlanState(isLoaded = true)) }
        picture("create-tall", listOf(ShotSpec(height = 1900), ShotSpec(height = 1900, language = "ar", isDark = false))) {
            Create(state, PlanState(isLoaded = true))
        }
        picture("create-idea") { Create(state.copy(agent = AgentStatus.Waiting), PlanState(plan, art(), isLoaded = true)) }
        picture("create-font", large) { Create(state, PlanState(plan, isLoaded = true)) }
        picture("create-tablet", tablet) { Create(state, PlanState(plan, isLoaded = true)) }
        picture("create-loading", listOf(ShotSpec(height = 1500))) { Create(CreateState(), PlanState(isLoaded = true)) }
        picture("create-upload") {
            Create(state, PlanState(isLoaded = true)) {
                UploadCapsule(upload(GameUpload.Phase.Sending(0.42f)), {}, {}, Modifier.readable().padding(bottom = 8.dp))
                UploadCapsule(upload(GameUpload.Phase.Done(4)), {}, {}, Modifier.readable().padding(bottom = 16.dp))
            }
        }
    }

    @Test
    fun questions() {
        val state = PlanState(plan, isLoaded = true)
        sheet("plan-goal") { PlanSheet(state.copy(step = PlanStep.Question(GamePlan.Topic.Goal))) {} }
        sheet("plan-controls") { PlanSheet(state.copy(step = PlanStep.Question(GamePlan.Topic.Controls))) {} }
        sheet("plan-progress") { PlanSheet(state.copy(step = PlanStep.Question(GamePlan.Topic.Progress))) {} }
        sheet("plan-details") { PlanSheet(state.copy(step = PlanStep.Details)) {} }
        sheet("plan-brief") { PlanSheet(state.copy(step = PlanStep.Brief, picture = art())) {} }
        sheet("plan-font", large) { PlanSheet(state.copy(step = PlanStep.Brief)) {} }
        sheet("plan-tablet", tablet) { PlanSheet(state.copy(step = PlanStep.Details)) {} }
    }

    @Test
    fun handoff() {
        val words = "Build one game for ONVO.\n\n$idea"
        val states =
            mapOf(
                "start" to HandoffState(HandoffStage.Start, instructions = words),
                "waiting" to
                    HandoffState(HandoffStage.Waiting, until = Clock.System.now() + 9.minutes, hasCopied = true, instructions = words),
                "connected" to HandoffState(HandoffStage.Connected, instructions = words),
                "arrived" to HandoffState(HandoffStage.Connected, hasBrief = true, arrived = 1, instructions = words),
                "loading" to HandoffState(),
            )
        for ((name, state) in states) sheet("handoff-$name") { HandoffSheet(state, hasPicture = name == "start", {}, {}, {}) }
        sheet("handoff-font", large) { HandoffSheet(states.getValue("start"), hasPicture = false, {}, {}, {}) }
    }

    @Test
    fun importing() {
        @Composable
        fun ColumnScope.Import(state: ImportState) = ImportSheet(state.copy(isMember = true), {}, FilePicking(), {}, {})
        val project = Project("night_run", GameManifest(title = "Night Run"), latest = 7)
        val tall = listOf(ShotSpec(height = 1700), ShotSpec(height = 1700, isDark = false), ShotSpec(height = 1700, language = "ar"))
        sheet("import-empty") { Import(ImportState()) }
        sheet("import-checking") { Import(ImportState(ImportState.Files.Checking)) }
        sheet("import-ready", tall) {
            Import(ImportState(ImportState.Files.Ready(checked()), details = ImportState.Details("Night Run", cover = art())))
        }
        sheet("import-choose", tall) {
            Import(ImportState(ImportState.Files.Ready(checked()), ImportState.Target.Existing(project), canChoose = true))
        }
        val choices = listOf(EntryChoice("dist/index.html", 48, 9_400_000), EntryChoice("site/play.html", 12, 1_200_000))
        sheet("import-entry") { Import(refused(ImportRefusal(ImportProblem.NoEntry, choices))) }
        sheet(
            "import-names",
        ) { Import(refused(ImportRefusal(ImportProblem.BadPath, names = listOf("art/hero (final) *.png", "art/a:b.png")))) }
        sheet("import-large") { Import(refused(ImportRefusal(ImportProblem.TooLarge, files = 1482, bytes = 214_000_000))) }
        sheet("import-font", large) { Import(ImportState(ImportState.Files.Ready(checked()))) }
        sheet("import-tablet", tablet) { Import(ImportState(ImportState.Files.Ready(checked()))) }
    }

    private fun refused(refusal: ImportRefusal) =
        ImportState(ImportState.Files.Refused("A very long name of a game that nobody can read.zip", refusal))

    private fun upload(
        phase: GameUpload.Phase,
        rest: UploadRest? = null,
    ) = GameUpload(checked(), "night_run", "Night Run", phase, rest)

    @Test
    fun uploading() {
        val states =
            mapOf(
                "sending" to upload(GameUpload.Phase.Sending(0.42f)),
                "offline" to upload(GameUpload.Phase.Sending(0.42f), UploadRest.Offline),
                "verifying" to upload(GameUpload.Phase.Verifying),
                "stopped" to upload(GameUpload.Phase.Stopped),
                "failed" to upload(GameUpload.Phase.Failed("studio.upload.error.storage")),
            )
        for ((name, upload) in states) {
            sheet("upload-$name", if (name == "sending") standardShots else listOf(ShotSpec())) {
                ImportSheet(ImportState(upload = upload, isMember = true), {}, FilePicking(), {}, {})
            }
        }
    }

    @Test
    fun fresh() {
        sheet("new-game") { NewGameSheet(NewGameState(), {}, {}, {}) }
        sheet("new-game-name") { NewGameSheet(NewGameState(title = "Night Run", isNaming = true), {}, {}, {}) }
    }
}
