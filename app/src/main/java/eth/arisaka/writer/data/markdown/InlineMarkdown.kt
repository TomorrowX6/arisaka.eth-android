package eth.arisaka.writer.data.markdown

import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.HardLineBreak
import org.commonmark.node.HtmlInline
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.parser.Parser

/** Converts between inline Markdown (the content of one paragraph, heading or list item) and [StyledText]. */
object InlineMarkdown {
    private val parser = Parser.builder().extensions(listOf(StrikethroughExtension.create())).build()

    // Syntax the site renders through remark plugins that CommonMark does not know about. Editing such text
    // as plain text would escape it, so these blocks stay Markdown blocks.
    private val unsupportedSource = listOf(
        Regex("""(?<!\\)\$"""), // remark-math
        Regex("""\[\^"""), // footnotes
        Regex("""(?<![\w\\]):[A-Za-z][\w-]*[\[{]"""), // remark-directive text directives
    )
    private val htmlTag = Regex("""^<(/?)(strong|b|em|i|del|s|code)>$""", RegexOption.IGNORE_CASE)
    private val entity = Regex("""&#?\w+;""")

    fun hasUnsupportedSyntax(source: String): Boolean = unsupportedSource.any { it.containsMatchIn(source) }

    /** Parses inline Markdown. Returns null when it holds anything [StyledText] cannot represent. */
    fun parse(source: String): StyledText? {
        if (hasUnsupportedSyntax(source)) return null
        if (source.isBlank()) return StyledText()
        val document = parser.parse(source)
        val paragraph = document.firstChild as? Paragraph ?: return null
        if (paragraph.next != null) return null
        return fromInlines(paragraph.firstChild)
    }

    /** Reads a run of inline nodes produced by the block parser. */
    fun fromInlines(first: Node?): StyledText? {
        val builder = Builder()
        var node = first
        while (node != null) {
            if (!builder.walk(node)) return null
            node = node.next
        }
        if (builder.htmlOpen.isNotEmpty()) return null
        return StyledText(builder.text.toString(), builder.marks).normalized()
    }

    private class Builder {
        val text = StringBuilder()
        val marks = mutableListOf<Mark>()
        val htmlOpen = ArrayDeque<Pair<MarkType, Int>>()

        fun walk(node: Node): Boolean {
            when (node) {
                is Text -> text.append(node.literal)
                is Code -> styled(MarkType.Code) { text.append(node.literal); true }
                is Emphasis -> return styled(MarkType.Italic) { children(node) }
                is StrongEmphasis -> return styled(MarkType.Bold) { children(node) }
                is Strikethrough -> return styled(MarkType.Strike) { children(node) }
                is Link -> {
                    if (node.title != null) return false
                    val start = text.length
                    if (!children(node)) return false
                    if (text.length > start) marks += Mark(MarkType.Link, start, text.length, node.destination)
                }
                is SoftLineBreak -> text.append(' ')
                is HardLineBreak -> text.append('\n')
                is HtmlInline -> return htmlTag(node.literal)
                else -> return false
            }
            return true
        }

        private fun children(parent: Node): Boolean {
            var child = parent.firstChild
            while (child != null) {
                if (!walk(child)) return false
                child = child.next
            }
            return true
        }

        private inline fun styled(type: MarkType, content: () -> Boolean): Boolean {
            val start = text.length
            if (!content()) return false
            if (text.length > start) marks += Mark(type, start, text.length)
            return true
        }

        private fun htmlTag(literal: String): Boolean {
            val match = htmlTag.matchEntire(literal.trim()) ?: return false
            val type = when (match.groupValues[2].lowercase()) {
                "strong", "b" -> MarkType.Bold
                "em", "i" -> MarkType.Italic
                "del", "s" -> MarkType.Strike
                else -> MarkType.Code
            }
            if (match.groupValues[1].isEmpty()) {
                htmlOpen.addLast(type to text.length)
                return true
            }
            val open = htmlOpen.removeLastOrNull() ?: return false
            if (open.first != type) return false
            if (text.length > open.second) marks += Mark(type, open.second, text.length)
            return true
        }
    }

    /**
     * Writes [styled] as inline Markdown. Emphasis delimiters that CommonMark would not recognise next to
     * CJK punctuation fall back to HTML tags, so the rendered result always matches the editor.
     */
    fun serialize(styled: StyledText): String {
        val prepared = prepare(styled)
        val markdown = render(prepared, html = false)
        if (parse(markdown) == prepared) return markdown
        return render(prepared, html = true)
    }

    /**
     * The form [serialize] writes: no blanks at the start or end of a line (Markdown drops them), styles
     * trimmed off surrounding spaces and kept out of code spans.
     */
    fun prepare(styled: StyledText): StyledText {
        val normalized = stripLineBlanks(styled.normalized())
        val text = normalized.text
        val codes = normalized.marks.filter { it.type == MarkType.Code }.flatMap { splitAtNewlines(it, text) }
        val others = normalized.marks.filter { it.type != MarkType.Code }.mapNotNull { mark ->
            var start = mark.start
            var end = mark.end
            codes.firstOrNull { start > it.start && start < it.end }?.let { start = it.start }
            codes.firstOrNull { end > it.start && end < it.end }?.let { end = it.end }
            if (mark.type != MarkType.Link) {
                while (start < end && text[start].isWhitespace()) start++
                while (end > start && text[end - 1].isWhitespace()) end--
            }
            if (start < end) mark.copy(start = start, end = end) else null
        }
        return StyledText(text, codes + others).normalized()
    }

