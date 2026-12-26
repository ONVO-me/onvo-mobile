package me.onvo.feature.membership

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.lang.reflect.Proxy
import kotlin.test.Test
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.WebPayment
import me.onvo.feature.membership.link.LinkCardEditor
import me.onvo.feature.membership.link.LinkCardState
import me.onvo.feature.membership.plan.BadgeChoice
import me.onvo.feature.membership.plan.MembershipContent
import me.onvo.feature.membership.plan.MembershipFocus
import me.onvo.feature.membership.plan.MembershipLinks
import me.onvo.feature.membership.plan.MembershipState
import me.onvo.feature.membership.plan.MembershipState.Stage
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.shared.people.plan.MembershipGate
import me.onvo.shared.people.plan.MembershipMark
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every state, for looking at them: `build/shots`. */
class MembershipShots {
    private val me = sam.copy(avatarUrl = Samples.people.first().avatarUrl)
    private val tall =
        standardShots.map { it.copy(height = 1900) } + extremeShots.map { if (it.fontScale > 1) it.copy(height = 2400) else it }

    private fun shot(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, body -> OnvoTheme(spec.isDark, spec.language) { body() } }, content = content)

    @Composable
    private fun Page(state: MembershipState) = Box(
        Modifier
            .fillMaxSize()
            .background(OnvoTheme.colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(OnvoSpacing.page),
        contentAlignment = Alignment.TopCenter,
    ) { MembershipContent(state, {}, MembershipLinks(), isRaised = false, onNext = {}) }

    private val badge = BadgeChoice(BadgeArtwork.Creator, isLoaded = true)

    @Test
    fun plans() {
        shot("plan-free", tall) { Page(MembershipState(stage = Stage.Ready, me = me, status = free)) }
        shot("plan-messages", standardShots.take(1)) {
            Page(MembershipState(MembershipFocus(topic = MembershipTopic.Messages), Stage.Ready, me, free))
        }
        shot("plan-builder", standardShots.take(2)) {
            Page(MembershipState(MembershipFocus(topic = MembershipTopic.Builder), Stage.Guest))
        }
        shot("plan-loading", standardShots.take(1)) { Page(MembershipState()) }
        shot("plan-failed", standardShots.take(1)) { Page(MembershipState(stage = Stage.Failed)) }
    }

    @Test
    fun members() {
        shot("plan-plus", tall) { Page(MembershipState(stage = Stage.Ready, me = me, status = plus, badge = badge)) }
        shot("plan-creator", tall) { Page(MembershipState(stage = Stage.Ready, me = me, status = creator, badge = badge)) }
        shot("plan-issue", standardShots.take(2)) {
            val status = plus.copy(payment = WebPayment.Due, source = BillingSource.Web)
            Page(MembershipState(stage = Stage.Ready, me = me, status = status, isStale = true))
        }
    }

    @Test
    fun welcome() {
        shot("plan-welcome", standardShots + extremeShots) {
            Page(MembershipState(stage = Stage.Ready, me = me, status = plus, welcome = Membership.Plus))
        }
        shot("plan-welcome-creator", standardShots.take(1)) {
            Page(MembershipState(stage = Stage.Ready, me = me, status = creator, welcome = Membership.Creator, badge = badge))
        }
    }

    @Test
    fun others() {
        val card = LinkCardState(me, hasPlus = true, card = LinkCardStyle(null, "Ask me about games"), isLoaded = true)
        shot("link-card", standardShots + extremeShots) {
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.sheet),
            ) { LinkCardEditor(card.copy(draft = "Ask me about small games"), {}) }
        }
        shot("closing-note", standardShots.take(2)) {
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(OnvoSpacing.page),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                ClosingPlanNote(BillingSource.Web)
                ClosingPlanNote(BillingSource.AppStore)
            }
        }
    }

    @Test
    fun gates() {
        shot("gates", standardShots + extremeShots) {
            CompositionLocalProvider(LocalNavigator provides nowhere) { Gates() }
        }
    }

    /** Only drawn, never tapped. */
    private val nowhere =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Navigator::class.java)) { _, method, _ -> error(method.name) } as Navigator

    @Composable
    private fun Gates() {
        Column(
            Modifier
                .fillMaxSize()
                .background(OnvoTheme.colors.canvas)
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.page),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            for (topic in MembershipTopic.entries) MembershipGate(topic)
            MembershipMark(MembershipTopic.Voice)
            MembershipMark(MembershipTopic.Builder)
        }
    }
}
