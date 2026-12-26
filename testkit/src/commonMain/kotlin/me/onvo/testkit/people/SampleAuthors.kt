package me.onvo.testkit.people

import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.testkit.samples.SamplePerson
import me.onvo.testkit.samples.Samples

/** The people of [Samples] as the app knows them. */
fun Samples.authors(language: String = "en"): List<Author> = people.map { it.author(language) }

fun SamplePerson.author(language: String = "en"): Author = Author(
    id = id,
    username = username,
    displayName = name(language),
    avatarUrl = avatarUrl,
    isVerified = isVerified,
    bio = bio(language).ifEmpty { null },
)

fun SamplePerson.profile(language: String = "en"): Profile =
    Profile(author(language), counts = Profile.Counts(followers = followers, following = following))
