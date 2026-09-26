package eth.arisaka.writer.data.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineMarkdownTest {
    private fun roundTrip(styled: StyledText) {
        val markdown = InlineMarkdown.serialize(styled)
        assertEquals(markdown, InlineMarkdown.prepare(styled), InlineMarkdown.parse(markdown))
    }

    @Test
    fun plainTextThatLooksLikeMarkdownStaysPlain() {
        for (text in listOf(
            "a*b*c _d_ [x](y) `z` ~s~ \$5 <b> &amp; \\ | e",
            "1. 不是列表",
            "# 不是标题",
            "- 不是列表",
            "> 不是引用",
            ":::note",
            "snake_case_name 与 _开头",
            "第一行\n2) 第二行\n+ 第三行",
        )) {
            val styled = StyledText(text)
            roundTrip(styled)
            val block = MarkdownBlocks.parse(InlineMarkdown.serialize(styled)).blocks.single()
            assertEquals(text, "p", block.shape)
        }
    }

    @Test
    fun stylesRoundTripIncludingOverlapsAndCode() {
        val text = "粗体和斜体以及代码"
        roundTrip(StyledText(text, listOf(Mark(MarkType.Bold, 0, 5), Mark(MarkType.Italic, 3, 7))))
        roundTrip(StyledText(text, listOf(Mark(MarkType.Code, 7, 9), Mark(MarkType.Bold, 5, 9))))
        roundTrip(StyledText("a `tick` b", listOf(Mark(MarkType.Code, 0, 10))))
        roundTrip(StyledText("删除线", listOf(Mark(MarkType.Strike, 0, 3))))
        roundTrip(StyledText("第一行\n第二行", listOf(Mark(MarkType.Bold, 0, 7))))
    }

    @Test
    fun boldNextToChinesePunctuationFallsBackToHtml() {
        val styled = StyledText("他说“你好”吗", listOf(Mark(MarkType.Bold, 2, 6)))
        val markdown = InlineMarkdown.serialize(styled)
        assertEquals("他说<strong>“你好”</strong>吗", markdown)
        roundTrip(styled)
        assertEquals("**粗体**文字", InlineMarkdown.serialize(StyledText("粗体文字", listOf(Mark(MarkType.Bold, 0, 2)))))
    }

    @Test
    fun linksKeepTheirExactDestination() {
        val url = "https://example.com/a_(b)/c?d=1&e=%20"
        val styled = StyledText("链接 文字", listOf(Mark(MarkType.Link, 0, 5, url)))
        assertEquals("[链接 文字](https://example.com/a_\\(b\\)/c?d=1&e=%20)", InlineMarkdown.serialize(styled))
        roundTrip(styled)
        roundTrip(StyledText("x", listOf(Mark(MarkType.Link, 0, 1, "https://example.com/has space"))))
    }

    @Test
    fun stylesAreTrimmedOffSurroundingSpaces() {
        val styled = StyledText("a  bold  b", listOf(Mark(MarkType.Bold, 1, 9)))
        assertEquals("a  **bold**  b", InlineMarkdown.serialize(styled))
    }

    @Test
    fun syntaxFromSitePluginsIsNotModelled() {
        assertNull(InlineMarkdown.parse("价格 \$x\$"))
        assertNull(InlineMarkdown.parse("脚注[^1]"))
        assertNull(InlineMarkdown.parse("看 :abbr[HTML]{title=x}"))
        assertNull(InlineMarkdown.parse("图 ![a](b.png) 中"))
        assertNull(InlineMarkdown.parse("<span>html</span>"))
        assertEquals(StyledText("10:30 与 http://x"), InlineMarkdown.parse("10:30 与 http://x"))
    }

    @Test
    fun editingMovesStylesWithTheirText() {
        val bold = StyledText("abcd", listOf(Mark(MarkType.Bold, 1, 3)))
        assertEquals(listOf(Mark(MarkType.Bold, 1, 4)), bold.edited("abcXd").marks)
        assertEquals(listOf(Mark(MarkType.Bold, 2, 4)), bold.edited("Xabcd").marks)
        assertEquals(listOf(Mark(MarkType.Bold, 2, 4)), bold.edited("aXbcd").marks)
        assertEquals(listOf(Mark(MarkType.Bold, 1, 4)), bold.edited("abXcd").marks)
        assertEquals(listOf(Mark(MarkType.Bold, 1, 2)), bold.edited("abd").marks)
        assertTrue(bold.edited("ad").marks.isEmpty())

        val link = StyledText("ab", listOf(Mark(MarkType.Link, 0, 2, "u")))
        assertEquals(listOf(Mark(MarkType.Link, 0, 2, "u")), link.edited("abc").marks)
    }

    @Test
    fun togglingAndSplittingStyles() {
        val text = StyledText("hello world")
        val bold = text.toggle(MarkType.Bold, 0, 5)
        assertTrue(bold.covers(MarkType.Bold, 0, 5))
        assertTrue(bold.toggle(MarkType.Bold, 0, 5).marks.isEmpty())
        assertEquals(listOf(Mark(MarkType.Bold, 0, 1), Mark(MarkType.Bold, 3, 5)), bold.remove(MarkType.Bold, 1, 3).marks)
        val (left, right) = bold.substring(0, 3) to bold.substring(3)
        assertEquals(bold, left + right)
    }
}
