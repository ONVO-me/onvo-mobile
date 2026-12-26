package me.onvo.feature.inbox

import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.state.LoadState
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.GroupRoom
import me.onvo.domain.chats.InboxFilter
import me.onvo.domain.questions.QuestionShelf
import me.onvo.feature.inbox.compose.NewMessagePage
import me.onvo.feature.inbox.groups.GroupEditorPage
import me.onvo.feature.inbox.groups.GroupEditorState
import me.onvo.feature.inbox.groups.GroupInfoScreen
import me.onvo.feature.inbox.groups.GroupInfoState
import me.onvo.feature.inbox.list.InboxBarDoors
import me.onvo.feature.inbox.list.InboxDoors
import me.onvo.feature.inbox.list.InboxListState
import me.onvo.feature.inbox.list.InboxScreen
import me.onvo.feature.inbox.list.InboxState
import me.onvo.feature.inbox.list.question
import me.onvo.feature.inbox.shelf.ShelfScreen
import me.onvo.feature.inbox.shelf.ShelfState
import me.onvo.shared.people.picker.PeoplePickerState

/** Draws the screens into build/shots. They fail only when a screen can not be drawn. */
class InboxPictures {
    private val lina = named("2", "Lina Haddad", verified = true)
    private val people = persistentListOf(lina, named("3", "Omar Said"), named("4", "Jonas Bergström"), named("5", "نور الدين"))
    private val full =
        InboxState(
            list = InboxListState(InboxListState.Phase.Ready, rowsOfEveryKind),
            viewer = named(ME, "Sam Rivers"),
            archivedCount = 4,
            notificationCount = 3,
        )

    private fun inbox(
        name: String,
        state: InboxState,
        specs: List<me.onvo.testkit.ShotSpec> = phones,
    ) = picture(name, specs) { InboxScreen(state, {}, InboxDoors(), InboxBarDoors()) }

    @Test
    fun list() {
        inbox("list", full)
        inbox("list-large", full, listOf(largeText))
        inbox("list-tablet", full, listOf(tablet))
        inbox("list-news", full.copy(hasNews = true), listOf(phones[0]))
        inbox(
            "list-problem",
            full.copy(list = full.list.copy(rows = rowsOfEveryKind.take(3).toImmutableList(), hasProblem = true, isOffline = true)),
            listOf(phones[1]),
        )
    }

    @Test
    fun states() {
        inbox("start", full.copy(list = InboxListState(InboxListState.Phase.Empty)))
        inbox("start-large", full.copy(list = InboxListState(InboxListState.Phase.Empty)), listOf(largeText))
        InboxFilter.entries.drop(1).forEach {
            inbox("start-$it", full.copy(filter = it, list = InboxListState(InboxListState.Phase.Empty)), listOf(phones[0]))
        }
        inbox("loading", full.copy(list = InboxListState()), listOf(phones[0], phones[1]))
        inbox("failed", full.copy(list = InboxListState(InboxListState.Phase.Failed, isOffline = true)), listOf(phones[0]))
        inbox("search", full.copy(query = "lin", list = full.list.copy(rows = rowsOfEveryKind.take(1).toImmutableList()), people = people))
        inbox("search-none", full.copy(query = "zzz", list = InboxListState(InboxListState.Phase.Empty, hasMore = true)), listOf(phones[0]))
    }

    @Test
    fun shelves() {
        val questions = rowsOfEveryKind.filter { it.entry.question != null }.toImmutableList()
        picture("archive") { ShelfScreen(ShelfState(QuestionShelf.Archive, InboxListState(InboxListState.Phase.Ready, questions)), {}, {}) }
        picture(
            "sent-empty",
            listOf(phones[0]),
        ) { ShelfScreen(ShelfState(QuestionShelf.Sent, InboxListState(InboxListState.Phase.Empty)), {}, {}) }
    }

    @Test
    fun groups() {
        val group =
            ChatGroup(
                "7",
                "Friday players",
                muted = false,
                ownerId = ME,
                members = (listOf(named(ME, "Sam Rivers")) + people).toImmutableList(),
            )
        val state =
            GroupInfoState(
                GroupInfoState.Phase.Ready,
                group,
                me = ME,
                shares = persistentListOf(group("7", last = message("2", null, id = "a", game = room))),
            )
        picture("group") { GroupInfoScreen(state, {}, {}, {}, {}) }
        picture("group-large", listOf(largeText)) { GroupInfoScreen(state, {}, {}, {}, {}) }
        picture("group-member", listOf(phones[1])) { GroupInfoScreen(state.copy(me = "3"), {}, {}, {}, {}) }
        picture("group-gone", listOf(phones[0])) { GroupInfoScreen(GroupInfoState(GroupInfoState.Phase.Gone), {}, {}, {}, {}) }
    }

    @Test
    fun sheets() {
        val choices =
            PeoplePickerState(
                recent = people,
                suggested = LoadState.Loaded(persistentListOf(named("20", "Aya Mansour"), named("21", "Leo"))),
                limit = 31,
            )
        picture("new-message") { OnvoSheet({}, SheetStyle.Tall) { NewMessagePage(choices, {}, {}, {}) } }
        val editor =
            GroupEditorState(
                isNew = true,
                room = GroupRoom.New,
                name = "Friday players",
                people = choices.copy(picked = persistentListOf(lina, people[1])),
            )
        picture("new-group") { OnvoSheet({}, SheetStyle.Tall) { GroupEditorPage(editor, {}) } }
        picture("new-group-refused", listOf(largeText, phones[1])) {
            OnvoSheet({}, SheetStyle.Tall) { GroupEditorPage(editor.copy(wasRefused = true), {}) }
        }
    }
}
