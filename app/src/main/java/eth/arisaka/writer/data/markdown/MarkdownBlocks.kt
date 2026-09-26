package eth.arisaka.writer.data.markdown

import java.util.concurrent.atomic.AtomicLong
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.Heading
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

enum class TextKind { Paragraph, Heading, Bullet, Numbered, Todo, Quote, Callout }

enum class CalloutSyntax { Alert, Directive }

/** The list marker as written in the source, reused when the item is rewritten. */
data class ListMarker(val indentText: String, val marker: String)

/** Where a block sat when the document was loaded, so an untouched neighbourhood keeps its exact spacing. */
data class Origin(val separator: String, val previousId: Long?, val previousShape: String?, val shape: String)

/**
 * One Notion-style block. [raw] is the block's exact source text while it is unchanged; every edit drops
 * it, and only then is the block written from its fields.
 */
sealed interface Block {
    val id: Long
    val raw: String?
    val origin: Origin?
    val shape: String
}

data class TextBlock(
    override val id: Long,
    val kind: TextKind,
    val text: StyledText = StyledText(),
    val level: Int = 1,
    val indent: Int = 0,
    val checked: Boolean = false,
    val callout: String = "note",
    val calloutSyntax: CalloutSyntax = CalloutSyntax.Alert,
    val listMarker: ListMarker? = null,
    /** The start number of the numbered list this item opened in the source. */
    val start: Int? = null,
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String
        get() = when (kind) {
            TextKind.Paragraph -> "p"
            TextKind.Heading -> "h$level"
            TextKind.Bullet -> "ul"
            TextKind.Numbered -> "ol"
            TextKind.Todo -> "todo"
            TextKind.Quote -> "quote"
            TextKind.Callout -> "callout"
        }
    val isListItem: Boolean get() = kind == TextKind.Bullet || kind == TextKind.Numbered || kind == TextKind.Todo
}

data class CodeBlock(
    override val id: Long,
    val info: String = "",
    val code: String = "",
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String get() = "code"
    val language: String get() = info.substringBefore(' ').trim()
}

/** An image on its own line. [url] is blank while the picked file is still uploading. */
data class ImageBlock(
    override val id: Long,
    val url: String,
    val alt: String = "",
    val title: String? = null,
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String get() = "img"
}

data class DividerBlock(
    override val id: Long,
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String get() = "hr"
}

data class MathBlock(
    override val id: Long,
    val tex: String = "",
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String get() = "math"
}

/** Markdown the block editor does not model (tables, HTML, directives, …), edited as source. */
data class MarkdownBlock(
    override val id: Long,
    val markdown: String,
    val indent: Int = 0,
    val listMarker: ListMarker? = null,
    override val raw: String? = null,
    override val origin: Origin? = null,
) : Block {
    override val shape: String get() = if (listMarker != null) "li-md" else "md"
}

val Block.isListItem: Boolean
    get() = (this is TextBlock && isListItem) || (this is MarkdownBlock && listMarker != null)

data class MarkdownDocument(val blocks: List<Block>, val leading: String = "", val trailing: String = "\n")

object BlockIds {
    private val next = AtomicLong(1)
    fun next(): Long = next.getAndIncrement()
}

object MarkdownBlocks {
    val calloutTypes = listOf("note", "tip", "important", "warning", "caution")

    private val parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .includeSourceSpans(IncludeSourceSpans.BLOCKS)
        .build()

    private val imageLine = Regex("""^\s{0,3}!\[((?:\\.|[^\\\]])*)]\(\s*(<[^>]*>|[^\s()]+(?:\([^\s()]*\)[^\s()]*)*)(?:\s+"((?:\\.|[^"\\])*)")?\s*\)\s*$""")
    private val listMarkerPattern = Regex("""^(\s*)([-+*]|\d{1,9}[.)])(?=\s|$)""")
    private val containerOpen = Regex("""^\s{0,3}(:{3,})\s*([A-Za-z][\w-]*)?(.*)$""")
    private val containerClose = Regex("""^\s{0,3}:{3,}\s*$""")
    private val alertMarker = Regex("""^\[!([A-Za-z]+)]\s*$""")
    private val quotePrefix = Regex("""^\s{0,3}>\s?""")

