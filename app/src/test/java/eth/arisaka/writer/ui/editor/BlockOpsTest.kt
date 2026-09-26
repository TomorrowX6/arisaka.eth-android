package eth.arisaka.writer.ui.editor

import eth.arisaka.writer.data.markdown.Block
import eth.arisaka.writer.data.markdown.CodeBlock
import eth.arisaka.writer.data.markdown.DividerBlock
import eth.arisaka.writer.data.markdown.Mark
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.MarkdownBlocks
import eth.arisaka.writer.data.markdown.MarkdownDocument
import eth.arisaka.writer.data.markdown.StyledText
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.TextKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockOpsTest {
    private fun text(id: Long, value: String, kind: TextKind = TextKind.Paragraph, indent: Int = 0) =
        TextBlock(id, kind, StyledText(value), indent = indent)

    private fun markdown(blocks: List<Block>) = MarkdownBlocks.serialize(MarkdownDocument(blocks, trailing = ""))

    @Test
    fun enterSplitsTextAndKeepsStylesOnBothSides() {
        val bold = TextBlock(1, TextKind.Paragraph, StyledText("abcd", listOf(Mark(MarkType.Bold, 0, 4))))
        val result = BlockOps.textChanged(listOf(bold), 1, "ab\ncd", 3)
        val (first, second) = result.blocks.map { it as TextBlock }
        assertEquals("ab", first.text.text)
        assertEquals("cd", second.text.text)
        assertEquals(listOf(Mark(MarkType.Bold, 0, 2)), second.text.marks)
        assertEquals(Caret(second.id, 0), result.caret)
    }

    @Test
    fun enterContinuesListsAndEndsThemOnAnEmptyItem() {
        val item = text(1, "one", TextKind.Todo)
        val next = BlockOps.enter(listOf(item), 1, 3).blocks[1] as TextBlock
        assertEquals(TextKind.Todo, next.kind)
        val ended = BlockOps.enter(listOf(item, next), next.id, 0).blocks[1] as TextBlock
        assertEquals(TextKind.Paragraph, ended.kind)
        val nested = text(2, "", TextKind.Bullet, indent = 1)
        assertEquals(0, (BlockOps.enter(listOf(item, nested), 2, 0).blocks[1] as TextBlock).indent)
    }

    @Test
    fun markdownShortcutsTurnParagraphsIntoBlocks() {
        fun typed(value: String) = BlockOps.textChanged(listOf(text(1, value.dropLast(1))), 1, value, value.length).blocks.single()
        assertEquals("h2", typed("## ").shape)
        assertEquals("ul", typed("- ").shape)
        assertEquals("ol", typed("1. ").shape)
        assertEquals("todo", typed("[] ").shape)
        assertEquals(true, (typed("[x] ") as TextBlock).checked)
        assertEquals("quote", typed("> ").shape)
        assertTrue(typed("```") is CodeBlock)
        val divided = BlockOps.textChanged(listOf(text(1, "--")), 1, "---", 3)
        assertTrue(divided.blocks[0] is DividerBlock)
        assertEquals(divided.blocks[1].id, divided.caret?.blockId)
        // A shortcut only fires when typed at the start, not when pasted text happens to start with it.
        assertEquals("p", BlockOps.textChanged(listOf(text(1, "")), 1, "- item", 6).blocks.single().shape)
    }

    @Test
    fun backspaceAtStartUnstylesThenMerges() {
        val heading = TextBlock(2, TextKind.Heading, StyledText("b"), level = 2)
        val unstyled = BlockOps.backspaceAtStart(listOf(text(1, "a"), heading), 2)
        assertEquals("p", unstyled.blocks[1].shape)
        val merged = BlockOps.backspaceAtStart(unstyled.blocks, 2)
        assertEquals(listOf("ab"), merged.blocks.map { (it as TextBlock).text.text })
        assertEquals(Caret(1, 1), merged.caret)
        val afterDivider = BlockOps.backspaceAtStart(listOf(DividerBlock(1), text(2, "x")), 2)
        assertEquals(listOf(2L), afterDivider.blocks.map { it.id })
    }

    @Test
    fun indentingCarriesNestedItemsAndStaysWithinOneLevel() {
        val blocks = listOf(
            text(1, "a", TextKind.Bullet),
            text(2, "b", TextKind.Bullet),
            text(3, "c", TextKind.Bullet, indent = 1),
        )
        val indented = BlockOps.indent(blocks, 2, 1).blocks
        assertEquals(listOf(0, 1, 2), indented.map { (it as TextBlock).indent })
        assertEquals(listOf(0, 1, 2), BlockOps.indent(indented, 2, 1).blocks.map { (it as TextBlock).indent })
        assertEquals("- a\n  - b\n    - c", markdown(indented))
        assertEquals(blocks, BlockOps.indent(blocks, 1, 1).blocks)
    }

    @Test
    fun movingABlockTakesItsNestedItems() {
        val blocks = listOf(
            text(1, "a", TextKind.Bullet),
            text(2, "a1", TextKind.Bullet, indent = 1),
            text(3, "b", TextKind.Bullet),
        )
        assertEquals(listOf(3L, 1L, 2L), BlockOps.move(blocks, 3, -1).blocks.map { it.id })
        assertEquals(listOf(3L, 1L, 2L), BlockOps.move(blocks, 1, 1).blocks.map { it.id })
        assertEquals(blocks, BlockOps.move(blocks, 1, -1).blocks)
    }

    @Test
    fun reorderedNumberedListStartsFromOne() {
        val document = MarkdownBlocks.parse("1. a\n2. b\n3. c\n")
        val moved = BlockOps.move(document.blocks, document.blocks[0].id, 1).blocks
        assertEquals("1. b\n2. a\n3. c\n", MarkdownBlocks.serialize(document.copy(blocks = moved)))
    }

    @Test
    fun convertKeepsTextAndInsertReplacesAnEmptyParagraph() {
        val converted = BlockOps.convert(listOf(text(1, "hello")), 1, BlockType.Heading1).blocks.single() as TextBlock
        assertEquals("h1", converted.shape)
        assertEquals("hello", converted.text.text)
        val code = BlockOps.convert(listOf(converted), 1, BlockType.Code).blocks.single() as CodeBlock
        assertEquals("hello", code.code)
        val inserted = BlockOps.insert(listOf(text(1, "a"), text(2, "")), 2, DividerBlock(9)).blocks
        assertEquals(listOf(1L, 9L), inserted.map { it.id })
    }

    @Test
    fun slashQueriesStartAtABlockStartOrAfterSpace() {
        assertEquals(0, BlockOps.slashQueryStart("/h1", 3))
        assertEquals(4, BlockOps.slashQueryStart("abc /to", 7))
        assertNull(BlockOps.slashQueryStart("a/b", 3))
        assertNull(BlockOps.slashQueryStart("/h1 x", 5))
        assertEquals(listOf(BlockType.Heading1, BlockType.Heading2, BlockType.Heading3), BlockType.matching("标题"))
        assertTrue(BlockType.Todo in BlockType.matching("todo"))
    }

    @Test
    fun linksAreSetAndClearedOnTheSelection() {
        val blocks = listOf(text(1, "hello"))
        val linked = BlockOps.toggleMark(blocks, 1, MarkType.Link, 0, 5, "https://x").blocks.single() as TextBlock
        assertEquals("[hello](https://x)", markdown(listOf(linked)))
        val cleared = BlockOps.toggleMark(listOf(linked), 1, MarkType.Link, 0, 5, null).blocks.single() as TextBlock
        assertTrue(cleared.text.marks.isEmpty())
    }
}
