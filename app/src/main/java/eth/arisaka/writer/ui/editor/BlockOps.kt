package eth.arisaka.writer.ui.editor

import eth.arisaka.writer.data.markdown.Block
import eth.arisaka.writer.data.markdown.BlockIds
import eth.arisaka.writer.data.markdown.CodeBlock
import eth.arisaka.writer.data.markdown.DividerBlock
import eth.arisaka.writer.data.markdown.ImageBlock
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.MarkdownBlock
import eth.arisaka.writer.data.markdown.MathBlock
import eth.arisaka.writer.data.markdown.StyledText
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.TextKind
import eth.arisaka.writer.data.markdown.isListItem

/** Where the caret should go after an edit that changes which block is focused. */
data class Caret(val blockId: Long, val position: Int)

/** [Caret.position] that focuses the block without moving its caret. */
const val KEEP_CARET = -1

data class EditResult(val blocks: List<Block>, val caret: Caret? = null)

/** The block types offered by the `/` menu, the `+` button and "turn into". */
enum class BlockType(val label: String, val aliases: List<String>) {
    Text("文本", listOf("text", "p", "wb")),
    Heading1("标题 1", listOf("h1", "heading", "bt")),
    Heading2("标题 2", listOf("h2", "bt")),
    Heading3("标题 3", listOf("h3", "bt")),
    Bullet("无序列表", listOf("bullet", "ul", "list", "lb")),
    Numbered("有序列表", listOf("numbered", "ol", "list", "lb")),
    Todo("待办", listOf("todo", "task", "check", "db")),
    Quote("引用", listOf("quote", "yy")),
    Callout("提示框", listOf("callout", "note", "tip", "tsk")),
    Code("代码", listOf("code", "dm")),
    Divider("分割线", listOf("divider", "hr", "line", "fgx")),
    Image("图片", listOf("image", "img", "photo", "tp")),
    Math("公式", listOf("math", "equation", "latex", "gs")),
    Markdown("Markdown", listOf("markdown", "md", "raw", "table", "html")),
    ;

    val isText: Boolean get() = this in textTypes

    companion object {
        val textTypes = setOf(Text, Heading1, Heading2, Heading3, Bullet, Numbered, Todo, Quote, Callout)

        fun matching(query: String): List<BlockType> {
            val needle = query.trim().lowercase()
            if (needle.isEmpty()) return entries
            return entries.filter { type -> type.label.lowercase().contains(needle) || type.aliases.any { it.startsWith(needle) } }
        }
    }
}

fun Block.withoutRaw(): Block = when (this) {
    is TextBlock -> copy(raw = null)
    is CodeBlock -> copy(raw = null)
    is ImageBlock -> copy(raw = null)
    is DividerBlock -> copy(raw = null)
    is MathBlock -> copy(raw = null)
    is MarkdownBlock -> copy(raw = null)
}

val Block.depth: Int
    get() = when (this) {
        is TextBlock -> if (isListItem) indent else 0
        is MarkdownBlock -> indent
        else -> 0
    }

fun Block.typeOf(): BlockType = when (this) {
    is TextBlock -> when (kind) {
        TextKind.Paragraph -> BlockType.Text
        TextKind.Heading -> when (level) {
            1 -> BlockType.Heading1
            2 -> BlockType.Heading2
            else -> BlockType.Heading3
        }
        TextKind.Bullet -> BlockType.Bullet
        TextKind.Numbered -> BlockType.Numbered
        TextKind.Todo -> BlockType.Todo
        TextKind.Quote -> BlockType.Quote
        TextKind.Callout -> BlockType.Callout
    }
    is CodeBlock -> BlockType.Code
    is ImageBlock -> BlockType.Image
    is DividerBlock -> BlockType.Divider
    is MathBlock -> BlockType.Math
    is MarkdownBlock -> BlockType.Markdown
}

/** Pure operations on the block list. Every block they change loses its [Block.raw] source. */
object BlockOps {
    private data class Shortcut(val prefix: Regex, val apply: (TextBlock) -> Block)

    private val shortcuts = listOf(
        Shortcut(Regex("^# ")) { it.copy(kind = TextKind.Heading, level = 1) },
        Shortcut(Regex("^## ")) { it.copy(kind = TextKind.Heading, level = 2) },
        Shortcut(Regex("^### ")) { it.copy(kind = TextKind.Heading, level = 3) },
        Shortcut(Regex("^[-*+] ")) { it.copy(kind = TextKind.Bullet) },
        Shortcut(Regex("^\\d{1,9}[.)] ")) { it.copy(kind = TextKind.Numbered) },
        Shortcut(Regex("^\\[[ ]?] ")) { it.copy(kind = TextKind.Todo, checked = false) },
        Shortcut(Regex("^\\[[xX]] ")) { it.copy(kind = TextKind.Todo, checked = true) },
        Shortcut(Regex("^> ")) { it.copy(kind = TextKind.Quote) },
    )