    fun parse(markdown: String): MarkdownDocument {
        if (markdown.isBlank()) return MarkdownDocument(emptyList(), leading = "", trailing = markdown)
        val lines = Lines(markdown)
        val units = parser.parse(markdown).children().mapNotNull { node ->
            val spans = node.sourceSpans
            if (spans.isEmpty()) null else TopBlock(node, spans.first().lineIndex, spans.last().lineIndex)
        }
        val placed = mutableListOf<Placed>()
        var index = 0
        while (index < units.size) {
            val unit = units[index]
            val firstLine = lines.text(unit.first).trimStart()
            val merged = when {
                unit.node is Paragraph && containerOpen.find(firstLine)?.groupValues?.get(2)?.isNotEmpty() == true ->
                    directiveRange(units, index, lines)
                unit.node is Paragraph && firstLine.startsWith("$$") -> mathRange(units, index, lines)
                else -> null
            }
            if (merged != null) {
                val (last, lastUnit) = merged
                placed += Placed(multiLineBlock(lines, unit.first, last), unit.first, last)
                index = lastUnit + 1
                continue
            }
            placed += blocksFor(unit, lines)
            index++
        }
        return withOrigins(placed, lines, markdown)
    }

    fun serialize(document: MarkdownDocument): String {
        val out = StringBuilder(document.leading)
        val context = ListContext()
        val numbers = numbering(document.blocks)
        val firsts = firstNumberedItems(document.blocks)
        var previous: Block? = null
        for (block in document.blocks) {
            if (block.raw == null && isEmpty(block)) continue
            // The first item's number starts a Markdown list; once reordering puts another item first, its
            // source number no longer matches the list, so it is written out again.
            val renumber = block.id in firsts && block is TextBlock && block.raw != null &&
                block.listMarker?.marker?.dropLast(1)?.toIntOrNull() != numbers[block.id]
            val text = block.raw.takeUnless { renumber } ?: render(block, context, numbers[block.id])
            context.record(block)
            if (previous != null) out.append(separator(previous, block))
            out.append(text)
            previous = block
        }
        out.append(document.trailing)
        return out.toString()
    }

    /** Display numbers for numbered list items: consecutive items at one depth count up from the first. */
    fun numbering(blocks: List<Block>): Map<Long, Int> {
        val numbers = mutableMapOf<Long, Int>()
        val counters = mutableListOf<Int?>()
        for (block in blocks) {
            if (!block.isListItem) {
                counters.clear()
                continue
            }
            val depth = (block as? TextBlock)?.indent ?: (block as MarkdownBlock).indent
            while (counters.size > depth + 1) counters.removeAt(counters.lastIndex)
            while (counters.size < depth + 1) counters.add(null)
            if (block is TextBlock && block.kind == TextKind.Numbered) {
                val current = counters[depth]
                val number = current?.plus(1) ?: block.start ?: 1
                counters[depth] = number
                numbers[block.id] = number
            } else {
                counters[depth] = null
            }
        }
        return numbers
    }

    private fun firstNumberedItems(blocks: List<Block>): Set<Long> {
        val firsts = mutableSetOf<Long>()
        val previousAtDepth = mutableListOf<Boolean>()
        for (block in blocks) {
            if (!block.isListItem) {
                previousAtDepth.clear()
                continue
            }
            val depth = (block as? TextBlock)?.indent ?: (block as MarkdownBlock).indent
            while (previousAtDepth.size > depth + 1) previousAtDepth.removeAt(previousAtDepth.lastIndex)
            while (previousAtDepth.size < depth + 1) previousAtDepth.add(false)
            val numbered = block is TextBlock && block.kind == TextKind.Numbered
            if (numbered && !previousAtDepth[depth]) firsts += block.id
            previousAtDepth[depth] = numbered
        }
        return firsts
    }

