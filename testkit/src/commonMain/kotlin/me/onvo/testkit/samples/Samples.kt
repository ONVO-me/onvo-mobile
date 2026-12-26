@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package me.onvo.testkit.samples

/**
 * People, games and words for pictures and tests. Plain values: every module builds its own
 * models from them. All names are invented. The addresses never leave the machine: `shoot()` has the
 * pictures, and the domain does not exist.
 */
object Samples {
    /** The person whose app it is. */
    val me =
        SamplePerson("p-1", "nora", "Nora Haddad", "نورا حداد", "Makes small games about big seas", "أصنع ألعابا صغيرة عن بحار كبيرة", 1)

    val people =
        listOf(
            me,
            SamplePerson(
                "p-2",
                "kaito",
                "Kaito Mori",
                "كايتو موري",
                "Racing, ramen, repeat",
                "سباقات ورامن ثم سباقات",
                0,
                followers = 48_210,
                isVerified = true,
            ),
            SamplePerson(
                "p-3",
                "dayo",
                "Dayo Bello",
                "دايو بيلو",
                "Looking for a crew every Friday night",
                "أبحث عن فريق كل ليلة جمعة",
                2,
                followers = 912,
            ),
            SamplePerson(
                "p-4",
                "lina.k",
                "Lina Karam",
                "لينا كرم",
                "Level designer. Coffee first.",
                "مصممة مراحل. القهوة أولا.",
                3,
                followers = 12_804,
                isVerified = true,
            ),
            SamplePerson("p-5", "marcodelvento", "Marco del Vento", "ماركو دل فينتو", "", "", 4, followers = 77),
            SamplePerson("p-6", "ivy", "Ivy", "آيفي", "I draw tiny monsters", "أرسم وحوشا صغيرة", 5, followers = 5_320),
            SamplePerson(
                "p-7",
                "otis_plays",
                "Otis Whitfield-Montgomery",
                "أوتيس ويتفيلد مونتغمري",
                "High scores and low effort",
                "نقاط عالية وجهد قليل",
                6,
                followers = 1_204_330,
                isVerified = true,
            ),
            SamplePerson(
                "p-8",
                "zuri",
                "Zuri Amari",
                "زوري أماري",
                "Voice on, headset ready",
                "الصوت مفتوح والسماعة جاهزة",
                7,
                followers = 2_150,
            ),
        )

    val games =
        listOf(
            SampleGame(
                "g-1",
                "Rally Bay",
                "خليج الرالي",
                "Race your friends down the coast road",
                "سابق أصدقاءك على طريق الساحل",
                "rally",
                "racing",
                4.8,
                18_240,
                12,
                me.id,
            ),
            SampleGame(
                "g-2",
                "Ruins of the Tide",
                "أطلال المد",
                "Glide over a sea full of old stones",
                "انزلق فوق بحر مليء بالأحجار القديمة",
                "ruins",
                "adventure",
                4.6,
                9_310,
                4,
                "p-4",
            ),
            SampleGame(
                "g-3",
                "Moonboard",
                "لوح القمر",
                "Skate the dark side of the moon",
                "تزلج على الجانب المظلم من القمر",
                "moonboard",
                "sports",
                4.4,
                5_102,
                8,
                "p-2",
            ),
            SampleGame(
                "g-4",
                "Alley Nine",
                "الزقاق التاسع",
                "A cat, a city, nine locked doors",
                "قطة ومدينة وتسعة أبواب مغلقة",
                "alley",
                "puzzle",
                4.9,
                42_870,
                1,
                "p-7",
            ),
            SampleGame(
                "g-5",
                "Embers",
                "جمر",
                "Find each other before the forest goes dark",
                "ابحثوا عن بعضكم قبل أن تظلم الغابة",
                "embers",
                "horror",
                4.1,
                2_045,
                6,
                "p-6",
            ),
            SampleGame(
                "g-6",
                "Deep Quiet",
                "هدوء الأعماق",
                "Dive together, talk with lights only",
                "اغطسوا معا وتحدثوا بالأضواء فقط",
                "abyss",
                "simulation",
                4.7,
                11_660,
                2,
                "p-8",
            ),
            SampleGame(
                "g-7",
                "Meadow Mail",
                "بريد المرج",
                "Deliver letters in a village of giants",
                "وصل الرسائل في قرية العمالقة",
                "meadow",
                "casual",
                4.5,
                7_480,
                1,
                "p-4",
            ),
            SampleGame(
                "g-8",
                "Archer's Climb and the Long Way Back Home",
                "تسلق الرامي وطريق العودة الطويل إلى البيت",
                "Shoot, swing, climb",
                "صوب وتأرجح وتسلق",
                "archer",
                "action",
                3.9,
                860,
                4,
                "p-3",
            ),
            SampleGame(
                "g-9",
                "Dune Dinner",
                "عشاء الكثبان",
                "Cook for four in the middle of nowhere",
                "اطبخ لأربعة في وسط اللامكان",
                "dunes",
                "party",
                4.3,
                3_390,
                4,
                "p-5",
            ),
            SampleGame("g-10", "Ledge", "حافة", "One rope, two climbers", "حبل واحد ومتسلقان", "ledge", "co-op", 4.2, 1_975, 2, "p-2"),
            SampleGame(
                "g-11",
                "Keeper",
                "الحارس",
                "Keep the light on until morning",
                "أبق الضوء مشتعلا حتى الصباح",
                "lighthouse",
                "strategy",
                4.0,
                640,
                3,
                "p-6",
            ),
        )