    private fun stripLineBlanks(styled: StyledText): StyledText {
        val text = styled.text
        val keep = BooleanArray(text.length) { true }
        var lineStart = 0
        while (lineStart <= text.length) {
            val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
            var first = lineStart
            while (first < lineEnd && text[first].isBlankChar()) keep[first++] = false
            var last = lineEnd - 1
            while (last >= first && text[last].isBlankChar()) keep[last--] = false
            lineStart = lineEnd + 1
        }
        if (keep.all { it }) return styled
        val newIndex = IntArray(text.length + 1)
        val kept = StringBuilder()
        for (index in text.indices) {
            newIndex[index] = kept.length
            if (keep[index]) kept.append(text[index])
        }
        newIndex[text.length] = kept.length
        return StyledText(
            kept.toString(),
            styled.marks.map { it.copy(start = newIndex[it.start], end = newIndex[it.end]) },
        ).normalized()
    }

    private fun Char.isBlankChar() = this == ' ' || this == '\t'

    private fun splitAtNewlines(mark: Mark, text: String): List<Mark> {
        val pieces = mutableListOf<Mark>()
        var start = mark.start
        for (index in mark.start until mark.end) {
            if (text[index] == '\n') {
                if (index > start) pieces += mark.copy(start = start, end = index)
                start = index + 1
            }
        }
        if (mark.end > start) pieces += mark.copy(start = start, end = mark.end)
        return pieces
    }

    private val openOrder = listOf(MarkType.Link, MarkType.Bold, MarkType.Italic, MarkType.Strike, MarkType.Code)

    private fun render(styled: StyledText, html: Boolean): String {
        val text = styled.text
        val out = StringBuilder()
        val boundaries = sortedSetOf(0, text.length)
        styled.marks.forEach { boundaries += it.start; boundaries += it.end }
        val stack = mutableListOf<Mark>()

        fun open(mark: Mark) {
            out.append(
                when (mark.type) {
                    MarkType.Link -> "["
                    MarkType.Bold -> if (html) "<strong>" else "**"
                    MarkType.Italic -> if (html) "<em>" else "*"
                    MarkType.Strike -> if (html) "<del>" else "~~"
                    MarkType.Code -> ""
                },
            )
            stack += mark
        }

        fun close(mark: Mark) {
            out.append(
                when (mark.type) {
                    MarkType.Link -> "](${destination(mark.url.orEmpty())})"
                    MarkType.Bold -> if (html) "</strong>" else "**"
                    MarkType.Italic -> if (html) "</em>" else "*"
                    MarkType.Strike -> if (html) "</del>" else "~~"
                    MarkType.Code -> ""
                },
            )
        }

        val points = boundaries.toList()
        for (i in 0 until points.size - 1) {
            val from = points[i]
            val to = points[i + 1]
            val active = styled.marks.filter { it.start <= from && it.end > from }
            if (stack.any { it !in active }) {
                val reopen = mutableListOf<Mark>()
                while (stack.any { it !in active }) {
                    val top = stack.removeAt(stack.lastIndex)
                    close(top)
                    if (top in active) reopen.add(0, top)
                }
                reopen.forEach(::open)
            }
            openOrder.forEach { type ->
                active.filter { it.type == type && it !in stack }.forEach(::open)
            }
            val segment = text.substring(from, to)
            if (active.any { it.type == MarkType.Code }) {
                out.append(codeSpan(segment))
            } else {
                appendEscaped(out, text, from, to)
            }
        }
        while (stack.isNotEmpty()) close(stack.removeAt(stack.lastIndex))
        return out.toString()
    }

    private fun codeSpan(content: String): String {
        val longestRun = Regex("`+").findAll(content).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(longestRun + 1)
        val pad = content.startsWith('`') || content.endsWith('`') ||
            (content.length >= 2 && content.startsWith(' ') && content.endsWith(' ') && content.isNotBlank())
        return if (pad) "$fence $content $fence" else "$fence$content$fence"
    }

    /** A link or image destination that renders back to exactly [url]. */
    fun destination(url: String): String {
        if (url.any { it == ' ' || it == '<' || it == '>' || it.isISOControl() }) {
            return "<" + url.replace("\\", "\\\\").replace("<", "\\<").replace(">", "\\>") + ">"
        }
        return url.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
    }

    private fun appendEscaped(out: StringBuilder, text: String, from: Int, to: Int) {
        var index = from
        while (index < to) {
            val char = text[index]
            val lineStart = index == 0 || text[index - 1] == '\n'
            if (char == '\n') {
                // A backslash before the newline is a hard line break; trailing spaces do not survive editors.
                out.append("\\\n")
                index++
                continue
            }
            val previous = text.getOrNull(index - 1)
            val next = text.getOrNull(index + 1)
            val escape = when (char) {
                '\\', '`', '*', '[', ']', '<', '~', '$', '|' -> true
                '_' -> !(previous?.isLetterOrDigit() == true && next?.isLetterOrDigit() == true)
                '&' -> entity.find(text, index)?.range?.first == index
                ':' -> lineStart || next?.let { it in 'A'..'Z' || it in 'a'..'z' } == true
                '#', '>', '+', '-', '=' -> lineStart
                '.', ')' -> lineStart(text, index).let { start -> index > start && (start until index).all { text[it].isDigit() } }
                else -> false
            }
            if (escape) out.append('\\')
            out.append(char)
            index++
        }
    }

    /** The index where the line holding [index] starts, ignoring its leading blanks. */
    private fun lineStart(text: String, index: Int): Int {
        var start = index
        while (start > 0 && text[start - 1] != '\n') start--
        while (start < index && (text[start] == ' ' || text[start] == '\t')) start++
        return start
    }
}
