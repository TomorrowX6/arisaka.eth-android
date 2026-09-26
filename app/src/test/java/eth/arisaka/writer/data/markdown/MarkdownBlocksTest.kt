package eth.arisaka.writer.data.markdown

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlocksTest {
    private val sample = """

        # 为何选GO
        Go是 Google 在 2009 年发布的编程语言，也被称为“21世纪的C语言”
        ### 性能均衡，且易上手
        ![](https://i.ibb.co/FLCvB112/image.png)
        Go 的运行速度通常明显快于 Python、JavaScript 等解释型语言。${"  "}
        并且Go 的语法比 Rust、C++、Java 更精简，**关键字少**，代码结构`统一`。

        * 第一项 [链接](https://example.com/a_b)
        * 第二项
          - 嵌套 *斜体*
            1. 更深
        * [ ] 待办

        3. 从三开始
        4. 第四

        > 引用的**文字**
        > 第二行

        > [!NOTE]
        > 提示框内容

        :::tip
        指令提示框
        :::

        :::note[带标题]
        保持原样
        :::

        ```go title="main.go"
        func main() {
            fmt.Println("hi")
        }
        ```

        ---

        | 表 | 格 |
        | -- | -- |
        | a | b |

        $$
        e^{i\pi} + 1 = 0
        $$

        行内公式 ${'$'}x^2${'$'} 保持原样

        ::github{repo="TomorrowX6/arisaka.eth"}

        脚注[^1]

        [^1]: 脚注内容

        <details><summary>HTML</summary>内容</details>

        :- | --
        `go mod init`         | 初始化当前文件夹，创建go.mod文件
        <!--rehype:className=style-list-arrow-->

    """.trimIndent() + "\n"

    @Test
    fun unchangedDocumentIsReproducedExactly() {
        val document = MarkdownBlocks.parse(sample)
        assertEquals(sample, MarkdownBlocks.serialize(document))
    }

    @Test
    fun crlfAndMissingFinalNewlineSurviveUntouched() {
        val source = "# Title\r\n\r\nText line\r\n- a\r\n- b"
        assertEquals(source, MarkdownBlocks.serialize(MarkdownBlocks.parse(source)))
        assertEquals("", MarkdownBlocks.serialize(MarkdownBlocks.parse("")))
    }

    @Test
    fun recognisesNotionStyleBlocks() {
        val blocks = MarkdownBlocks.parse(sample).blocks
        val shapes = blocks.map { it.shape }
        assertEquals(
            listOf(
                "h1", "p", "h3", "img", "p",
                "ul", "ul", "ul", "ol", "todo",
                "ol", "ol",
                "quote", "callout", "callout", "md",
                "code", "hr", "md", "math", "md", "md", "md", "md", "md", "p", "md",
            ),
            shapes,
        )
        val image = blocks[3] as ImageBlock
        assertEquals("https://i.ibb.co/FLCvB112/image.png", image.url)
        val paragraph = blocks[4] as TextBlock
        assertEquals("Go 的运行速度通常明显快于 Python、JavaScript 等解释型语言。\n并且Go 的语法比 Rust、C++、Java 更精简，关键字少，代码结构统一。", paragraph.text.text)
        assertTrue(paragraph.text.marks.any { it.type == MarkType.Bold })
        val nested = blocks[7] as TextBlock
        assertEquals(1, nested.indent)
        assertEquals(2, (blocks[8] as TextBlock).indent)
        assertEquals(true, (blocks[9] as TextBlock).kind == TextKind.Todo)
        assertEquals(mapOf(blocks[8].id to 1, blocks[10].id to 3, blocks[11].id to 4), MarkdownBlocks.numbering(blocks))
        val code = blocks[16] as CodeBlock
        assertEquals("go", code.language)
        assertEquals("func main() {\n    fmt.Println(\"hi\")\n}", code.code)
        assertEquals("e^{i\\pi} + 1 = 0", (blocks[19] as MathBlock).tex)
        assertEquals(CalloutSyntax.Directive, (blocks[14] as TextBlock).calloutSyntax)
    }

    @Test
    fun editingOneBlockLeavesTheRestOfTheSourceAlone() {
        val document = MarkdownBlocks.parse(sample)
        val index = document.blocks.indexOfFirst { it.shape == "h3" }
        val heading = document.blocks[index] as TextBlock
        val edited = heading.copy(text = heading.text.edited("性能均衡"), raw = null)
        val output = MarkdownBlocks.serialize(document.copy(blocks = document.blocks.toMutableList().also { it[index] = edited }))
        assertEquals(sample.replace("### 性能均衡，且易上手", "### 性能均衡"), output)
    }

    @Test
    fun rewrittenListItemsKeepTheirNesting() {
        val document = MarkdownBlocks.parse("- a\n  - b\n    - c\n- d\n")
        val rewritten = document.blocks.map { (it as TextBlock).copy(raw = null) }
        assertEquals("- a\n  - b\n    - c\n- d\n", MarkdownBlocks.serialize(document.copy(blocks = rewritten)))

        val numbered = MarkdownBlocks.parse("1. a\n2. b\n")
        val moved = numbered.blocks.reversed().map { (it as TextBlock).copy(raw = null) }
        assertEquals("1. b\n2. a\n", MarkdownBlocks.serialize(numbered.copy(blocks = moved)))
    }

    @Test
    fun newBlocksGetBlankLinesAndEmptyParagraphsAreDropped() {
        val blocks = listOf(
            TextBlock(1, TextKind.Heading, StyledText("标题"), level = 2),
            TextBlock(2, TextKind.Paragraph, StyledText("")),
            TextBlock(3, TextKind.Paragraph, StyledText("正文")),
            TextBlock(4, TextKind.Todo, StyledText("做完"), checked = true),
            TextBlock(5, TextKind.Bullet, StyledText("子项"), indent = 1),
            DividerBlock(6),
            ImageBlock(7, url = ""),
            ImageBlock(8, url = "https://writer.000.moe/media/posts/a b.webp", alt = "图"),
            TextBlock(9, TextKind.Callout, StyledText("小心"), callout = "warning"),
        )
        assertEquals(
            "## 标题\n\n正文\n\n- [x] 做完\n  - 子项\n\n---\n\n![图](<https://writer.000.moe/media/posts/a b.webp>)\n\n> [!WARNING]\n> 小心",
            MarkdownBlocks.serialize(MarkdownDocument(blocks, trailing = "")),
        )
    }

    @Test
    fun emptyTextBlocksOfAnyKindAreLeftOut() {
        val blocks = listOf(
            TextBlock(1, TextKind.Paragraph, StyledText("正文")),
            TextBlock(2, TextKind.Quote),
            TextBlock(3, TextKind.Callout),
            TextBlock(4, TextKind.Heading, level = 3),
            TextBlock(5, TextKind.Bullet),
            TextBlock(6, TextKind.Todo),
            TextBlock(7, TextKind.Paragraph, StyledText("结尾")),
        )
        assertEquals("正文\n\n结尾", MarkdownBlocks.serialize(MarkdownDocument(blocks, trailing = "")))
    }

    @Test
    fun bulletAndNumberedListsAreSeparatedByABlankLine() {
        val blocks = listOf(
            TextBlock(1, TextKind.Bullet, StyledText("a")),
            TextBlock(2, TextKind.Numbered, StyledText("b"), start = 3),
            TextBlock(3, TextKind.Bullet, StyledText("c"), indent = 1),
        )
        val markdown = MarkdownBlocks.serialize(MarkdownDocument(blocks, trailing = ""))
        assertEquals("- a\n\n3. b\n   - c", markdown)
        assertEquals(listOf("ul", "ol", "ul"), MarkdownBlocks.parse(markdown).blocks.map { it.shape })
    }

    @Test
    fun removingAnImageBetweenParagraphsKeepsThemApart() {
        val document = MarkdownBlocks.parse("前一段\n\n![](https://example.com/a.png)\n后一段\n")
        val withoutImage = document.blocks.filterNot { it is ImageBlock }
        assertEquals("前一段\n\n后一段\n", MarkdownBlocks.serialize(document.copy(blocks = withoutImage)))
    }

    @Test
    fun rewritingEveryBlockRendersTheSameHtml() {
        val document = MarkdownBlocks.parse(sample)
        val rewritten = document.copy(blocks = document.blocks.map(::dropRaw))
        assertEquals(html(sample), html(MarkdownBlocks.serialize(rewritten)))
    }

    private fun dropRaw(block: Block): Block = when (block) {
        is TextBlock -> block.copy(raw = null)
        is CodeBlock -> block.copy(raw = null)
        is ImageBlock -> block.copy(raw = null)
        is DividerBlock -> block.copy(raw = null)
        is MathBlock -> block.copy(raw = null)
        is MarkdownBlock -> block.copy(raw = null)
    }

    private val parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .build()
    private val renderer = HtmlRenderer.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .build()

    private fun html(markdown: String): String =
        renderer.render(parser.parse(markdown))
            .replace(Regex("""\s+"""), " ")
            .replace(Regex(""">\s+<"""), "><")
            .replace(Regex("""<ul>\s*"""), "<ul>")
            .trim()
}
