package me.onvo.shared.tools.code

import me.onvo.shared.tools.CodeLanguage

/** The few things that the highlighter has to know about a language. */
internal class CodeRules(
    words: String,
    val lineComments: List<String> = listOf("//"),
    val blockComment: Pair<String, String>? = "/*" to "*/",
    val quotes: List<String> = listOf("\"", "'"),
    val ignoresCase: Boolean = false,
    val typesAreUpperCase: Boolean = true,
    /** Objects and style sheets: the word before a colon is a name. */
    val namesBeforeColon: Boolean = false,
    val wordStarts: String = "",
    val wordParts: String = "",
) {
    val keywords = words.split(' ').toHashSet()

    companion object {
        private val hash = listOf("#")

        private const val SCRIPT =
            "async await break case catch class const continue default delete do else export extends " +
                "false finally for from function if import in instanceof let new null of return static super switch this throw true " +
                "try typeof undefined var void while yield"
        private const val C_LIKE =
            "bool break case catch char class const continue default delete do double else enum extern false " +
                "float for goto if int long namespace new null private protected public return short signed sizeof static struct switch " +
                "this throw true try typedef union unsigned using virtual void volatile while"

        private val javaScript = CodeRules(SCRIPT, quotes = listOf("\"", "'", "`"), wordStarts = "$", wordParts = "$")
        private val typeScript =
            CodeRules(
                "$SCRIPT abstract any as boolean declare enum implements interface keyof namespace never number private protected public " +
                    "readonly satisfies string type unknown",
                quotes = listOf("\"", "'", "`"),
                wordStarts = "$",
                wordParts = "$",
            )
        private val css =
            CodeRules(
                "auto block flex grid inherit initial none solid absolute relative fixed sticky important",
                lineComments = emptyList(),
                typesAreUpperCase = false,
                namesBeforeColon = true,
                wordStarts = "-@#.",
                wordParts = "-",
            )
        private val python =
            CodeRules(
                "False None True and as assert async await break class continue def del elif else except finally for from global if " +
                    "import in is lambda match nonlocal not or pass raise return self try while with yield",
                lineComments = hash,
                blockComment = null,
                quotes = listOf("\"\"\"", "'''", "\"", "'"),
            )
        private val kotlin =
            CodeRules(
                "abstract as break by catch class companion const continue data do else enum expect actual false final finally for fun " +
                    "if import in inline inner interface internal is lateinit null object open operator out override package private " +
                    "protected public reified return sealed super suspend this throw true try typealias val var vararg when where while",
                quotes = listOf("\"\"\"", "\"", "'"),
            )
        private val swift =
            CodeRules(
                "actor any as associatedtype async await break case catch class continue default defer deinit do else enum extension " +
                    "fallthrough false fileprivate final for func get guard if import in init inout internal is lazy let mutating nil " +
                    "open override private protocol public repeat return self set some static struct super switch throw throws true try " +
                    "typealias var weak where while",
                quotes = listOf("\"\"\"", "\""),
                wordStarts = "@",
            )
        private val java =
            CodeRules(
                "abstract assert boolean break byte case catch char class const continue default do double else enum extends false final " +
                    "finally float for if implements import instanceof int interface long native new null package private protected " +
                    "public record return short static super switch synchronized this throw throws transient true try var void " +
                    "volatile while",
                quotes = listOf("\"\"\"", "\"", "'"),
                wordStarts = "@",
            )
        private val cSharp =
            CodeRules(
                "$C_LIKE abstract as async await base byte checked decimal delegate event explicit finally foreach get implicit in init " +
                    "interface internal is lock object operator out override params partial readonly record ref sealed set string var " +
                    "where yield",
            )
        private val cpp =
            CodeRules(
                "$C_LIKE auto concept constexpr explicit friend inline mutable noexcept nullptr operator override static_cast " +
                    "template typename define include ifdef ifndef endif pragma",
            )
        private val go =
            CodeRules(
                "any bool break byte case chan const continue default defer else error fallthrough false float32 float64 for func go " +
                    "goto if import int int32 int64 interface map nil package range return rune select string struct switch true " +
                    "type uint var",
                quotes = listOf("\"", "'", "`"),
            )
        private val rust =
            CodeRules(
                "as async await bool break char const continue crate dyn else enum extern f32 f64 false fn for i32 i64 if impl in let " +
                    "loop match mod move mut pub ref return self Self static str struct super trait true type u32 u64 u8 unsafe use " +
                    "usize where while",
                // A single quote starts a lifetime as often as a letter.
                quotes = listOf("\""),
            )
        private val php =
            CodeRules(
                "abstract and array as break case catch class const continue default do echo else elseif extends false final finally fn " +
                    "for foreach function global if implements include instanceof interface namespace new null or private protected " +
                    "public readonly require return static switch this throw trait true try use while",
                lineComments = listOf("//", "#"),
                wordStarts = "$",
            )
        private val ruby =
            CodeRules(
                "alias and begin break case class def defined do else elsif end ensure false for if in module next nil not or redo " +
                    "require rescue retry return self super then true undef unless until when while yield",
                lineComments = hash,
                blockComment = null,
                wordStarts = "@:",
            )
        private val sql =
            CodeRules(
                "add all alter and as asc between by case create cross delete desc distinct drop else end exists false from full group " +
                    "having in index inner insert into is join key left like limit not null offset on or order outer primary references " +
                    "returning right select set table then true union unique update values view when where with",
                lineComments = listOf("--"),
                ignoresCase = true,
                typesAreUpperCase = false,
            )
        private val json =
            CodeRules(
                "true false null",
                lineComments = emptyList(),
                blockComment = null,
                quotes = listOf("\""),
                typesAreUpperCase = false,
                namesBeforeColon = true,
            )
        private val shell =
            CodeRules(
                "case do done elif else esac export fi for function if in local return then until while cd echo exit set source sudo",
                lineComments = hash,
                blockComment = null,
                typesAreUpperCase = false,
                wordStarts = "$",
                wordParts = "-",
            )
        private val lua =
            CodeRules(
                "and break do else elseif end false for function goto if in local nil not or repeat return then true until while",
                lineComments = listOf("--"),
                blockComment = "--[[" to "]]",
            )
        private val plain = CodeRules("", emptyList(), null, emptyList(), typesAreUpperCase = false)

        fun of(language: CodeLanguage): CodeRules = when (language) {
            CodeLanguage.JavaScript -> javaScript
            CodeLanguage.TypeScript -> typeScript
            CodeLanguage.Css -> css
            CodeLanguage.Python -> python
            CodeLanguage.Kotlin -> kotlin
            CodeLanguage.Swift -> swift
            CodeLanguage.Java -> java
            CodeLanguage.CSharp -> cSharp
            CodeLanguage.Cpp -> cpp
            CodeLanguage.Go -> go
            CodeLanguage.Rust -> rust
            CodeLanguage.Php -> php
            CodeLanguage.Ruby -> ruby
            CodeLanguage.Sql -> sql
            CodeLanguage.Json -> json
            CodeLanguage.Shell -> shell
            CodeLanguage.Lua -> lua
            CodeLanguage.Plain, CodeLanguage.Html -> plain
        }
    }
}