    // Blocks the author left empty are not written: an empty quote or callout would come back as a
    // stray `>` Markdown block, and an empty heading or list item renders as nothing useful.
    private fun isEmpty(block: Block): Boolean = when (block) {
        is TextBlock -> block.text.text.isBlank()
        is ImageBlock -> block.url.isBlank()
        is MarkdownBlock -> block.markdown.isBlank()
        else -> false
    }

    private fun separator(previous: Block, block: Block): String {
        val origin = block.origin
        if (origin != null && origin.previousId == previous.id && origin.previousShape == previous.shape && origin.shape == block.shape) {
            return origin.separator
        }
        if (!previous.isListItem || !block.isListItem) return "\n\n"
        // Switching between bullets and numbers at one depth starts a new list; a numbered list that does
        // not start at 1 could not interrupt the item above it without the blank line.
        val sameDepth = listDepth(previous) == listDepth(block)
        return if (sameDepth && isOrdered(previous) != isOrdered(block)) "\n\n" else "\n"
    }

    private fun listDepth(block: Block): Int = (block as? TextBlock)?.indent ?: (block as? MarkdownBlock)?.indent ?: 0

    private fun isOrdered(block: Block): Boolean = when (block) {
        is TextBlock -> block.kind == TextKind.Numbered
        is MarkdownBlock -> block.listMarker?.marker?.last()?.let { it == '.' || it == ')' } == true
        else -> false
    }