    fun newParagraph(text: StyledText = StyledText()) = TextBlock(BlockIds.next(), TextKind.Paragraph, text)

    fun create(type: BlockType, text: StyledText = StyledText(), indent: Int = 0): Block {
        val id = BlockIds.next()
        return when (type) {
            BlockType.Text -> TextBlock(id, TextKind.Paragraph, text)
            BlockType.Heading1 -> TextBlock(id, TextKind.Heading, text, level = 1)
            BlockType.Heading2 -> TextBlock(id, TextKind.Heading, text, level = 2)
            BlockType.Heading3 -> TextBlock(id, TextKind.Heading, text, level = 3)
            BlockType.Bullet -> TextBlock(id, TextKind.Bullet, text, indent = indent)
            BlockType.Numbered -> TextBlock(id, TextKind.Numbered, text, indent = indent)
            BlockType.Todo -> TextBlock(id, TextKind.Todo, text, indent = indent)
            BlockType.Quote -> TextBlock(id, TextKind.Quote, text)
            BlockType.Callout -> TextBlock(id, TextKind.Callout, text)
            BlockType.Code -> CodeBlock(id, code = text.text)
            BlockType.Divider -> DividerBlock(id)
            BlockType.Image -> ImageBlock(id, url = "")
            BlockType.Math -> MathBlock(id, tex = text.text)
            BlockType.Markdown -> MarkdownBlock(id, markdown = text.text)
        }
    }

    fun index(blocks: List<Block>, id: Long): Int = blocks.indexOfFirst { it.id == id }

    fun replace(blocks: List<Block>, id: Long, block: Block): List<Block> =
        blocks.map { if (it.id == id) block else it }

    /**
     * The text field of block [id] now holds [newText] with the caret at [caret]. Handles Enter (which
     * splits the block) and Markdown shortcuts typed at the start of a paragraph.
     */
    fun textChanged(blocks: List<Block>, id: Long, newText: String, caret: Int): EditResult {
        val block = blocks.firstOrNull { it.id == id } ?: return EditResult(blocks)
        return when (block) {
            is TextBlock -> textBlockChanged(blocks, block, newText, caret)
            is CodeBlock -> EditResult(replace(blocks, id, block.copy(code = newText, raw = null)))
            is MathBlock -> EditResult(replace(blocks, id, block.copy(tex = newText, raw = null)))
            is MarkdownBlock -> EditResult(replace(blocks, id, block.copy(markdown = newText, raw = null)))
            else -> EditResult(blocks)
        }
    }

    private fun textBlockChanged(blocks: List<Block>, block: TextBlock, newText: String, caret: Int): EditResult {
        val old = block.text.text
        if (newText == old) return EditResult(blocks)
        val insertedNewline = newText.count { it == '\n' } > old.count { it == '\n' }
        if (insertedNewline) {
            // Find the newline the user just typed: the first position where the texts start to differ.
            var at = 0
            while (at < old.length && at < newText.length && old[at] == newText[at]) at++
            while (at < newText.length && newText[at] != '\n') at++
            val withoutBreak = newText.removeRange(at, at + 1)
            val updated = block.copy(text = block.text.edited(withoutBreak), raw = null)
            return enter(replace(blocks, block.id, updated), block.id, at)
        }
        val updated = block.copy(text = block.text.edited(newText), raw = null)
        if (block.kind == TextKind.Paragraph || block.isListItem) {
            val shortcut = shortcuts.firstOrNull { it.prefix.containsMatchIn(newText) && !it.prefix.containsMatchIn(old) }
            val prefixLength = shortcut?.prefix?.find(newText)?.value?.length
            if (shortcut != null && prefixLength != null && caret == prefixLength) {
                val applied = shortcut.apply(updated.copy(text = updated.text.substring(prefixLength))) as TextBlock
                if (block.kind == TextKind.Paragraph || applied.kind == TextKind.Todo) {
                    return EditResult(replace(blocks, block.id, applied), Caret(block.id, 0))
                }
            }
        }
        if (block.kind == TextKind.Paragraph && caret == 3) {
            when (newText) {
                "```" -> {
                    val code = CodeBlock(block.id)
                    return EditResult(replace(blocks, block.id, code), Caret(block.id, 0))
                }
                "---" -> {
                    val next = newParagraph()
                    val divided = replace(blocks, block.id, DividerBlock(block.id)).toMutableList()
                    divided.add(index(divided, block.id) + 1, next)
                    return EditResult(divided, Caret(next.id, 0))
                }
            }
        }
        if (block.kind == TextKind.Paragraph && newText == "$$ " && caret == 3) {
            return EditResult(replace(blocks, block.id, MathBlock(block.id)), Caret(block.id, 0))
        }
        return EditResult(replace(blocks, block.id, updated))
    }

