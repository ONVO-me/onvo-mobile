package me.onvo.design.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipBar
import me.onvo.design.components.ChipRow
import me.onvo.design.components.Choice
import me.onvo.design.components.CodeField
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyArtImage
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.FactPill
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.LiveDot
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.OnvoBackdrop
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.OnvoToggle
import me.onvo.design.components.PillSurface
import me.onvo.design.components.PillsSize
import me.onvo.design.components.RatingBars
import me.onvo.design.components.RatingInput
import me.onvo.design.components.RatingLabel
import me.onvo.design.components.RatingStars
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonGameCard
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonPost
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.Slider
import me.onvo.design.components.StatusChip
import me.onvo.design.components.StatusKind
import me.onvo.design.components.StepIndicator
import me.onvo.design.components.StepperRow
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.SwipeTone
import me.onvo.design.components.TabsArrangement
import me.onvo.design.components.TimePicker
import me.onvo.design.components.TimeRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.components.UnderlineTabs
import me.onvo.design.components.skeleton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.ContentText
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Sample words in the language on screen, so that both writing directions can be judged. */
@Composable
private fun sample(
    english: String,
    arabic: String,
): String = if (LocalLanguage.current == "ar") arabic else english

@Composable
internal fun ChoicesPage() {
    var feed by remember { mutableStateOf("forYou") }
    var section by remember { mutableStateOf("store") }
    var billing by remember { mutableStateOf("yearly") }
    var genre by remember { mutableStateOf("all") }
    var tab by remember { mutableStateOf("posts") }
    var isPicked by remember { mutableStateOf(true) }
    var isOpen by remember { mutableStateOf(true) }
    var volume by remember { mutableFloatStateOf(0.6f) }
    GallerySection("SegmentedPills") {
        SegmentedPills(
            feed,
            persistentListOf(Choice("forYou", sample("For you", "لك")), Choice("following", sample("Following", "تتابعهم"))),
            { feed = it },
            size = PillsSize.Compact,
        )
        SegmentedPills(
            section,
            persistentListOf(
                Choice("store", sample("Store", "المتجر"), OnvoIcon.Store),
                Choice("rooms", sample("Rooms", "الغرف"), OnvoIcon.People, count = 8),
                Choice("library", sample("Library", "مكتبتي"), OnvoIcon.Library),
            ),
            { section = it },
            fullWidth = true,
        )
        SegmentedPills(
            billing,
            persistentListOf(
                Choice("monthly", sample("Monthly", "شهري")),
                Choice("yearly", sample("Yearly", "سنوي"), note = sample("17% off", "وفّر 17%")),
            ),
            { billing = it },
            fullWidth = true,
        )
        SegmentedPills(billing, persistentListOf(Choice("monthly", "A"), Choice("yearly", "B")), {}, enabled = false)
    }
    GallerySection("ChipBar, ChipRow") {
        ChipBar(
            genre,
            persistentListOf(
                Choice("all", sample("All games", "كل الألعاب"), OnvoIcon.Grid),
                Choice("adventure", sample("Adventure", "مغامرات"), count = 24),
                Choice("sandbox", sample("Sandbox", "عوالم حرة"), count = 9),
                Choice("action", sample("Action", "أكشن"), count = 112),
                Choice("racing", sample("Racing", "سباقات"), count = 17),
            ),
            { genre = it },
        )
        ChipRow {
            Chip("Mosslight", { isPicked = !isPicked }, icon = OnvoIcon.Games, isOn = isPicked, showsClear = true)
            Chip(sample("Open seats", "غرف متاحة"), { isOpen = !isOpen }, icon = OnvoIcon.Check, isOn = isOpen)
            Chip(sample("Voice", "محادثة صوتية"), {}, icon = OnvoIcon.Mic, enabled = false)
        }
    }
    GallerySection("UnderlineTabs") {
        val tabs =
            persistentListOf(
                Choice("posts", sample("Posts", "المنشورات")),
                Choice("games", sample("Games", "الألعاب"), count = 3),
                Choice("replies", sample("Replies", "الردود")),
                Choice("saved", sample("Saved", "المحفوظات")),
            )
        UnderlineTabs(tab, tabs, { tab = it })
        UnderlineTabs(tab, tabs, { tab = it }, arrangement = TabsArrangement.Equal)
    }
    GallerySection("OnvoToggle, Slider, StepIndicator") {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            OnvoToggle(isOpen, { isOpen = it }, "Open")
            OnvoToggle(!isOpen, { isOpen = !it }, "Closed")
            OnvoToggle(true, {}, "Fixed", enabled = false)
        }
        Slider(volume, { volume = it }, "Volume", step = 0.1f)
        Slider(0.3f, {}, "Fixed", enabled = false)
        StepIndicator(2, 4)
    }
}

