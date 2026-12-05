package app.gitsync.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/** A small line-based highlighter: comments, strings, numbers, keywords and markup tags. */
enum class Lang { C, HASH, XML, PLAIN }

fun langOf(path: String): Lang = when (path.substringAfterLast('.', "").lowercase()) {
    "ts", "tsx", "js", "jsx", "mjs", "cjs", "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc", "cs", "go", "rs",
    "swift", "dart", "php", "css", "scss", "json", "json5", "gradle" -> Lang.C
    "py", "sh", "bash", "yml", "yaml", "toml", "properties", "rb", "conf", "env", "gitignore" -> Lang.HASH
    "xml", "html", "htm", "svg", "vue", "svelte" -> Lang.XML
    else -> Lang.PLAIN
}

private val KEYWORDS = setOf(
    "abstract", "and", "as", "async", "await", "break", "case", "catch", "class", "const", "continue", "crate", "data",
    "def", "default", "defer", "del", "do", "elif", "else", "enum", "except", "export", "extends", "false", "False",
    "final", "finally", "fn", "for", "from", "fun", "func", "function", "go", "if", "impl", "implements", "import", "in",
    "interface", "internal", "is", "lambda", "let", "match", "mod", "mut", "new", "nil", "None", "not", "null", "object",
    "of", "or", "override", "package", "pass", "private", "protected", "pub", "public", "raise", "return", "sealed",
    "self", "static", "struct", "super", "suspend", "switch", "this", "throw", "trait", "true", "True", "try", "type",
    "typeof", "undefined", "use", "val", "var", "void", "when", "where", "while", "with", "yield",
)

// carried from one line to the next
private const val CODE = 0
private const val BLOCK_COMMENT = 1
private const val XML_COMMENT = 2
private const val TEMPLATE = 3
private const val TRIPLE = 4
private const val IN_TAG = 5

class SyntaxColors(dark: Boolean) {
    val comment = SpanStyle(color = if (dark) Color(0xFF8B8B93) else Color(0xFF6E6E78))
    val string = SpanStyle(color = if (dark) Color(0xFF9DD39A) else Color(0xFF1A7F37))
    val number = SpanStyle(color = if (dark) Color(0xFFF0A868) else Color(0xFF9A5200))
    val keyword = SpanStyle(color = if (dark) Color(0xFFC39BF0) else Color(0xFF7B2FBF))
    val tag = SpanStyle(color = if (dark) Color(0xFF6CB6F5) else Color(0xFF0B63B0))

    fun kind(s: SpanStyle) = when (s) {
        comment -> Token.COMMENT
        string -> Token.STRING
        number -> Token.NUMBER
        keyword -> Token.KEYWORD
        else -> Token.TAG
    }

    fun color(t: Token) = when (t) {
        Token.COMMENT -> comment
        Token.STRING -> string
        Token.NUMBER -> number
        Token.KEYWORD -> keyword
        Token.TAG -> tag
    }.color
}

private fun AnnotatedString.Builder.line(s: String, lang: Lang, start: Int, c: SyntaxColors): Int {
    val offset = length
    append(s)
    if (lang == Lang.PLAIN) return CODE
    var state = start
    var i = 0
    fun mark(style: SpanStyle, from: Int, to: Int) = addStyle(style, offset + from, offset + to)

    /** Colours up to and including [end]; returns false if it isn't on this line. */
    fun until(end: String, from: Int, style: SpanStyle, searchFrom: Int = from): Boolean {
        val j = s.indexOf(end, searchFrom)
        i = if (j < 0) s.length else j + end.length
        mark(style, from, i)
        return j >= 0
    }

    fun quoted(q: Char) {
        var j = i + 1
        while (j < s.length && s[j] != q) j += if (s[j] == '\\') 2 else 1
        val end = minOf(j + 1, s.length)
        mark(c.string, i, end)
        i = end
    }

    while (i < s.length) {
        val ch = s[i]
        when {
            state == BLOCK_COMMENT -> if (until("*/", i, c.comment)) state = CODE
            state == XML_COMMENT -> if (until("-->", i, c.comment)) state = CODE
            state == TEMPLATE -> if (until("`", i, c.string)) state = CODE
            state == TRIPLE -> if (until("\"\"\"", i, c.string)) state = CODE
            lang == Lang.XML -> when {
                s.startsWith("<!--", i) -> if (!until("-->", i, c.comment, i + 4)) state = XML_COMMENT
                ch == '<' -> {
                    var j = i + 1
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] in "/!?:-_.")) j++
                    mark(c.tag, i, j); i = j; state = IN_TAG
                }
                state == IN_TAG && ch == '>' -> { mark(c.tag, i, i + 1); i++; state = CODE }
                state == IN_TAG && (ch == '"' || ch == '\'') -> quoted(ch)
                else -> i++
            }
            lang == Lang.C && s.startsWith("//", i) -> { mark(c.comment, i, s.length); i = s.length }
            lang == Lang.C && s.startsWith("/*", i) -> if (!until("*/", i, c.comment, i + 2)) state = BLOCK_COMMENT
            lang == Lang.HASH && ch == '#' && (i == 0 || s[i - 1].isWhitespace()) -> { mark(c.comment, i, s.length); i = s.length }
            s.startsWith("\"\"\"", i) -> if (!until("\"\"\"", i, c.string, i + 3)) state = TRIPLE
            ch == '`' && lang == Lang.C -> if (!until("`", i, c.string, i + 1)) state = TEMPLATE
            ch == '"' -> quoted(ch)
            // a lone apostrophe (Rust lifetimes, prose) is not the start of a string
            ch == '\'' && s.indexOf('\'', i + 1) > 0 && (i == 0 || !s[i - 1].isLetterOrDigit()) -> quoted(ch)
            ch.isDigit() -> {
                var j = i + 1
                while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '.' || s[j] == '_')) j++
                mark(c.number, i, j); i = j
            }
            ch.isLetter() || ch == '_' -> {
                var j = i + 1
                while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) j++
                if (s.substring(i, j) in KEYWORDS) mark(c.keyword, i, j)
                i = j
            }
            else -> i++
        }
    }
    return state
}

/** One styled string per line, for the read-only view. */
fun highlightLines(lines: List<String>, lang: Lang, colors: SyntaxColors): List<AnnotatedString> {
    var state = CODE
    return lines.map { l -> buildAnnotatedString { state = line(l, lang, state, colors) } }
}

/** The whole text as one string with identical length, for the editor. */
enum class Token { COMMENT, STRING, NUMBER, KEYWORD, TAG }

/**
 * Walks [text] line by line and reports tokens that overlap [from] until [to] as absolute offsets,
 * so the editor can colour only what is on screen while keeping multi-line state correct.
 */
fun scanRange(text: String, lang: Lang, colors: SyntaxColors, from: Int, to: Int, emit: (Token, Int, Int) -> Unit) {
    var state = CODE
    var start = 0
    while (start <= text.length && start < to) {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val styled = buildAnnotatedString { state = line(text.substring(start, end), lang, state, colors) }
        if (end >= from) styled.spanStyles.forEach { r -> emit(colors.kind(r.item), start + r.start, start + r.end) }
        start = end + 1
    }
}

fun highlightText(text: String, lang: Lang, colors: SyntaxColors): AnnotatedString = buildAnnotatedString {
    var state = CODE
    text.split('\n').forEachIndexed { i, l ->
        if (i > 0) append('\n')
        state = line(l, lang, state, colors)
    }
}
