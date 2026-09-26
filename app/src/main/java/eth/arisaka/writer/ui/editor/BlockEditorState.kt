package eth.arisaka.writer.ui.editor

import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import eth.arisaka.writer.data.markdown.Block
import eth.arisaka.writer.data.markdown.CodeBlock
import eth.arisaka.writer.data.markdown.ImageBlock
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.MarkdownBlock
import eth.arisaka.writer.data.markdown.MarkdownBlocks
import eth.arisaka.writer.data.markdown.MarkdownDocument
import eth.arisaka.writer.data.markdown.MathBlock
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.TextKind

/**
 * Text blocks keep this invisible character in front of their text. Deleting it is how a Backspace at the
 * start of a block shows up, whichever keyboard is in use.
 */
internal const val SENTINEL = '​'

/** A `/command` being typed in block [blockId], starting at [start] (the slash) in the block's text. */
data class SlashQuery(val blockId: Long, val start: Int, val query: String)

/** A picked image on its way to R2. [error] is set when the upload failed. */
data class ImageUpload(val uri: Uri, val error: String? = null)

@Stable
class BlockEditorState(markdown: String) {
    private val document = MarkdownBlocks.parse(markdown)

    var blocks: List<Block> by mutableStateOf(document.blocks.ifEmpty { listOf(BlockOps.newParagraph()) })
        private set

    /** The focused block, text or not; the toolbar acts on it. */
    var focusedId: Long? by mutableStateOf(null)

    /** A caret the block list still has to move focus to. */
    var pendingCaret: Caret? by mutableStateOf(null)

    var slash: SlashQuery? by mutableStateOf(null)
        private set

    /** An image block waiting for the page to open the photo picker for it. */
    var imagePickRequest: Long? by mutableStateOf(null)

    val uploads = mutableStateMapOf<Long, ImageUpload>()

    private val fields = mutableStateMapOf<Long, TextFieldValue>()

    fun markdown(): String = MarkdownBlocks.serialize(MarkdownDocument(blocks, document.leading, document.trailing))

    val focusedBlock: Block? get() = focusedId?.let { id -> blocks.firstOrNull { it.id == id } }

    /** The selection inside the focused text block, without the sentinel. */
    fun selection(id: Long): TextRange {
        val value = fields[id] ?: return TextRange.Zero
        return TextRange((value.selection.start - 1).coerceAtLeast(0), (value.selection.end - 1).coerceAtLeast(0))
    }

    fun field(block: Block): TextFieldValue {
        fields[block.id]?.let { return it }
        return when (block) {
            is TextBlock -> TextFieldValue("$SENTINEL${block.text.text}", TextRange(block.text.length + 1))
            is CodeBlock -> TextFieldValue(block.code, TextRange(block.code.length))
            is MathBlock -> TextFieldValue(block.tex, TextRange(block.tex.length))
            is MarkdownBlock -> TextFieldValue(block.markdown, TextRange(block.markdown.length))
            else -> TextFieldValue()
        }
    }

    // A text field that is being disposed reports its last value once more when it loses focus. After a
    // block changed type that value is stale, so each kind of field only ever edits blocks of its own kind.

    /** A change from the rich text field of a paragraph, heading, list item, quote or callout. */
    fun onTextFieldChange(id: Long, value: TextFieldValue) {
        val block = blocks.firstOrNull { it.id == id } as? TextBlock ?: return
        onTextChange(block, value)
    }

    /** A change from the plain field of a code, formula or Markdown block. */
    fun onSourceFieldChange(id: Long, value: TextFieldValue) {
        val block = blocks.firstOrNull { it.id == id } ?: return
        if (block !is CodeBlock && block !is MathBlock && block !is MarkdownBlock) return
        val changed = value.text != field(block).text
        fields[id] = value
        if (changed) blocks = BlockOps.textChanged(blocks, id, value.text, value.selection.end).blocks
    }

    private fun onTextChange(block: TextBlock, incoming: TextFieldValue) {
        var value = incoming
        if (!value.text.startsWith(SENTINEL)) {
            if (value.text == block.text.text) {
                apply(BlockOps.backspaceAtStart(blocks, block.id))
                return
            }
            // The sentinel went along with a replaced selection; put it back in front.
            val text = value.text.replace(SENTINEL.toString(), "")
            value = TextFieldValue("$SENTINEL$text", TextRange(value.selection.start + 1, value.selection.end + 1))
        }
        val text = value.text.substring(1).replace(SENTINEL.toString(), "")
        val selection = TextRange(value.selection.start.coerceAtLeast(1), value.selection.end.coerceAtLeast(1))
        value = value.copy(selection = selection)
        val caret = (selection.end - 1).coerceIn(0, text.length)
        val active = slash
        if (active != null && active.blockId == block.id && text.count { it == '\n' } > block.text.text.count { it == '\n' }) {
            // Enter while the / menu is open picks its first match, as in Notion.
            val first = BlockType.matching(active.query).firstOrNull()
            if (first != null) {
                val id = chooseFromSlash(first)
                if (first == BlockType.Image) imagePickRequest = id
                return
            }
        }
        val result = BlockOps.textChanged(blocks, block.id, text, caret)
        if (result.caret != null) {
            slash = null
            apply(result)
            return
        }
        fields[block.id] = value
        blocks = result.blocks
        slash = BlockOps.slashQueryStart(text, caret)?.let { start -> SlashQuery(block.id, start, text.substring(start + 1, caret)) }
    }

