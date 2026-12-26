package me.onvo.shared.posts.text

/** What a piece of code is, as far as its color goes. */
enum class CodeTone { Comment, Text, Number, Keyword, Name, Tag }

data class CodeSpan(
    val start: Int,
    val end: Int,
    val tone: CodeTone,
)

/** One pass over the text, without understanding the language. Good enough to read by. */
fun highlightCode(
    code: String,
    language: String?,
): List<CodeSpan> {
    val spans = mutableListOf<CodeSpan>()
    val isMarkup = language in setOf("html", "xml", "svg", "vue") || (language == null && code.trimStart().startsWith("<"))
    val hashComments = language in setOf("python", "py", "ruby", "rb", "bash", "sh", "shell", "zsh", "yaml", "yml", "toml", "r")
    val dashComments = language in setOf("sql", "lua", "haskell", "hs")
    // "#" starts a color or a selector in CSS, and a preprocessor line in C.
    var index = 0
    while (index < code.length) {
        val char = code[index]
        val start = index
        val tone: CodeTone? =
            when {
                isMarkup && code.startsWith("<!--", index) -> {
                    index = after(code, "-->", index + 4)
                    CodeTone.Comment
                }
                isMarkup && char == '<' -> {
                    index += 1
                    while (index < code.length && (code[index].isLetterOrDigit() || code[index] in "/!-:_")) index += 1
                    CodeTone.Tag
                }
                code.startsWith("/*", index) -> {
                    index = after(code, "*/", index + 2)
                    CodeTone.Comment
                }
                // The address in "https://" is not a comment.
                code.startsWith("//", index) && !hashComments && !isMarkup && code.getOrNull(index - 1) != ':' -> {
                    index = endOfLine(code, index)
                    CodeTone.Comment
                }
                hashComments && char == '#' || dashComments && code.startsWith("--", index) -> {
                    index = endOfLine(code, index)
                    CodeTone.Comment
                }
                char == '"' || char == '\'' || char == '`' -> {
                    index = endOfText(code, index)
                    CodeTone.Text
                }
                char.isDigit() -> {
                    while (index < code.length && (code[index].isLetterOrDigit() || code[index] == '.' || code[index] == '_')) index += 1
                    CodeTone.Number
                }
                char.isLetter() || char == '_' || char == '$' -> {
                    while (index < code.length && (code[index].isLetterOrDigit() || code[index] == '_' || code[index] == '$')) index += 1
                    val word = code.substring(start, index)
                    when {
                        isMarkup -> null
                        word in keywords || language == "sql" && word.lowercase() in sqlKeywords -> CodeTone.Keyword
                        code.getOrNull(index) == '(' -> CodeTone.Name
                        else -> null
                    }
                }
                else -> {
                    index += 1
                    null
                }
            }
        if (tone != null) spans += CodeSpan(start, index, tone)
    }
    return spans
}

private fun after(
    code: String,
    end: String,
    from: Int,
): Int {
    val found = code.indexOf(end, from)
    return if (found < 0) code.length else found + end.length
}

private fun endOfLine(
    code: String,
    from: Int,
): Int = code.indexOf('\n', from).let { if (it < 0) code.length else it }

/** An apostrophe in a comment or in prose must not color the rest of the file, so a line ends it. */
private fun endOfText(
    code: String,
    from: Int,
): Int {
    val quote = code[from]
    var index = from + 1
    while (index < code.length) {
        when (code[index]) {
            '\\' -> index += 1
            quote -> return index + 1
            '\n' -> if (quote != '`') return index
        }
        index += 1
    }
    return code.length
}

private val keywords =
    (
        "abstract as async await break case catch class companion const constructor continue data debugger def default defer " +
            "del delete do elif else enum except export extends extension extern false final finally fn for foreach from fun func " +
            "function global goto guard if impl implements import in inline instanceof int interface internal is lambda let long " +
            "loop match mod module mut namespace native new nil none None not null object of open operator or override package " +
            "pass private protected protocol pub public raise readonly record ref return sealed self Self short sizeof static " +
            "struct super suspend switch template then this throw throws trait true True False try type typealias typeof undefined " +
            "union unless unsafe until use using val var virtual void volatile when where while with yield bool boolean byte char " +
            "double float string and echo fi done esac"
    ).split(' ').toSet()

private val sqlKeywords =
    (
        "select from where insert into values update set delete create table index view drop alter join left right inner outer " +
            "on and or not null as order by group having limit offset union all distinct primary key foreign references default " +
            "case when then else end in is like between exists with returning begin commit rollback"
    ).split(' ').toSet()
