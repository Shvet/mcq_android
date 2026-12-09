package com.onegoal.mcq.ui.components

/**
 * A small Markdown reader for AI answers: headings, paragraphs, bulleted and numbered lists, code
 * blocks, quotes, rules and images on their own line, plus inline bold, italic, strike, code and
 * links. It has no Android or Compose types, so it can be unit tested; [MarkdownText] draws it.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: MdInline) : MdBlock
    data class Paragraph(val text: MdInline) : MdBlock
    data class ListItem(val marker: String, val ordered: Boolean, val depth: Int, val text: MdInline) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Quote(val text: MdInline) : MdBlock
    data class Image(val alt: String, val url: String) : MdBlock
    data object Rule : MdBlock
}

/** Plain text plus the ranges that are styled. */
data class MdInline(val text: String, val spans: List<MdSpan> = emptyList())

data class MdSpan(val start: Int, val end: Int, val style: MdStyle, val url: String? = null)

enum class MdStyle { Bold, Italic, Strike, Code, Link }

object MarkdownParser {
    private val heading = Regex("""^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$""")
    private val bullet = Regex("""^(\s*)[-*+•]\s+(.*)$""")
    private val ordered = Regex("""^(\s*)(\d{1,3})[.)]\s+(.*)$""")
    private val rule = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val fence = Regex("""^\s*(```|~~~)""")
    private val quote = Regex("""^\s{0,3}>\s?(.*)$""")
    private val image = Regex("""^\s*!\[([^\]]*)]\((\S+?)(?:\s+"[^"]*")?\)\s*$""")

