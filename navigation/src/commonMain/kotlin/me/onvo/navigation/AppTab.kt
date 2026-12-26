package me.onvo.navigation

/** The five places of the bottom bar, in order. */
enum class AppTab {
    Home,
    Games,
    Build,
    Inbox,
    You,
    ;

    /** Key of the title in the string tables. */
    val title: String get() = "shell.tab." + name.lowercase()
}

/** Sections that share one tab. */
enum class GamesSection { Store, Rooms, Library }

enum class BuildSection { Create, Projects }
