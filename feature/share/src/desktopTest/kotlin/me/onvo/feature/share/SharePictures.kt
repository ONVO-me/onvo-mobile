package me.onvo.feature.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.SharePlan
import me.onvo.domain.people.Author
import me.onvo.domain.rooms.Room
import me.onvo.feature.share.card.ShareCard
import me.onvo.feature.share.card.ShareCardData
import me.onvo.feature.share.card.ShareCardTemplate
import me.onvo.feature.share.game.GameShareScreen
import me.onvo.feature.share.game.GameShareState
import me.onvo.feature.share.link.MessageLinkRule
import me.onvo.feature.share.link.MyLinkScreen
import me.onvo.feature.share.link.MyLinkState
import me.onvo.feature.share.link.QrCode
import me.onvo.feature.share.sheet.ShareScreen
import me.onvo.feature.share.sheet.ShareState
import me.onvo.navigation.AppLink
import me.onvo.navigation.ShareItem
import me.onvo.navigation.SharePerson
import me.onvo.navigation.ShareRoom
import me.onvo.shared.cards.share.Parcel
import me.onvo.shared.cards.share.Recipient
import me.onvo.shared.cards.share.RecipientStripContent
import me.onvo.shared.cards.share.RecipientsState
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class SharePictures {
    private val all = standardShots + extremeShots
    private val site = "https://onvo.me"
    private val maya = Samples.people[3]
    private val person = SharePerson(maya.username, maya.nameEn, maya.avatarUrl, isVerified = true, membershipBadge = "plus")
    private val post =
        ShareItem(
            ShareItem.Kind.Post,
            person,
            "$site/lina.k/msg/30",
            "The one where the tide keeps rising and you have to choose which ruin to save. I still think about that level.",
            "Which level are you proudest of?",
        )
    private val sample = Samples.games[0]
    private val game =
        Game(
            id = "rally-bay",
            version = 2,
            manifest = GameManifest(sample.titleEn, sample.taglineEn, capacity = 12, images = persistentListOf(sample.coverUrl)),
            creator = "nora",
            creatorProfile = GameCreator("p-1", "Nora Haddad"),
        )

    private val recipients: @Composable (Parcel) -> Unit = {
        val people =
            Samples.people.map { person ->
                Recipient(Author(person.id, person.username, displayName = person.nameEn, avatarUrl = person.avatarUrl))
            }
        RecipientStripContent(RecipientsState(suggested = LoadState.Loaded(people.toPersistentList())), {}, {}, {})
    }

    private fun sheet(
        name: String,
        specs: List<ShotSpec> = all,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
        Box(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) { content() }
    }

    private fun data(item: ShareItem) = ShareCardData.of(item, null, site)

    @Test
    fun `sheet of a game`() {
        val state = GameShareState(LoadState.Loaded(game), isMember = true)
        sheet("share-game") { GameShareScreen(state, {}, recipients) }
        sheet("share-game-guest", standardShots.take(1)) { GameShareScreen(state.copy(isMember = false), {}, recipients) }
        sheet("share-game-error", standardShots.take(1)) {
            GameShareScreen(GameShareState(LoadState.Failed(AppError.Network.NoConnection())), {}, recipients)
        }
        sheet("share-game-loading", standardShots.take(1)) { GameShareScreen(GameShareState(), {}, recipients) }
        val room = Room("0a".repeat(10), "Friday night laps", 12, 7, 6)
        val facts = SharePlan.RoomFacts(room.id, isListed = true, requiresCode = true, isMine = true)
        val shared = state.copy(shared = ShareRoom(room.id, room.name), room = room, facts = facts, code = "4821")
        sheet("share-room", standardShots) { GameShareScreen(shared, {}, recipients) }
        sheet("share-room-private", standardShots.take(2)) {
            GameShareScreen(shared.copy(facts = facts.copy(isListed = false, requiresCode = false)), {}, recipients)
        }
    }

    @Test
    fun `sheet of an address and a picture`() {
        val state = ShareState(post, data(post), ShareState.Side.Link, isMember = true)
        sheet("share-post") { ShareScreen(state, {}, recipients = recipients) }
        val story =
            ShareItem(
                ShareItem.Kind.Story,
                person,
                "$site/lina.k/story/7",
                "First light on the new map",
                picture = sample.coverUrl,
                audience = ShareItem.Audience.Followers,
            )
        sheet(
            "share-story",
        ) { ShareScreen(ShareState(story, data(story), ShareState.Side.Link, isMember = true), {}, recipients = recipients) }
        val link = ShareItem(ShareItem.Kind.MessageLink, person, "$site/lina.k#message")
        val limited = MessageLinkRule.Limited(AppLink.SettingsSection.Inbox)
        sheet("share-link", standardShots) {
            ShareScreen(ShareState(link, data(link), ShareState.Side.Link, isMember = true, rule = limited), {}, recipients = recipients)
        }
        sheet("share-card") { ShareScreen(state.copy(side = ShareState.Side.Card), {}, recipients = recipients) }
        sheet("share-card-locked", standardShots.take(2)) {
            ShareScreen(state.copy(side = ShareState.Side.Card, template = ShareCardTemplate.Aurora), {}, recipients = recipients)
        }
    }

    @Test
    fun `own link`() {
        val url = "$site/lina.k"
        val author = Author(maya.id, maya.username, displayName = maya.nameEn, avatarUrl = maya.avatarUrl, isVerified = true)
        val state = MyLinkState(author, url = url, messageUrl = "$url#message", code = QrCode(url))
        sheet("my-link") { MyLinkScreen(state, {}) }
        sheet("my-link-large", standardShots.take(1)) { MyLinkScreen(state.copy(isLarge = true, test = MyLinkState.Test.Sent), {}) }
        sheet("my-link-no-name", standardShots.take(1)) { MyLinkScreen(MyLinkState(Author(maya.id, "")), {}) }
        sheet("my-link-error", standardShots.take(1)) { MyLinkScreen(MyLinkState(), {}) }
    }

    @Test
    fun `every look`() {
        val arabic =
            post.copy(
                author = person.copy(name = maya.nameAr),
                text = "المرحلة التي يرتفع فيها المد وعليك أن تختار أي أطلال تنقذها.",
                question = "ما المرحلة التي تفخرين بها أكثر؟",
            )
        val items =
            mapOf(
                "post" to post,
                "arabic" to arabic,
                "profile" to ShareItem(ShareItem.Kind.Profile, person, "$site/lina.k", maya.bioEn),
                "question" to
                    ShareItem(ShareItem.Kind.Question, person, question = "If you could only keep one save file, which one would it be?"),
            )
        for ((name, item) in items) {
            sheet("looks-$name", listOf(ShotSpec(width = 900, height = 1210, density = 1.5f))) {
                Column(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
                    ShareCardTemplate.entries.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { ShareCard(it, data(item), Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}