    fun parse(markdown: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val paragraph = mutableListOf<String>()
        val quoteLines = mutableListOf<String>()
        // The list item being read; plain lines right after it continue it.
        var item: Triple<String, Boolean, Int>? = null
        val itemLines = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) blocks += MdBlock.Paragraph(parseInline(paragraph.joinToString("\n")))
            paragraph.clear()
        }
        fun flushQuote() {
            if (quoteLines.isNotEmpty()) blocks += MdBlock.Quote(parseInline(quoteLines.joinToString("\n")))
            quoteLines.clear()
        }
        fun flushItem() {
            item?.let { (marker, isOrdered, depth) ->
                blocks += MdBlock.ListItem(marker, isOrdered, depth, parseInline(itemLines.joinToString("\n")))
            }
            item = null
            itemLines.clear()
        }
        fun flushAll() {
            flushParagraph()
            flushQuote()
            flushItem()
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fenceMatch = fence.find(line)
            when {
                fenceMatch != null -> {
                    flushAll()
                    val closer = fenceMatch.groupValues[1]
                    val code = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith(closer)) {
                        code += lines[i]
                        i++
                    }
                    blocks += MdBlock.Code(code.joinToString("\n").trimEnd())
                }
                line.isBlank() -> flushAll()
                rule.matches(line) -> {
                    flushAll()
                    blocks += MdBlock.Rule
                }
                heading.matches(line) -> {
                    flushAll()
                    val m = heading.find(line)!!
                    blocks += MdBlock.Heading(m.groupValues[1].length, parseInline(m.groupValues[2]))
                }
                image.matches(line) -> {
                    flushAll()
                    val m = image.find(line)!!
                    blocks += MdBlock.Image(m.groupValues[1], m.groupValues[2])
                }
                quote.matches(line) -> {
                    flushParagraph()
                    flushItem()
                    quoteLines += quote.find(line)!!.groupValues[1]
                }
                bullet.matches(line) -> {
                    flushAll()
                    val m = bullet.find(line)!!
                    item = Triple("•", false, depth(m.groupValues[1]))
                    itemLines += m.groupValues[2]
                }
                ordered.matches(line) -> {
                    flushAll()
                    val m = ordered.find(line)!!
                    item = Triple("${m.groupValues[2]}.", true, depth(m.groupValues[1]))
                    itemLines += m.groupValues[3]
                }
                item != null -> itemLines += line.trim()
                quoteLines.isNotEmpty() -> quoteLines += line.trim()
                else -> paragraph += line.trim()
            }
            i++
        }
        flushAll()
        return blocks
    }

    private fun depth(indent: String): Int {
        val width = indent.fold(0) { sum, c -> sum + if (c == '\t') 4 else 1 }
        return (width / 2).coerceAtMost(4)
    }

    private const val ESCAPABLE = "\\`*_{}[]()#+-.!~>|"

    fun parseInline(source: String): MdInline {
        val out = StringBuilder()
        val spans = mutableListOf<MdSpan>()

        fun isWordChar(c: Char?) = c != null && c.isLetterOrDigit()

        fun run(s: String) {
            var i = 0
            while (i < s.length) {
                val c = s[i]

                // Wraps s[i + n until close] in [styles] and moves past the closing marker.
                fun wrap(n: Int, close: Int, vararg styles: MdStyle) {
                    val start = out.length
                    run(s.substring(i + n, close))
                    styles.forEach { spans += MdSpan(start, out.length, it) }
                    i = close + n
                }

                // Index of the closing [marker] for an opener at i, or -1.
                fun closing(marker: String): Int {
                    val n = marker.length
                    if (i + n >= s.length || s[i + n].isWhitespace()) return -1
                    var from = i + n + 1
                    while (true) {
                        val at = s.indexOf(marker, from)
                        if (at < 0) return -1
                        val before = s[at - 1]
                        val after = s.getOrNull(at + n)
                        val okFlank = !before.isWhitespace()
                        // "*" must not be part of "**", and "_" must end a word.
                        val okSingle = n != 1 || (after != marker[0] && before != marker[0])
                        val okUnderscore = marker[0] != '_' || !isWordChar(after)
                        if (okFlank && okSingle && okUnderscore) return at
                        from = at + 1
                    }
                }

                when {
                    c == '\\' && i + 1 < s.length && s[i + 1] in ESCAPABLE -> {
                        out.append(s[i + 1])
                        i += 2
                    }
                    c == '`' -> {
                        val end = s.indexOf('`', i + 1)
                        if (end > i + 1) {
                            val start = out.length
                            out.append(s, i + 1, end)
                            spans += MdSpan(start, out.length, MdStyle.Code)
                            i = end + 1
                        } else {
                            out.append(c)
                            i++
                        }
                    }
                    s.startsWith("***", i) && closing("***") > 0 -> wrap(3, closing("***"), MdStyle.Bold, MdStyle.Italic)
                    (s.startsWith("**", i) || s.startsWith("__", i)) &&
                        !(c == '_' && isWordChar(s.getOrNull(i - 1))) &&
                        closing(s.substring(i, i + 2)) > 0 -> wrap(2, closing(s.substring(i, i + 2)), MdStyle.Bold)
                    s.startsWith("~~", i) && closing("~~") > 0 -> wrap(2, closing("~~"), MdStyle.Strike)
                    (c == '*' || c == '_') && !s.startsWith("$c$c", i) &&
                        !(c == '_' && isWordChar(s.getOrNull(i - 1))) &&
                        closing(c.toString()) > 0 -> wrap(1, closing(c.toString()), MdStyle.Italic)
                    c == '[' || (c == '!' && s.startsWith("![", i)) -> {
                        val open = if (c == '!') i + 1 else i
                        val link = link(s, open)
                        if (link == null) {
                            out.append(c)
                            i++
                        } else {
                            val (label, url, end) = link
                            val start = out.length
                            run(label.ifEmpty { url })
                            spans += MdSpan(start, out.length, MdStyle.Link, url)
                            i = end
                        }
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
            }
        }

        run(source)
        return MdInline(out.toString(), spans.filter { it.end > it.start })
    }

    /** "[label](url)" starting at [open]: label, url and the index after ")". Only web links count. */
    private fun link(s: String, open: Int): Triple<String, String, Int>? {
        var depth = 0
        var close = -1
        for (j in open until s.length) {
            when (s[j]) {
                '[' -> depth++
                ']' -> if (--depth == 0) { close = j; break }
            }
        }
        if (close < 0 || s.getOrNull(close + 1) != '(') return null
        val end = s.indexOf(')', close + 2)
        if (end < 0) return null
        val url = s.substring(close + 2, end).trim().substringBefore(' ')
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return Triple(s.substring(open + 1, close), url, end + 1)
    }
}