    /** Applies a structural edit and moves the caret where it asks. */
    fun apply(result: EditResult) {
        blocks = result.blocks.ifEmpty { listOf(BlockOps.newParagraph()) }
        val ids = blocks.mapTo(HashSet()) { it.id }
        fields.keys.retainAll(ids)
        uploads.keys.retainAll(ids)
        if (focusedId !in ids) focusedId = null
        val caret = result.caret ?: return
        val target = blocks.firstOrNull { it.id == caret.blockId } ?: return
        if (caret.position != KEEP_CARET) {
            fields.remove(target.id)
            val fresh = field(target)
            val offset = if (target is TextBlock) 1 else 0
            val position = (caret.position + offset).coerceIn(offset, fresh.text.length)
            fields[target.id] = fresh.copy(selection = TextRange(position))
        }
        focusedId = target.id
        pendingCaret = caret
    }

    fun update(id: Long, transform: (Block) -> Block) {
        blocks = blocks.map { if (it.id == id) transform(it) else it }
    }

    fun toggleMark(type: MarkType, url: String? = null) {
        val id = focusedId ?: return
        val range = selection(id)
        if (range.collapsed) return
        apply(BlockOps.toggleMark(blocks, id, type, range.min, range.max, url))
    }

    fun linkAtSelection(): String? {
        val block = focusedBlock as? TextBlock ?: return null
        return block.text.linkAt(selection(block.id).min)?.url
    }

    /** Runs a `/` menu choice: the typed command is removed, then the block turns into or gains [type]. */
    fun chooseFromSlash(type: BlockType): Long? {
        val query = slash ?: return null
        val block = blocks.firstOrNull { it.id == query.blockId } as? TextBlock ?: return null
        val end = (query.start + 1 + query.query.length).coerceAtMost(block.text.length)
        val remaining = block.text.substring(0, query.start) + block.text.substring(end)
        slash = null
        val cleaned = block.copy(text = remaining, raw = null)
        fields.remove(block.id)
        val withoutCommand = BlockOps.replace(blocks, block.id, cleaned)
        return if (remaining.text.isEmpty()) turnInto(withoutCommand, block.id, type) else insertAfter(withoutCommand, block.id, type)
    }

    fun dismissSlash() {
        slash = null
    }

    /** Inserts a new block of [type] after the focused block (or at the end). Returns the new block's id. */
    fun insert(type: BlockType): Long = insertAfter(blocks, focusedId, type)

    fun convertFocused(type: BlockType): Long? {
        val id = focusedId ?: return null
        return turnInto(blocks, id, type)
    }

    private fun turnInto(current: List<Block>, id: Long, type: BlockType): Long {
        if (type == BlockType.Divider) {
            val result = BlockOps.convert(current, id, type)
            val next = BlockOps.newParagraph()
            val withNext = result.blocks.toMutableList().apply { add(BlockOps.index(this, id) + 1, next) }
            apply(EditResult(withNext, Caret(next.id, 0)))
            return id
        }
        apply(BlockOps.convert(current, id, type))
        return id
    }

    private fun insertAfter(current: List<Block>, afterId: Long?, type: BlockType): Long {
        val indent = current.firstOrNull { it.id == afterId }?.depth ?: 0
        val block = BlockOps.create(type, indent = if (type == BlockType.Bullet || type == BlockType.Numbered || type == BlockType.Todo) indent else 0)
        val result = BlockOps.insert(current, afterId, block)
        if (type == BlockType.Divider) {
            val next = BlockOps.newParagraph()
            val withNext = result.blocks.toMutableList().apply { add(BlockOps.index(this, block.id) + 1, next) }
            apply(EditResult(withNext, Caret(next.id, 0)))
        } else {
            apply(result)
        }
        return block.id
    }

    /** A tap below the last block continues the page with an empty paragraph, like Notion. */
    fun focusEnd() {
        val last = blocks.lastOrNull()
        if (last is TextBlock && last.kind == TextKind.Paragraph && last.text.text.isEmpty()) {
            apply(EditResult(blocks, Caret(last.id, 0)))
        } else {
            val next = BlockOps.newParagraph()
            apply(EditResult(blocks + next, Caret(next.id, 0)))
        }
    }

    fun imageUploaded(id: Long, url: String) {
        uploads.remove(id)
        update(id) { (it as? ImageBlock)?.copy(url = url, raw = null) ?: it }
    }

    fun imageFailed(id: Long, error: String) {
        uploads[id]?.let { uploads[id] = it.copy(error = error) }
    }
}
