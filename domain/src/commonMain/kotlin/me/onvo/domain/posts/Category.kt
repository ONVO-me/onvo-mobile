package me.onvo.domain.posts

/** What a post is about. The app offers only [featured]. */
enum class Category(
    val slug: String,
) {
    Technology("technology"),
    BusinessFinance("business_finance"),
    Health("health"),
    Education("education"),
    Entertainment("entertainment"),
    Sports("sports"),
    Science("science"),
    ArtsDesign("arts_design"),
    Food("food"),
    Travel("travel"),
    Gaming("gaming"),
    Lifestyle("lifestyle"),
    ;

    companion object {
        val featured = listOf(Gaming, Technology, BusinessFinance, Health, Entertainment, Sports, Food)

        fun of(slug: String?): Category? = entries.firstOrNull { it.slug == slug }
    }
}