    /** Enter at [position]: split the block like Notion, or leave an empty list item. */
    fun enter(blocks: List<Block>, id: Long, position: Int): EditResult {
        val block = blocks.firstOrNull { it.id == id } as? TextBlock ?: return EditResult(blocks)
        if (block.isListItem && block.text.text.isEmpty()) {
            val converted = if (block.indent > 0) block.copy(indent = block.indent - 1, raw = null)
            else block.copy(kind = TextKind.Paragraph, raw = null)
            return EditResult(replace(blocks, id, converted), Caret(id, 0))
        }
        val head = block.text.substring(0, position)
        val tail = block.text.substring(position)
        val nextKind = when (block.kind) {
            TextKind.Bullet, TextKind.Numbered, TextKind.Todo -> block.kind
            else -> TextKind.Paragraph
        }
        val next = TextBlock(
            BlockIds.next(),
            nextKind,
            tail,
            indent = if (block.isListItem) block.indent else 0,
        )
        val result = replace(blocks, id, block.copy(text = head, raw = null)).toMutableList()
        result.add(index(result, id) + 1, next)
        return EditResult(result, Caret(next.id, 0))
    }

    /**
     * Backspace with the caret at the start of block [id]. A styled block turns into text first; text merges
     * into the block above it, the way Notion does.
     */
    fun backspaceAtStart(blocks: List<Block>, id: Long): EditResult {
        val index = index(blocks, id)
        val block = blocks.getOrNull(index) as? TextBlock ?: return EditResult(blocks)
        if (block.kind != TextKind.Paragraph) {
            val converted = if (block.isListItem && block.indent > 0) block.copy(indent = block.indent - 1, raw = null)
            else block.copy(kind = TextKind.Paragraph, indent = 0, raw = null)
            return EditResult(replace(blocks, id, converted), Caret(id, 0))
        }
        val previous = blocks.getOrNull(index - 1) ?: return EditResult(blocks)
        return when (previous) {
            is TextBlock -> {
                val merged = previous.copy(text = previous.text + block.text, raw = null)
                val result = blocks.toMutableList()
                result[index - 1] = merged
                result.removeAt(index)
                EditResult(result, Caret(previous.id, previous.text.length))
            }
            is DividerBlock -> EditResult(blocks.filterNot { it.id == previous.id }, Caret(id, 0))
            else -> if (block.text.text.isEmpty()) {
                EditResult(blocks.filterNot { it.id == id }, null)
            } else {
                EditResult(blocks)
            }
        }
    }

    /** Turns block [id] into [type], keeping its text where the new type has text. */
    fun convert(blocks: List<Block>, id: Long, type: BlockType): EditResult {
        val block = blocks.firstOrNull { it.id == id } ?: return EditResult(blocks)
        if (block.typeOf() == type) return EditResult(blocks)
        val text = when (block) {
            is TextBlock -> block.text
            is CodeBlock -> StyledText(block.code)
            is MathBlock -> StyledText(block.tex)
            is MarkdownBlock -> StyledText(block.markdown)
            else -> StyledText()
        }
        val indent = block.depth
        val converted = when {
            block is TextBlock && type.isText -> {
                val template = create(type, text, indent) as TextBlock
                block.copy(
                    kind = template.kind,
                    level = template.level,
                    indent = if (template.isListItem) indent else 0,
                    raw = null,
                )
            }
            else -> when (val created = create(type, text, indent)) {
                is TextBlock -> created.copy(id = id)
                is CodeBlock -> created.copy(id = id)
                is MathBlock -> created.copy(id = id)
                is MarkdownBlock -> created.copy(id = id)
                is DividerBlock -> created.copy(id = id)
                is ImageBlock -> created.copy(id = id)
            }
        }
        return EditResult(replace(blocks, id, converted), Caret(id, 0))
    }

    /** Indents or outdents a list item together with the items nested under it. */
    fun indent(blocks: List<Block>, id: Long, delta: Int): EditResult {
        val index = index(blocks, id)
        val block = blocks.getOrNull(index) ?: return EditResult(blocks)
        if (!block.isListItem) return EditResult(blocks)
        val current = block.depth
        val previous = blocks.getOrNull(index - 1)
        val maxDepth = if (previous != null && previous.isListItem) previous.depth + 1 else 0
        val target = (current + delta).coerceIn(0, maxDepth)
        if (target == current) return EditResult(blocks)
        val shift = target - current
        val end = subtreeEnd(blocks, index)
        val result = blocks.toMutableList()
        for (i in index until end) result[i] = shiftDepth(result[i], shift)
        return EditResult(result)
    }