@Composable
internal fun FieldsPage() {
    var name by remember { mutableStateOf("mosslight") }
    var bio by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var minutes by remember { mutableIntStateOf(22 * 60 + 30) }
    GallerySection("OnvoTextField") {
        OnvoTextField(
            sample("Username", "اسم المستخدم"),
            name,
            { name = it },
            prefix = "@",
            hint = sample("Letters, numbers and _", "أحرف وأرقام و _"),
            limit = 24,
            isLatin = true,
        )
        OnvoTextField(
            sample("Password", "كلمة المرور"),
            "secret",
            {},
            isSecure = true,
            isLatin = true,
            error = sample("Use at least 8 characters.", "استخدم 8 أحرف على الأقل."),
        )
        OnvoTextField(
            sample("About you", "نبذة عنك"),
            bio,
            { bio = it },
            prompt = sample("A line or two", "سطر أو سطران"),
            limit = 160,
            minLines = 3,
            maxLines = 6,
        )
        OnvoTextField(sample("Email", "البريد"), "", {}, prompt = sample("Not set", "غير محدد"), enabled = false)
    }
    GallerySection("SearchField, GrowingTextField") {
        SearchField(query, { query = it }, sample("Search games", "ابحث عن لعبة"))
        SearchField("Moss", {}, "Search", isLoading = true, onCancel = {})
        Card(padding = 14.dp) { GrowingTextField(message, { message = it }, sample("Write a message", "اكتب رسالة")) }
        CharacterCount(170, 160)
    }
    GallerySection("CodeField") {
        CodeField("123", {}, focusesOnAppear = false)
        CodeField("123456", {}, focusesOnAppear = false, error = sample("That code isn’t right.", "الرمز غير صحيح."))
    }
    GallerySection("TimePicker") { TimePicker(minutes, { minutes = it }) }
}