    val posts =
        listOf(
            SampleText(
                "New track is live in Rally Bay. The last corner is mean, bring a friend.",
                "المسار الجديد متاح الآن في خليج الرالي. المنعطف الأخير صعب، أحضر صديقا معك.",
            ),
            SampleText(
                "Who is up for a round of Embers tonight? Room opens at 9, voice on.",
                "من يريد جولة جمر الليلة؟ الغرفة تفتح الساعة 9 والصوت مفتوح.",
            ),
            SampleText("First week of building: one cat, one door, 214 bugs.", "الأسبوع الأول من البناء: قطة واحدة وباب واحد و214 خطأ."),
            SampleText(
                "I rewrote the wave code three times and the sea finally feels heavy. If you play Ruins of the Tide today, " +
                    "sail to the far arch and wait for the evening light. Tell me what you hear there, I will read every answer. #gamedev @kaito",
                "أعدت كتابة كود الأمواج ثلاث مرات وأخيرا صار البحر ثقيلا. إذا لعبت أطلال المد اليوم فأبحر إلى القوس البعيد وانتظر ضوء المساء. " +
                    "أخبرني ماذا تسمع هناك، سأقرأ كل إجابة. #gamedev @kaito",
            ),
            SampleText("gg", "أحسنت"),
            SampleText(
                "Mixed team tonight: لينا و Kaito ضد Otis و Zuri. Best of 5.",
                "فريق مختلط الليلة: لينا و Kaito ضد Otis و Zuri، والفوز لمن يصل إلى 3.",
            ),
        )

    val comments =
        listOf(
            SampleText("The jump at 0:42 is unfair and I love it", "القفزة عند 0:42 غير عادلة وأنا أحبها"),
            SampleText("Save me a seat!", "احجزوا لي مكانا!"),
            SampleText("Which engine did you use for the water?", "أي محرك استخدمت للماء؟"),
            SampleText("Beat my time: 1:18.204", "حطم رقمي: 1:18.204"),
        )

    val messages =
        listOf(
            SampleText("Are you on?", "هل أنت متصل؟"),
            SampleText("Two minutes, finishing dinner", "دقيقتان، أنهي العشاء"),
            SampleText("Bring Dayo, we need a fourth", "أحضر دايو، ينقصنا لاعب رابع"),
            SampleText("Room code is on the card, just tap it", "رمز الغرفة على البطاقة، اضغط عليها فقط"),
            SampleText("That last round though", "يا لها من جولة أخيرة"),
        )

    val questions =
        listOf(
            SampleText("What was the first game you ever finished?", "ما أول لعبة أنهيتها؟"),
            SampleText("Do you listen to music while you build?", "هل تستمع إلى الموسيقى أثناء البناء؟"),
        )

    /** Portrait pictures for posts and stories, 4 by 5. */
    val photos = listOf("street", "island", "ramen", "torii").map { "$SAMPLE_HOST/photos/$it.webp" }

    fun person(id: String) = people.first { it.id == id }

    fun game(id: String) = games.first { it.id == id }
}

/** `.test` never resolves. */
const val SAMPLE_HOST = "https://samples.onvo.test"

/** The same words in both languages. */
data class SampleText(
    val en: String,
    val ar: String,
) {
    fun of(language: String) = if (language == "ar") ar else en
}

data class SamplePerson(
    val id: String,
    val username: String,
    val nameEn: String,
    val nameAr: String,
    val bioEn: String,
    val bioAr: String,
    private val portrait: Int,
    val followers: Int = 318,
    val following: Int = 204,
    val isVerified: Boolean = false,
) {
    val avatarUrl get() = "$SAMPLE_HOST/people/$portrait.webp"

    fun name(language: String) = if (language == "ar") nameAr else nameEn

    fun bio(language: String) = if (language == "ar") bioAr else bioEn
}

data class SampleGame(
    val id: String,
    val titleEn: String,
    val titleAr: String,
    val taglineEn: String,
    val taglineAr: String,
    private val art: String,
    val category: String,
    val rating: Double,
    val plays: Int,
    val maxPlayers: Int,
    val creatorId: String,
) {
    /** 16 by 9. */
    val coverUrl get() = "$SAMPLE_HOST/covers/$art.webp"

    /** Square. */
    val iconUrl get() = "$SAMPLE_HOST/icons/$art.webp"

    fun title(language: String) = if (language == "ar") titleAr else titleEn

    fun tagline(language: String) = if (language == "ar") taglineAr else taglineEn
}