    private fun render(block: Block, context: ListContext, number: Int?): String = when (block) {
        is TextBlock -> renderText(block, context, number)
        is CodeBlock -> {
            val longest = Regex("`+").findAll(block.code).maxOfOrNull { it.value.length } ?: 0
            val fence = "`".repeat(maxOf(3, longest + 1))
            "$fence${block.info}\n${block.code}\n$fence"
        }
        is ImageBlock -> {
            val alt = block.alt.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
            val url = InlineMarkdown.destination(block.url)
            val title = block.title?.let { " \"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }.orEmpty()
            "![$alt]($url$title)"
        }
        is DividerBlock -> "---"
        is MathBlock -> "$$\n${block.tex.trim('\n')}\n$$"
        is MarkdownBlock -> block.markdown
    }

    private fun renderText(block: TextBlock, context: ListContext, number: Int?): String {
        val content = InlineMarkdown.serialize(block.text)
        return when (block.kind) {
            TextKind.Paragraph -> content
            TextKind.Heading -> "#".repeat(block.level.coerceIn(1, 6)) + " " + InlineMarkdown.serialize(
                block.text.copy(text = block.text.text.replace('\n', ' ')),
            )
            TextKind.Quote -> content.lines().joinToString("\n") { "> $it".trimEnd() }
            TextKind.Callout -> when (block.calloutSyntax) {
                CalloutSyntax.Alert -> "> [!${block.callout.uppercase()}]\n" + content.lines().joinToString("\n") { "> $it".trimEnd() }
                CalloutSyntax.Directive -> ":::${block.callout}\n$content\n:::"
            }
            TextKind.Bullet, TextKind.Numbered, TextKind.Todo -> {
                val indent = context.indentFor(block.indent)
                val marker = listMarkerFor(block, number)
                val column = " ".repeat(indent.length + marker.length + 1)
                val box = when {
                    block.kind != TextKind.Todo -> ""
                    block.checked -> " [x]"
                    else -> " [ ]"
                }
                val lines = content.lines()
                val first = "$indent$marker$box" + if (lines.first().isEmpty()) "" else " " + lines.first()
                (listOf(first) + lines.drop(1).map { column + it }).joinToString("\n")
            }
        }
    }

    private fun listMarkerFor(block: TextBlock, number: Int?): String {
        val source = block.listMarker?.marker
        return if (block.kind == TextKind.Numbered) {
            val delimiter = source?.lastOrNull()?.takeIf { it == '.' || it == ')' } ?: '.'
            "${number ?: 1}$delimiter"
        } else {
            source?.takeIf { it == "-" || it == "*" || it == "+" } ?: "-"
        }
    }

    /** Tracks the content column of the latest list item at each depth, so rewritten items nest correctly. */
    private class ListContext {
        private val columns = mutableListOf<Int>()

        fun indentFor(depth: Int): String {
            if (depth == 0) return ""
            val column = columns.getOrNull(depth - 1) ?: columns.lastOrNull() ?: 0
            return " ".repeat(column)
        }

        fun record(block: Block) {
            val depth = when {
                block is TextBlock && block.isListItem -> block.indent
                block is MarkdownBlock && block.listMarker != null -> block.indent
                else -> {
                    columns.clear()
                    return
                }
            }
            // A rewritten text item uses the default marker; source markers keep their own width.
            val marker = when (block) {
                is TextBlock -> block.listMarker.takeIf { block.raw != null }
                is MarkdownBlock -> block.listMarker
            }
            val column = if (marker != null) {
                marker.indentText.length + marker.marker.length + 1
            } else {
                val text = block as TextBlock
                indentFor(depth).length + listMarkerFor(text, null).length + 1
            }
            while (columns.size > depth) columns.removeAt(columns.lastIndex)
            while (columns.size < depth) columns.add(column)
            columns.add(column)
        }
    }

    private data class TopBlock(val node: Node, val first: Int, val last: Int)

    private data class Placed(val block: Block, val first: Int, val last: Int)

    private class Lines(val source: String) {
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()

        init {
            var start = 0
            var index = 0
            while (index < source.length) {
                val char = source[index]
                if (char == '\n' || char == '\r') {
                    starts += start
                    ends += index
                    index += if (char == '\r' && index + 1 < source.length && source[index + 1] == '\n') 2 else 1
                    start = index
                } else {
                    index++
                }
            }
            starts += start
            ends += source.length
        }

        val count: Int get() = starts.size
        fun text(line: Int): String = source.substring(starts[line], ends[line])
        fun slice(first: Int, last: Int): String = source.substring(starts[first], ends[last])
    }

    private fun Node.children(): List<Node> {
        val result = mutableListOf<Node>()
        var child = firstChild
        while (child != null) {
            result += child
            child = child.next
        }
        return result
    }

    private fun withOrigins(placed: List<Placed>, lines: Lines, source: String): MarkdownDocument {
        if (placed.isEmpty()) return MarkdownDocument(emptyList(), leading = source, trailing = "")
        val blocks = placed.mapIndexed { index, item ->
            val previous = placed.getOrNull(index - 1)
            val separator = if (previous == null) "" else source.substring(lines.ends[previous.last], lines.starts[item.first])
            val origin = Origin(separator, previous?.block?.id, previous?.block?.shape, item.block.shape)
            when (val block = item.block) {
                is TextBlock -> block.copy(origin = origin)
                is CodeBlock -> block.copy(origin = origin)
                is ImageBlock -> block.copy(origin = origin)
                is DividerBlock -> block.copy(origin = origin)
                is MathBlock -> block.copy(origin = origin)
                is MarkdownBlock -> block.copy(origin = origin)
            }
        }
        return MarkdownDocument(
            blocks,
            leading = source.substring(0, lines.starts[placed.first().first]),
            trailing = source.substring(lines.ends[placed.last().last]),
        )
    }

    /** Lines of a `:::name` … `:::` container, which CommonMark reads as ordinary paragraphs. */
    private fun directiveRange(units: List<TopBlock>, start: Int, lines: Lines): Pair<Int, Int>? {
        val fenced = units.filter { it.node is FencedCodeBlock }
        var depth = 1
        for (line in units[start].first + 1 until lines.count) {
            if (fenced.any { line in it.first..it.last }) continue
            val text = lines.text(line)
            when {
                containerClose.matches(text) -> depth--
                containerOpen.matches(text) && containerOpen.find(text)?.groupValues?.get(2)?.isNotEmpty() == true -> depth++
            }
            if (depth == 0) return extendToUnits(units, start, line)
        }
        return null
    }

    private fun mathRange(units: List<TopBlock>, start: Int, lines: Lines): Pair<Int, Int>? {
        val first = units[start].first
        val opening = lines.text(first).trim()
        if (opening.length >= 4 && opening.endsWith("$$")) return extendToUnits(units, start, first)
        for (line in first + 1 until lines.count) {
            if (lines.text(line).trim().endsWith("$$")) return extendToUnits(units, start, line)
        }
        return null
    }

    private fun extendToUnits(units: List<TopBlock>, start: Int, line: Int): Pair<Int, Int> {
        var lastUnit = start
        while (lastUnit + 1 < units.size && units[lastUnit + 1].first <= line) lastUnit++
        return maxOf(line, units[lastUnit].last) to lastUnit
    }

    private fun multiLineBlock(lines: Lines, first: Int, last: Int): Block {
        val raw = lines.slice(first, last)
        val opening = lines.text(first).trim()
        if (opening.startsWith("$$")) {
            val closing = lines.text(last).trim()
            val tex = if (first == last) {
                opening.removePrefix("$$").removeSuffix("$$")
            } else {
                val parts = mutableListOf(opening.removePrefix("$$"))
                parts += (first + 1 until last).map { lines.text(it) }
                parts += closing.removeSuffix("$$")
                if (parts.first().isBlank()) parts.removeAt(0)
                if (parts.isNotEmpty() && parts.last().isBlank()) parts.removeAt(parts.lastIndex)
                parts.joinToString("\n")
            }
            val clean = closing.endsWith("$$") && !closing.removeSuffix("$$").contains("$$")
            return if (clean) MathBlock(BlockIds.next(), tex.trim('\n'), raw = raw) else MarkdownBlock(BlockIds.next(), raw, raw = raw)
        }
        val type = containerOpen.find(opening)?.let { match ->
            match.groupValues[2].lowercase().takeIf { match.groupValues[1] == ":::" && match.groupValues[3].isBlank() }
        }
        if (type != null && type in calloutTypes && last - first >= 2 && containerClose.matches(lines.text(last))) {
            val content = (first + 1 until last).joinToString("\n") { lines.text(it) }
            val text = InlineMarkdown.parse(content)
            if (text != null && content.isNotBlank()) {
                return TextBlock(BlockIds.next(), TextKind.Callout, text, callout = type, calloutSyntax = CalloutSyntax.Directive, raw = raw)
            }
        }
        return MarkdownBlock(BlockIds.next(), raw, raw = raw)
    }

    private fun blocksFor(unit: TopBlock, lines: Lines): List<Placed> {
        val raw = lines.slice(unit.first, unit.last)
        fun single(block: Block) = listOf(Placed(block, unit.first, unit.last))
        fun markdown() = single(MarkdownBlock(BlockIds.next(), raw, raw = raw))
        return when (val node = unit.node) {
            is Heading -> {
                val text = InlineMarkdown.fromInlines(node.firstChild)
                if (text == null || InlineMarkdown.hasUnsupportedSyntax(raw)) markdown()
                else single(TextBlock(BlockIds.next(), TextKind.Heading, text, level = node.level, raw = raw))
            }
            is Paragraph -> paragraphBlocks(unit, lines)
            is BulletList, is OrderedList -> {
                if (!isSimple(node)) markdown() else mutableListOf<Placed>().also { listItems(node, 0, lines, it) }
            }
            is FencedCodeBlock -> {
                if (node.fenceIndent != 0 || node.closingFenceLength == null) markdown()
                else single(CodeBlock(BlockIds.next(), node.info.orEmpty(), node.literal.orEmpty().removeSuffix("\n"), raw = raw))
            }
            is BlockQuote -> quoteBlock(node, unit, lines)?.let(::single) ?: markdown()
            is ThematicBreak -> single(DividerBlock(BlockIds.next(), raw = raw))
            else -> markdown()
        }
    }

    private fun paragraphBlocks(unit: TopBlock, lines: Lines): List<Placed> {
        val firstText = lines.text(unit.first).trimStart()
        if (firstText.startsWith("::") || firstText.startsWith("[^")) {
            return listOf(Placed(MarkdownBlock(BlockIds.next(), lines.slice(unit.first, unit.last), raw = lines.slice(unit.first, unit.last)), unit.first, unit.last))
        }
        val result = mutableListOf<Placed>()
        var runStart = -1
        fun flushRun(end: Int) {
            if (runStart < 0) return
            val raw = lines.slice(runStart, end)
            val text = InlineMarkdown.parse(raw)
            val block = if (text == null) MarkdownBlock(BlockIds.next(), raw, raw = raw) else TextBlock(BlockIds.next(), TextKind.Paragraph, text, raw = raw)
            result += Placed(block, runStart, end)
            runStart = -1
        }
        for (line in unit.first..unit.last) {
            val image = imageLine.matchEntire(lines.text(line))
            if (image != null) {
                flushRun(line - 1)
                val url = image.groupValues[2].removeSurrounding("<", ">")
                val alt = unescape(image.groupValues[1])
                val title = image.groups[3]?.value?.let(::unescape)
                result += Placed(ImageBlock(BlockIds.next(), url, alt, title, raw = lines.text(line)), line, line)
            } else if (runStart < 0) {
                runStart = line
            }
        }
        flushRun(unit.last)
        return result
    }

    private fun unescape(value: String): String = value.replace(Regex("""\\(.)"""), "$1")

    private fun isSimple(list: ListBlock): Boolean = list.children().all { item ->
        if (item !is ListItem) return@all false
        val children = item.children().toMutableList()
        if (children.firstOrNull() is TaskListItemMarker) children.removeAt(0)
        if (children.firstOrNull() is Paragraph) children.removeAt(0)
        children.all { it is ListBlock && isSimple(it) }
    }

    private fun listItems(list: ListBlock, depth: Int, lines: Lines, out: MutableList<Placed>) {
        list.children().forEachIndexed { position, node ->
            val item = node as ListItem
            val children = item.children()
            val box = children.firstOrNull() as? TaskListItemMarker
            val paragraph = children.firstOrNull { it is Paragraph } as? Paragraph
            val first = item.sourceSpans.first().lineIndex
            val last = paragraph?.sourceSpans?.lastOrNull()?.lineIndex ?: first
            val raw = lines.slice(first, last)
            val markerMatch = listMarkerPattern.find(lines.text(first))
            val marker = markerMatch?.let { ListMarker(it.groupValues[1], it.groupValues[2]) }
            val text = if (paragraph == null) StyledText() else InlineMarkdown.fromInlines(paragraph.firstChild)
            val block = if (text == null || marker == null || InlineMarkdown.hasUnsupportedSyntax(raw)) {
                MarkdownBlock(BlockIds.next(), raw, indent = depth, listMarker = marker ?: ListMarker("", "-"), raw = raw)
            } else {
                TextBlock(
                    BlockIds.next(),
                    kind = when {
                        box != null -> TextKind.Todo
                        list is OrderedList -> TextKind.Numbered
                        else -> TextKind.Bullet
                    },
                    text = text,
                    indent = depth,
                    checked = box?.isChecked == true,
                    listMarker = marker,
                    start = (list as? OrderedList)?.markerStartNumber?.takeIf { position == 0 },
                    raw = raw,
                )
            }
            out += Placed(block, first, last)
            children.filterIsInstance<ListBlock>().forEach { listItems(it, depth + 1, lines, out) }
        }
    }

    private fun quoteBlock(node: BlockQuote, unit: TopBlock, lines: Lines): Block? {
        val raw = lines.slice(unit.first, unit.last)
        if (InlineMarkdown.hasUnsupportedSyntax(raw)) return null
        val stripped = (unit.first..unit.last).map { lines.text(it).replaceFirst(quotePrefix, "") }
        val alert = alertMarker.matchEntire(stripped.first().trim())
        if (alert != null) {
            val type = alert.groupValues[1].lowercase()
            if (type !in calloutTypes || stripped.size < 2) return null
            val text = InlineMarkdown.parse(stripped.drop(1).joinToString("\n")) ?: return null
            return TextBlock(BlockIds.next(), TextKind.Callout, text, callout = type, calloutSyntax = CalloutSyntax.Alert, raw = raw)
        }
        val children = node.children()
        val paragraph = children.singleOrNull() as? Paragraph ?: return null
        val text = InlineMarkdown.fromInlines(paragraph.firstChild) ?: return null
        return TextBlock(BlockIds.next(), TextKind.Quote, text, raw = raw)
    }
}