@Composable
internal fun RowsPage() {
    var isPrivate by remember { mutableStateOf(true) }
    var players by remember { mutableIntStateOf(4) }
    var minutes by remember { mutableIntStateOf(22 * 60 + 30) }
    GallerySection("SectionHeader") {
        SectionHeader(sample("Top rated", "الأعلى تقييمًا"), actionTitle = sample("See all", "عرض الكل"))
        SectionHeader(sample("Rooms", "الغرف"), subtitle = sample("People playing right now", "أشخاص يلعبون الآن"), count = 4)
    }
    GallerySection("GroupedSection") {
        GroupedSection(
            title = sample("Account", "الحساب"),
            footer = sample("Only people you accept can see your posts.", "لا يرى منشوراتك إلا من تقبلهم."),
        ) {
            ActionRow(
                sample("Sign-in and security", "تسجيل الدخول والأمان"),
                {},
                detail = sample("Username, email, phone and password", "اسم المستخدم والبريد والهاتف وكلمة المرور"),
                icon = OnvoIcon.Key,
                accessory = RowAccessory.Chevron,
            )
            ActionRow(
                sample("Language", "اللغة"),
                {},
                icon = OnvoIcon.Language,
                value = sample("English", "العربية"),
                accessory = RowAccessory.Chevron,
            )
            ActionRow(
                sample("Follow requests", "طلبات المتابعة"),
                {},
                icon = OnvoIcon.PersonPlus,
                badge = 3,
                accessory = RowAccessory.Chevron,
            )
            ToggleRow(sample("Private account", "حساب خاص"), isPrivate, { isPrivate = it }, icon = OnvoIcon.Lock)
            ToggleRow(
                sample("Allow replies", "السماح بالردود"),
                false,
                {},
                detail = sample("Off while your account is private", "متوقف ما دام حسابك خاصًا"),
                icon = OnvoIcon.Comment,
                enabled = !isPrivate,
            )
            StepperRow(sample("Players", "اللاعبون"), players, { players = it }, 1..8)
            TimeRow(sample("Quiet from", "الهدوء من"), minutes, { minutes = it })
            ActionRow(sample("Help and support", "المساعدة والدعم"), {}, icon = OnvoIcon.Support, accessory = RowAccessory.External)
            ActionRow(sample("Exporting your data", "تصدير بياناتك"), {}, icon = OnvoIcon.Download, isLoading = true)
            ActionRow(sample("Sign out", "تسجيل الخروج"), {}, icon = OnvoIcon.SignOut, isDestructive = true)
        }
    }
    GallerySection("Card, Hairline, InfoNote") {
        Card {
            Text(sample("Your plan", "خطتك"), style = OnvoTheme.type.headline)
            Hairline()
            Text(
                sample("Plus renews on January 12.", "تتجدد Plus في 12 يناير."),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
            )
        }
        InfoNote(sample("Guests can join, but their progress isn’t saved.", "يمكن للضيوف الانضمام، لكن تقدّمهم لا يُحفظ."))
        InfoNote(
            sample("Rooms with voice are part of Plus.", "الغرف الصوتية من مزايا Plus."),
            icon = OnvoIcon.Sparkles,
            tone = NoteTone.Highlight,
            actionTitle = sample("See plans", "عرض الخطط"),
        )
        InfoNote(
            sample("This room closes in five minutes.", "تُغلق هذه الغرفة بعد خمس دقائق."),
            icon = OnvoIcon.Clock,
            tone = NoteTone.Warning,
        )
        InfoNote(
            sample("Deleting a game can’t be undone.", "لا يمكن التراجع عن حذف اللعبة."),
            icon = OnvoIcon.Warning,
            tone = NoteTone.Danger,
        )
    }
    GallerySection("SwipeActions") {
        SwipeActions(
            start = persistentListOf(SwipeAction(sample("Reply", "رد"), OnvoIcon.Reply, SwipeTone.Action) {}),
            end =
                persistentListOf(
                    SwipeAction(sample("Delete", "حذف"), OnvoIcon.Trash, SwipeTone.Danger) {},
                    SwipeAction(sample("Archive", "أرشفة"), OnvoIcon.Archive) {},
                ),
            onClick = {},
        ) { ActionRowPreview() }
    }
}

@Composable
private fun ActionRowPreview() = me.onvo.design.components.OnvoRow(
    sample("Swipe this row", "اسحب هذا الصف"),
    detail = sample("In both directions", "في الاتجاهين"),
    icon = OnvoIcon.Chat,
)