    private fun shiftDepth(block: Block, shift: Int): Block = when (block) {
        is TextBlock -> block.copy(indent = (block.indent + shift).coerceAtLeast(0), raw = null)
        is MarkdownBlock -> block
        else -> block
    }

    /** One past the last block nested under the list item at [index]. */
    private fun subtreeEnd(blocks: List<Block>, index: Int): Int {
        val block = blocks[index]
        if (!block.isListItem) return index + 1
        var end = index + 1
        while (end < blocks.size && blocks[end].isListItem && blocks[end].depth > block.depth) end++
        return end
    }

    /** Moves block [id] (with anything nested under it) one position up or down. */
    fun move(blocks: List<Block>, id: Long, delta: Int): EditResult {
        val index = index(blocks, id)
        if (index < 0) return EditResult(blocks)
        val end = subtreeEnd(blocks, index)
        val depth = blocks[index].depth
        val group = blocks.subList(index, end).map { it.withoutRaw() }
        val rest = blocks.toMutableList().apply { subList(index, end).clear() }
        val target = if (delta < 0) {
            if (index == 0) return EditResult(blocks)
            // Skip over the whole previous sibling, including anything nested under it.
            var before = index - 1
            while (before > 0 && rest[before].isListItem && rest[before].depth > depth) before--
            before
        } else {
            if (index >= rest.size) return EditResult(blocks)
            subtreeEnd(rest, index)
        }
        rest.addAll(target, group)
        return EditResult(rest, Caret(id, KEEP_CARET))
    }

    fun delete(blocks: List<Block>, id: Long): EditResult {
        val index = index(blocks, id)
        if (index < 0) return EditResult(blocks)
        val result = blocks.filterNot { it.id == id }
        val focus = result.getOrNull(index - 1) ?: result.getOrNull(index)
        val caret = (focus as? TextBlock)?.let { Caret(it.id, it.text.length) }
        return EditResult(result.ifEmpty { listOf(newParagraph()) }, caret)
    }

    fun duplicate(blocks: List<Block>, id: Long): EditResult {
        val index = index(blocks, id)
        val block = blocks.getOrNull(index) ?: return EditResult(blocks)
        val copy = when (val fresh = block.withoutRaw()) {
            is TextBlock -> fresh.copy(id = BlockIds.next(), origin = null)
            is CodeBlock -> fresh.copy(id = BlockIds.next(), origin = null)
            is ImageBlock -> fresh.copy(id = BlockIds.next(), origin = null)
            is DividerBlock -> fresh.copy(id = BlockIds.next(), origin = null)
            is MathBlock -> fresh.copy(id = BlockIds.next(), origin = null)
            is MarkdownBlock -> fresh.copy(id = BlockIds.next(), origin = null)
        }
        return EditResult(blocks.toMutableList().apply { add(index + 1, copy) }, Caret(copy.id, KEEP_CARET))
    }

    /** Inserts [block] after [afterId] (or at the end), replacing an empty paragraph in its place. */
    fun insert(blocks: List<Block>, afterId: Long?, block: Block): EditResult {
        val index = afterId?.let { index(blocks, it) } ?: -1
        val current = blocks.getOrNull(index)
        val result = blocks.toMutableList()
        if (current is TextBlock && current.kind == TextKind.Paragraph && current.text.text.isEmpty()) {
            result[index] = block
        } else {
            result.add(if (index < 0) result.size else index + 1, block)
        }
        return EditResult(result, Caret(block.id, 0))
    }

    fun toggleMark(blocks: List<Block>, id: Long, type: MarkType, start: Int, end: Int, url: String? = null): EditResult {
        val block = blocks.firstOrNull { it.id == id } as? TextBlock ?: return EditResult(blocks)
        val text = when {
            type == MarkType.Link && url.isNullOrBlank() -> block.text.remove(MarkType.Link, start, end)
            type == MarkType.Link -> block.text.add(MarkType.Link, start, end, url)
            else -> block.text.toggle(type, start, end)
        }
        return EditResult(replace(blocks, id, block.copy(text = text, raw = null)))
    }

    /** The start of a `/command` being typed before [caret], if any. */
    fun slashQueryStart(text: String, caret: Int): Int? {
        if (caret <= 0 || caret > text.length) return null
        val slash = text.lastIndexOf('/', caret - 1)
        if (slash < 0) return null
        if (slash > 0 && !text[slash - 1].isWhitespace()) return null
        val query = text.substring(slash + 1, caret)
        if (query.length > 12 || query.any { it.isWhitespace() }) return null
        return slash
    }
}
