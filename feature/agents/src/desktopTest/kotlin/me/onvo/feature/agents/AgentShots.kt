package me.onvo.feature.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.state.LoadState
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentAccess.Channel
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentRequest
import me.onvo.domain.people.Author
import me.onvo.feature.agents.access.AccessEditor
import me.onvo.feature.agents.access.AccessState
import me.onvo.feature.agents.access.EditorState
import me.onvo.feature.agents.approve.ApprovalSheet
import me.onvo.feature.agents.approve.ApprovalState
import me.onvo.feature.agents.authorize.AuthorizeSheet
import me.onvo.feature.agents.authorize.AuthorizeState
import me.onvo.feature.agents.connect.AddressSheet
import me.onvo.feature.agents.connect.ConnectPanel
import me.onvo.feature.agents.list.AgentDetails
import me.onvo.feature.agents.list.AgentItem
import me.onvo.feature.agents.list.AgentsSection
import me.onvo.feature.agents.list.AgentsState
import me.onvo.feature.agents.list.DetailsState
import me.onvo.feature.agents.list.End
import me.onvo.feature.agents.list.LinkState
import me.onvo.feature.agents.state.AgentChoice
import me.onvo.feature.agents.state.AgentChoice.Kind
import me.onvo.feature.agents.state.AgentGame
import me.onvo.feature.agents.state.AgentLimits
import me.onvo.feature.agents.state.AgentSummary
import me.onvo.feature.agents.state.GamesState
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every state, for looking at them: `build/shots`. */
class AgentShots {
    private val now = Clock.System.now()
    private val reef = Samples.games.first()
    private val games = GamesState(LoadState.Loaded(Samples.games.take(3).map { AgentGame(it.id, it.titleEn, it.coverUrl) }))
    private val access = AccessState(AgentChoice(Kind.Full), LoadState.Loaded(catalog), games)

    private fun items(vararg agents: AgentAccess): ImmutableList<AgentItem> =
        agents.map { AgentItem(it, AgentSummary.of(it, catalog, now)) }.toImmutableList()

    private val claude =
        AgentAccess(
            "a",
            "Claude",
            channel = Channel.OAuth,
            accountWide = true,
            createdAt = now - 9.days,
            lastUsedAt = now - 2.hours,
        )
    private val builder =
        AgentAccess(
            "b",
            "Agent key",
            gameId = reef.id,
            scopes = catalog.building,
            channel = Channel.Key,
            createdAt = now - 1.days,
            expiresAt = now + 6.days,
            lastUsedAt = now - 20.minutes,
            latestVersion = 4,
        )
    private val reader = AgentAccess("c", "Cursor", scopes = catalog.reading, channel = Channel.OAuth, createdAt = now - 3.days)
    private val list =
        AgentsState(
            connected = items(claude, builder, reader),
            pending = items(AgentAccess("p", "Agent key", accountWide = true, channel = Channel.Pair, pendingUntil = now + 7.minutes)),
            ended =
                items(
                    AgentAccess(
                        "e",
                        "ChatGPT",
                        accountWide = true,
                        channel = Channel.OAuth,
                        sessionEnded = true,
                        createdAt =
                            now - 60.days,
                    ),
                ),
            games = games,
            access = access,
            address = "https://api.onvo.test/v3/mcp",
        )
    private val waiting = LinkState(isWaiting = true, isInHand = true, until = now + 9.minutes)

    private fun shot(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, body -> OnvoTheme(spec.isDark, spec.language) { body() } }, content = content)

    @Composable
    private fun Page(content: @Composable () -> Unit) = Box(
        Modifier
            .fillMaxSize()
            .background(OnvoTheme.colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(OnvoSpacing.page),
    ) { content() }

    @Composable
    private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
        Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet), content = content)

    private val tall =
        standardShots.map { it.copy(height = 1500) } + extremeShots.map { if (it.fontScale > 1) it.copy(height = 1600) else it }

    @Test
    fun list() {
        shot("agents-list", tall) { Page { AgentsSection(list, {}) } }
        shot("agents-first", tall) { Page { AgentsSection(list.copy(connected = items(), pending = items(), ended = items()), {}) } }
        shot("agents-loading", standardShots.take(1)) { Page { AgentsSection(AgentsState(), {}) } }
        shot("agents-offline", standardShots.take(2)) { Page { AgentsSection(AgentsState(problem = AgentProblem.Offline), {}) } }
        shot("agents-stale", standardShots.take(1)) { Page { AgentsSection(list.copy(problem = AgentProblem.Offline), {}) } }
    }

    @Test
    fun connect() {
        shot("agents-waiting") { Page { ConnectPanel(list.copy(link = waiting), {}, isRaised = false) } }
        shot("agents-expired", standardShots.take(1)) {
            Page {
                val choice = AgentChoice(Kind.Game, game = reef.id, life = AgentLife.Day)
                ConnectPanel(
                    list.copy(link = LinkState(hasExpired = true, problem = AgentProblem.Full), access = access.copy(choice = choice)),
                    {},
                    isRaised = false,
                )
            }
        }
        shot("agents-address") { Sheet { AddressSheet(list.copy(link = LinkState(expectsApp = true)), {}) } }
    }

    @Test
    fun details() {
        val item = items(builder).single()
        val permissions =
            catalog.permissions
                .filter { it.id in builder.scopes }
                .groupBy { it.category }
                .toList()
                .toImmutableList()
        shot("agents-details", standardShots + extremeShots) {
            Sheet { AgentDetails(DetailsState(item, permissions, End.Disconnect), games, {}) }
        }
    }

    @Test
    fun editor() {
        val limits = AgentLimits.of(AgentLimits.Target.Account, catalog)
        shot("agents-editor", tall) {
            Sheet { AccessEditor(access.copy(editor = EditorState(limits)), {}) }
        }
        shot("agents-editor-new", standardShots.take(1)) {
            val target = AgentLimits.of(AgentLimits.Target.New("Bad id"), catalog)
            Sheet { AccessEditor(access.copy(editor = EditorState(target, newId = "Bad id")), {}) }
        }
    }

    @Test
    fun requests() {
        val question =
            ApprovalState(
                ApprovalState.Step.Question(AgentRequest("Claude", "claude.ai", false)),
                username = "sam",
                access = access.copy(choice = AgentChoice(kind = null)),
            )
        shot("agents-approve", standardShots + extremeShots) { Sheet { ApprovalSheet(question, {}, {}) } }
        shot("agents-approve-long", standardShots.take(1)) {
            val request =
                AgentRequest("Really Long Assistant Name For Teams That Never Ends", "assistant.very-long-company-name.example.com", false)
            Sheet {
                ApprovalSheet(
                    question.copy(step = ApprovalState.Step.Question(request), username = "a_name_of_thirty_characters_xx"),
                    {},
                    {},
                )
            }
        }
        shot("agents-approve-chosen", standardShots.take(1)) {
            Sheet { ApprovalSheet(question.copy(access = access, problem = AgentProblem.Network), {}, {}) }
        }
        shot("agents-approve-expired", standardShots) { Sheet { ApprovalSheet(ApprovalState(ApprovalState.Step.Expired), {}, {}) } }
        val me = Author("7", "sam", "Sam Rivers", avatarUrl = Samples.people.first().avatarUrl)
        shot("agents-authorize", standardShots + extremeShots) {
            Sheet { AuthorizeSheet(AuthorizeState("ONVO TV", "tv.onvo.me", me), {}, {}) }
        }
        shot("agents-authorize-invalid", standardShots.take(1)) { Sheet { AuthorizeSheet(AuthorizeState(), {}, {}) } }
    }
}