@Composable
internal fun StatusPage() {
    val art = Brush.linearGradient(listOf(Color(0xFFFFC46B), Color(0xFF3FA7A0)))
    var rating by remember { mutableStateOf<Int?>(4) }
    GallerySection("FactPill") {
        FlowLayout(spacing = OnvoSpacing.lg) {
            FactPill(sample("1–8 players", "1–8 لاعبين"), icon = OnvoIcon.People, surface = PillSurface.Plain)
            FactPill(sample("43 plays", "43 مرة لعب"), icon = OnvoIcon.PlayCircle, surface = PillSurface.Plain)
        }
        FlowLayout {
            FactPill(sample("Adventure", "مغامرات"), icon = OnvoIcon.Games)
            FactPill(sample("Voice", "صوت"), icon = OnvoIcon.Mic)
            FactPill(sample("Updated today", "حُدّثت اليوم"))
        }
    }
    GallerySection("StatusChip") {
        FlowLayout { for (kind in StatusKind.entries) StatusChip(kind) }
        Box(
            Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(OnvoShape.xl)
                .background(art)
                .padding(12.dp),
            Alignment.BottomStart,
        ) {
            FlowLayout {
                StatusChip(StatusKind.Live, isOnArt = true)
                StatusChip(StatusKind.Draft, isOnArt = true)
                StatusChip(StatusKind.New, isOnArt = true)
                FactPill("5/8", icon = OnvoIcon.People, surface = PillSurface.OnArt)
            }
        }
    }
    GallerySection("LiveDot, SeatMeter") {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            LiveDot(size = 10.dp)
            SeatMeter(5, 8)
            SeatMeter(4, 4)
            SeatMeter(11, 16)
        }
    }
    GallerySection("Ratings") {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            RatingStars(3.6, size = 22.dp)
            RatingLabel(4.65, count = 1280)
        }
        RatingInput(rating, { rating = it })
        RatingBars(persistentListOf(82, 24, 6, 0, 3))
    }
    GallerySection("Hint") {
        Hint(sample("People see this name in rooms.", "يظهر هذا الاسم في الغرف."), icon = OnvoIcon.Info)
        Hint(sample("This username is free.", "اسم المستخدم متاح."), icon = OnvoIcon.CheckCircle, tone = HintTone.Success)
        Hint(
            sample("You can change it again in 14 days, and until then everybody sees the old one.", "يمكنك تغييره مجددًا بعد 14 يومًا."),
            icon = OnvoIcon.Clock,
            tone = HintTone.Warning,
        )
        Hint(sample("Use at least 8 characters.", "استخدم 8 أحرف على الأقل."), icon = OnvoIcon.Alert, tone = HintTone.Danger)
    }
}

@Composable
internal fun StatesPage() {
    GallerySection("Empty art") {
        FlowLayout(spacing = 4.dp, lineSpacing = 4.dp) { for (art in EmptyArt.entries) EmptyArtImage(art, size = 88.dp) }
    }
    GallerySection("EmptyState, ErrorState") {
        EmptyState(
            sample("No saved posts yet", "لا توجد منشورات محفوظة"),
            art = EmptyArt.Bookmarks,
            message = sample("Save a post to find it here.", "احفظ منشورًا لتجده هنا."),
        )
        ErrorState(AppError.Network.ServerError(500), onRetry = {})
        CompositionLocalProvider(LocalIsOnline provides false) {
            OfflineBanner()
            InlineErrorState(AppError.Network.NoConnection(), {})
        }
        LoadMoreFooter(hasMore = true, error = null, onRetry = {})
    }
}

@Composable
internal fun SkeletonsPage() {
    GallerySection("Skeleton") {
        SkeletonList(2) { SkeletonRow(margin = 0.dp) }
        Row(Modifier.skeleton(), Arrangement.spacedBy(OnvoSpacing.md)) {
            SkeletonGameCard(Modifier.weight(1f))
            SkeletonGameCard(Modifier.weight(1f))
        }
        SkeletonPost(Modifier.skeleton(), showsMedia = true, margin = 0.dp)
    }
    GallerySection("OnvoBackdrop") { OnvoBackdrop(Modifier.height(260.dp).clip(OnvoShape.card)) }
}

@Composable
internal fun WordsPage() {
    val now = remember { Clock.System.now() }
    val mixed =
        "Playing Mosslight with @maya_w tonight, who joins? #onvo https://onvo.me/games/mosslight" +
            "\nنلعب الليلة مع @maya_w، من ينضم؟ #ألعاب"
    GallerySection("ContentText") {
        ContentText(mixed, Modifier.fillMaxWidth(), onMention = {}, onHashtag = {}, onLink = {})
        Column {
            ContentText(
                List(8) { mixed }.joinToString(" "),
                Modifier.fillMaxWidth().heightIn(min = 40.dp),
                style = OnvoTheme.type.callout,
                maxLines = 4,
                isExpandable = true,
                onMention = {},
            )
        }
    }
    GallerySection("RelativeTimeText") {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
            RelativeTimeText(now - 5.seconds)
            RelativeTimeText(now - 3.hours)
            RelativeTimeText(now - 240.hours)
        }
    }
}
