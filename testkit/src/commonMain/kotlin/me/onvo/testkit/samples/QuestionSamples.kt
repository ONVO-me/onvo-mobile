package me.onvo.testkit.samples

import kotlin.time.Instant
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SenderHint
import me.onvo.domain.questions.SentStatus

/** Questions in every shape the inbox knows. All people are made up. */
object QuestionSamples {
    /** Pictures of screens show times beside this moment. */
    val now = Instant.parse("2026-12-20T18:00:00Z")

    val maya = Author(id = "11", username = "maya", displayName = "Maya Rivers", isVerified = true)
    val leo = Author(id = "12", username = "leo", displayName = "Leo Brandt")
    val longName = Author(id = "13", username = "maximiliana_of_the_far_north", displayName = "Maximiliana Alexandrovna of the Far North")

    val anonymous =
        Question(
            id = "7",
            createdAt = Instant.parse("2026-12-20T17:42:00Z"),
            body = "What do you play when you only have ten minutes?",
            senderKey = "key-7",
            hint = SenderHint.Locked,
        )
    val revealed = anonymous.copy(id = "8", hint = SenderHint.Revealed(id = "4821", country = "JO", device = "Android"))
    val named =
        Question(
            id = "9",
            createdAt = Instant.parse("2026-12-20T12:00:00Z"),
            body = "Loved your last level. How long did the lighting take you?",
            person = leo,
            isAnonymous = false,
            about = Question.AboutPost("90", "900", "Mosslight is out. Go get lost in it.", false, maya),
        )
    val arabic = anonymous.copy(id = "10", body = "ما اللعبة التي تعود إليها كل شتاء، ولماذا؟")
    val long =
        anonymous.copy(
            id = "14",
            body =
                "I have been following your projects since the very first prototype and I always wondered how you decide " +
                    "what to keep. Do you write everything down first, or do you just try things until something feels right? " +
                    "And when a mechanic does not work, how long do you give it before you throw it away? I am stuck with my own " +
                    "game right now and I can not tell whether I am patient or stubborn.",
        )
    val covered = anonymous.copy(id = "15", body = "These words must never be drawn.", isFlagged = true, flaggedReason = "harassment")
    val song =
        anonymous.copy(
            id = "16",
            body = "This one for the credits?",
            media = PostMedia.Song(id = "s1", title = "Paper Lanterns", artist = "Nightswim"),
        )

    /** Only a picture, without a word. */
    val picture = anonymous.copy(id = "17", body = null, media = PostMedia.Image("https://cdn.example/picture.webp"))

    val waiting =
        Question(
            id = "20",
            createdAt = Instant.parse("2026-12-20T09:00:00Z"),
            body = "Which film would you show somebody who hates films?",
            person = maya,
            sent = SentStatus(answered = false, delivery = null),
        )
    val seen = waiting.copy(id = "21", sent = SentStatus(answered = false, delivery = SentStatus.Delivery.Seen))
    val answered = waiting.copy(id = "22", sent = SentStatus(answered = true, delivery = null), postId = "2200")
}
