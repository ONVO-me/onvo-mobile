package me.onvo.testkit.posts

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostMedia
import me.onvo.testkit.people.author
import me.onvo.testkit.samples.SAMPLE_HOST
import me.onvo.testkit.samples.Samples

/** Posts of every kind in one language. */
class SamplePosts(
    private val language: String = "en",
) {
    private val now = Clock.System.now()

    fun person(id: String): Author = Samples.person(id).author(language)

    val me: Author get() = person(Samples.me.id)

    private fun words(
        en: String,
        ar: String,
    ) = if (language == "ar") ar else en

    fun post(
        id: Int,
        author: Author = person("p-2"),
        body: String? = Samples.posts[id % Samples.posts.size].of(language),
        media: PostMedia? = null,
        age: Duration = (id * 7).minutes,
    ) = Post(
        id = "$id",
        postId = "$id",
        body = body,
        media = media,
        author = author,
        counts = Post.Counts(likes = id * 37 % 900, reposts = id * 5 % 40, replies = id * 3 % 60),
        createdAt = now - age,
    )

    val text = post(1).copy(counts = Post.Counts(likes = 1_284, reposts = 96, replies = 41), viewer = Post.Viewer(liked = true))
    val long = post(3, person("p-4"), age = 3.hours).copy(viewer = Post.Viewer(bookmarked = true, reposted = true))
    val short = post(4, person("p-6"), age = 2.days)
    val photo =
        post(
            5,
            person("p-7"),
            words("Tokyo, five in the morning.", "طوكيو، الخامسة صباحا."),
            PostMedia.Image("$SAMPLE_HOST/photos/street.webp"),
        )
    val game =
        post(
            6,
            person("p-3"),
            Samples.posts[1].of(language),
            PostMedia.Game(
                GameRef(
                    id = "g-5",
                    kind = GameShareKind.Invite,
                    version = 3,
                    title = Samples.game("g-5").let { if (language == "ar") it.titleAr else it.titleEn },
                    image = Samples.game("g-5").coverUrl,
                    creator = "ivy",
                ),
            ),
        )
    val movie =
        post(
            7,
            person("p-5"),
            words("Watched this again. Still holds up.", "شاهدته مرة أخرى وما زال رائعا."),
            PostMedia.Movie(
                id = "m-1",
                title = words("The Lighthouse Keepers", "حراس المنارة"),
                poster = "$SAMPLE_HOST/covers/lighthouse.webp",
                backdrop = "$SAMPLE_HOST/covers/ruins.webp",
                overview =
                    words(
                        "Two strangers keep a light burning through the longest winter of their lives.",
                        "غريبان يحافظان على ضوء مشتعل خلال أطول شتاء في حياتهما.",
                    ),
                rating = 8.1,
                runtimeMinutes = 118,
                year = 2024,
            ),
        )
    val song =
        post(
            8,
            person("p-8"),
            words("Building to this all night", "أبني على هذه الأغنية طوال الليل"),
            PostMedia.Song(
                id = "s-1",
                title = words("Slow Harbour", "ميناء هادئ"),
                artist = "Marlo & the Tides",
                artwork = "$SAMPLE_HOST/covers/abyss.webp",
                previewUrl = "$SAMPLE_HOST/preview.m4a",
                durationMs = 30_000,
            ),
        )
    val code =
        post(
            9,
            person("p-4"),
            words("The whole trick, in six lines:", "الحيلة كلها في ستة أسطر:") +
                "\n```kotlin\n// Bob up and down with the sea\nfun height(x: Float, time: Float): Float {\n" +
                "    val swell = sin(x * 0.4f + time)\n    return swell * 1.8f + 2\n}\n```",
        )
    val link = post(10, person("p-7"), words("Notes on water shaders: ", "ملاحظات عن تظليل الماء: ") + "https://example.com/notes/water")
    val quote =
        post(11, person("p-2"), words("This is why I sail there every evening.", "لهذا أبحر إلى هناك كل مساء.")).copy(
            quoteId = "3",
            quote = Post.Quote("3", "3", long.body, author = long.author),
        )
    val quoteGone = post(12, person("p-6"), words("I miss this one", "أفتقد هذا المنشور")).copy(quoteId = "99")
    val answer =
        post(13, person("p-4"), words("Pong, on a borrowed laptop. It took all summer.", "بونغ، على حاسوب مستعار. استغرق الصيف كله."))
            .copy(question = Post.Question("q-1", Samples.questions[0].of(language), createdAt = now - 5.hours))
    val repost = post(14, person("p-6"), Samples.posts[2].of(language)).copy(repostedBy = person("p-8"))
    val flagged = post(15, person("p-5"), words("Covered words", "كلمات مغطاة")).copy(isFlagged = true, flaggedReason = "harassment")
    val guest = post(16, Author.Guest, words("Nobody knows I made this", "لا أحد يعرف أنني صنعت هذا")).copy(isAnonymous = true)
    val followers =
        post(
            17,
            me,
            words("Only for the crew: demo on Friday", "للفريق فقط: العرض يوم الجمعة"),
        ).copy(audience = PostAudience.Followers)

    val feed: List<Post>
        get() =
            listOf(
                text,
                photo,
                answer,
                game,
                repost,
                long,
                movie,
                quote,
                code,
                song,
                guest,
                flagged,
                link,
                followers,
                short,
                quoteGone,
            )

    fun reply(
        id: Int,
        parent: String,
        author: Author,
        body: String = Samples.comments[id % Samples.comments.size].of(language),
        thread: Post = text,
        age: Duration = 40.minutes - id.minutes,
    ) = Post(
        id = "$id",
        postId = thread.postId,
        parentId = parent,
        body = body,
        isComment = true,
        author = author,
        isAnonymous = author.isGuest,
        counts = Post.Counts(likes = id % 7),
        createdAt = now - age,
    )

    /** Below [text]: answers, answers to them on two levels, and one long branch. */
    val replies: List<Post>
        get() =
            listOf(
                reply(21, "1", person("p-3")),
                reply(22, "21", person("p-2"), words("You will not want to.", "لن ترغب في ذلك.")),
                reply(23, "22", person("p-3"), words("Challenge accepted", "قبلت التحدي")),
                reply(24, "1", person("p-4"), words("The water looks unreal. How long did it take?", "الماء يبدو خياليا. كم استغرق؟")),
                reply(
                    25,
                    "1",
                    Author.Guest,
                    words("I found a shortcut and I am not telling", "وجدت طريقا مختصرا ولن أخبر أحدا"),
                ).copy(guestId = "g4f2a1"),
                reply(26, "1", person("p-7")),
                reply(27, "26", person("p-8"), "1:17.940"),
                reply(28, "26", person("p-6"), "1:17.002"),
                reply(29, "28", person("p-7"), words("No way.", "مستحيل.")),
                reply(30, "29", person("p-6"), words("Way.", "ممكن.")),
            )
}
