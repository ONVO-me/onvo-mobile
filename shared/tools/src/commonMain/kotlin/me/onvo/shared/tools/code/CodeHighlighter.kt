package me.onvo.shared.tools.code

import me.onvo.shared.tools.CodeLanguage

/** What a piece of code is. Everything that has no kind of its own is plain. */
internal enum class CodeTokenKind { Keyword, Type, Text, Number, Comment, Name, Tag }

internal data class CodeToken(
    val start: Int,
    val end: Int,
    val kind: CodeTokenKind,
)

/**
 * Finds what to paint. It reads the code once from start to end and knows words, texts, numbers and
 * comments, but no grammar: half-written code is the normal case here and has to look right as well.
 */
internal object CodeHighlighter {
    fun tokens(
        code: String,
        language: CodeLanguage,
    ): List<CodeToken> = when (language) {
        CodeLanguage.Plain -> emptyList()
        CodeLanguage.Html -> MarkupReader(code).read()
        else -> Reader(code, CodeRules.of(language)).read()
    }
}

private class Reader(
    private val code: String,
    private val rules: CodeRules,
) {
    private val tokens = ArrayList<CodeToken>()
    private var at = 0

    fun read(): List<CodeToken> {
        while (at < code.length) {
            val char = code[at]
            when {
                readComment() || readText() -> Unit
                char.isDigit() -> readNumber()
                char.isLetter() || char == '_' || char in rules.wordStarts -> readWord()
                else -> at++
            }
        }
        return tokens
    }

    private fun add(
        start: Int,
        kind: CodeTokenKind,
    ) {
        if (at > start) tokens += CodeToken(start, at, kind)
    }

    private fun readComment(): Boolean {
        val start = at
        rules.blockComment?.let { (open, close) ->
            if (code.startsWith(open, at)) {
                val end = code.indexOf(close, at + open.length)
                at = if (end < 0) code.length else end + close.length
                add(start, CodeTokenKind.Comment)
                return true
            }
        }
        if (rules.lineComments.none { code.startsWith(it, at) }) return false
        at = code.indexOf('\n', at).let { if (it < 0) code.length else it }
        add(start, CodeTokenKind.Comment)
        return true
    }

    private fun readText(): Boolean {
        val quote = rules.quotes.firstOrNull { code.startsWith(it, at) } ?: return false
        val start = at
        at += quote.length
        // A quote that nobody closed ends with its line, else it would paint the rest of the code.
        val spansLines = quote.length == 3 || quote == "`"
        while (at < code.length) {
            when {
                code.startsWith(quote, at) -> {
                    at += quote.length
                    break
                }
                code[at] == '\\' && quote.length == 1 -> at = minOf(at + 2, code.length)
                code[at] == '\n' && !spansLines -> break
                else -> at++
            }
        }
        // {"name": 1} and { color: red } read better when names and values differ.
        val isName = rules.namesBeforeColon && isBeforeColon()
        add(start, if (isName) CodeTokenKind.Name else CodeTokenKind.Text)
        return true
    }

    private fun readNumber() {
        val start = at
        while (at < code.length && (code[at].isLetterOrDigit() || code[at] == '_' || isDecimalPoint(at))) at++
        add(start, CodeTokenKind.Number)
    }

    private fun isDecimalPoint(index: Int) = code[index] == '.' && code.getOrNull(index + 1)?.isDigit() == true

    private fun readWord() {
        val start = at
        at++
        while (at < code.length && (code[at].isLetterOrDigit() || code[at] == '_' || code[at] in rules.wordParts)) at++
        val word = code.substring(start, at)
        val known = if (rules.ignoresCase) word.lowercase() else word
        when {
            known in rules.keywords -> add(start, CodeTokenKind.Keyword)
            rules.namesBeforeColon && isBeforeColon() -> add(start, CodeTokenKind.Name)
            code.getOrNull(at) == '(' -> add(start, CodeTokenKind.Name)
            rules.typesAreUpperCase && word.first().isUpperCase() -> add(start, CodeTokenKind.Type)
        }
    }

    private fun isBeforeColon(): Boolean {
        var next = at
        while (next < code.length && code[next] == ' ') next++
        return code.getOrNull(next) == ':'
    }
}

/** Tags, their attributes and comments of HTML. */
private class MarkupReader(
    private val code: String,
) {
    private val tokens = ArrayList<CodeToken>()
    private var at = 0

    fun read(): List<CodeToken> {
        while (true) {
            at = code.indexOf('<', at)
            if (at < 0) return tokens
            if (code.startsWith("<!--", at)) readComment() else readTag()
        }
    }

    private fun readComment() {
        val start = at
        val end = code.indexOf("-->", at + 4)
        at = if (end < 0) code.length else end + 3
        tokens += CodeToken(start, at, CodeTokenKind.Comment)
    }

    private fun readTag() {
        val start = at++
        if (code.getOrNull(at) == '/' || code.getOrNull(at) == '!') at++
        if (code.getOrNull(at)?.isLetter() != true) return
        skipName()
        tokens += CodeToken(start, at, CodeTokenKind.Tag)
        while (at < code.length && code[at] != '>' && code[at] != '<') {
            when {
                isName(code[at]) -> {
                    val name = at
                    skipName()
                    tokens += CodeToken(name, at, CodeTokenKind.Name)
                }
                code[at] == '=' -> readValue()
                else -> at++
            }
        }
    }

    private fun readValue() {
        at++
        while (at < code.length && code[at].isWhitespace()) at++
        val start = at
        val quote = code.getOrNull(at)
        if (quote == '"' || quote == '\'') {
            val end = code.indexOf(quote, at + 1)
            at = if (end < 0) code.length else end + 1
        } else {
            while (at < code.length && !code[at].isWhitespace() && code[at] != '>') at++
        }
        if (at > start) tokens += CodeToken(start, at, CodeTokenKind.Text)
    }

    private fun skipName() {
        while (at < code.length && isName(code[at])) at++
    }

    private fun isName(char: Char) = char.isLetterOrDigit() || char in "-_:@."
}
