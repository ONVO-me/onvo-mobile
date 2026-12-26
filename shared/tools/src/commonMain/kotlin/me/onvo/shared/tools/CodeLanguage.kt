package me.onvo.shared.tools

/** The languages of the code editor. [title] is a proper name and stays the same in every language. */
enum class CodeLanguage(
    val tag: String,
    val title: String,
    vararg val aliases: String,
) {
    Plain("", "Text", "text", "txt", "plaintext"),
    JavaScript("js", "JavaScript", "javascript", "jsx", "mjs"),
    TypeScript("ts", "TypeScript", "typescript", "tsx"),
    Html("html", "HTML", "xml", "svg", "htm"),
    Css("css", "CSS", "scss"),
    Python("python", "Python", "py"),
    Kotlin("kotlin", "Kotlin", "kt", "kts"),
    Swift("swift", "Swift"),
    Java("java", "Java"),
    CSharp("csharp", "C#", "cs", "c#"),
    Cpp("cpp", "C++", "c", "c++", "h", "hpp"),
    Go("go", "Go", "golang"),
    Rust("rust", "Rust", "rs"),
    Php("php", "PHP"),
    Ruby("ruby", "Ruby", "rb"),
    Sql("sql", "SQL"),
    Json("json", "JSON"),
    Shell("bash", "Shell", "sh", "shell", "zsh"),
    Lua("lua", "Lua"),
    ;

    companion object {
        /** The language behind the word after the three back ticks. */
        fun of(tag: String): CodeLanguage {
            val wanted = tag.trim().lowercase()
            return entries.firstOrNull { it.tag == wanted || wanted in it.aliases } ?: Plain
        }
    }
}
