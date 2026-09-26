package eth.arisaka.writer.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.isListItem

/** Which block list the toolbar is showing above the keyboard. */
enum class ToolbarPanel { Insert, TurnInto }

private val typeGlyphs = mapOf(
    BlockType.Text to "Aa",
    BlockType.Heading1 to "H1",
    BlockType.Heading2 to "H2",
    BlockType.Heading3 to "H3",
    BlockType.Bullet to "•",
    BlockType.Numbered to "1.",
    BlockType.Todo to "☑",
    BlockType.Quote to "❝",
    BlockType.Callout to "💡",
    BlockType.Code to "</>",
    BlockType.Divider to "—",
    BlockType.Image to "🖼",
    BlockType.Math to "∑",
    BlockType.Markdown to "M↓",
)

private val typeHints = mapOf(
    BlockType.Text to "普通段落",
    BlockType.Heading1 to "大标题",
    BlockType.Heading2 to "中标题",
    BlockType.Heading3 to "小标题",
    BlockType.Bullet to "项目符号列表",
    BlockType.Numbered to "编号列表",
    BlockType.Todo to "可勾选的任务",
    BlockType.Quote to "引用一段文字",
    BlockType.Callout to "注意、提示、警告…",
    BlockType.Code to "带语言的代码块",
    BlockType.Divider to "分隔内容",
    BlockType.Image to "从相册上传，自动压缩",
    BlockType.Math to "TeX 公式",
    BlockType.Markdown to "表格、HTML 等原始 Markdown",
)

@Composable
fun BlockTypeMenu(
    title: String,
    types: List<BlockType>,
    onChoose: (BlockType) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardHide, contentDescription = "关闭") }
            }
            if (types.isEmpty()) {
                Text("没有匹配的块", modifier = Modifier.padding(16.dp), color = colors.outline)
            }
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(types) { type ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onChoose(type) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surface,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Text(
                                typeGlyphs[type].orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 9.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(type.label, style = MaterialTheme.typography.bodyLarge)
                            Text(typeHints[type].orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditorToolbar(
    state: BlockEditorState,
    onPanel: (ToolbarPanel) -> Unit,
    onLink: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val block = state.focusedBlock
    val textBlock = block as? TextBlock
    val hasSelection = textBlock != null && !state.selection(textBlock.id).collapsed
    Surface(color = colors.surfaceContainerLow, tonalElevation = 3.dp) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                ToolButton(Icons.Outlined.Add, "插入块") { onPanel(ToolbarPanel.Insert) }
                ToolButton(Icons.Outlined.TextFields, "转换为", enabled = block != null) { onPanel(ToolbarPanel.TurnInto) }
                Separator()
                ToolButton(Icons.Outlined.FormatBold, "粗体", enabled = hasSelection, active = textBlock.covers(state, MarkType.Bold)) {
                    state.toggleMark(MarkType.Bold)
                }
                ToolButton(Icons.Outlined.FormatItalic, "斜体", enabled = hasSelection, active = textBlock.covers(state, MarkType.Italic)) {
                    state.toggleMark(MarkType.Italic)
                }
                ToolButton(Icons.Outlined.FormatStrikethrough, "删除线", enabled = hasSelection, active = textBlock.covers(state, MarkType.Strike)) {
                    state.toggleMark(MarkType.Strike)
                }
                ToolButton(Icons.Outlined.Code, "行内代码", enabled = hasSelection, active = textBlock.covers(state, MarkType.Code)) {
                    state.toggleMark(MarkType.Code)
                }
                ToolButton(Icons.Outlined.Link, "链接", enabled = hasSelection) { onLink() }
                Separator()
                val listItem = block?.isListItem == true
                ToolButton(Icons.AutoMirrored.Outlined.FormatIndentIncrease, "缩进", enabled = listItem) {
                    block?.let { state.apply(BlockOps.indent(state.blocks, it.id, 1)) }
                }
                ToolButton(Icons.AutoMirrored.Outlined.FormatIndentDecrease, "取消缩进", enabled = listItem) {
                    block?.let { state.apply(BlockOps.indent(state.blocks, it.id, -1)) }
                }
                ToolButton(Icons.Outlined.ArrowUpward, "上移", enabled = block != null) {
                    block?.let { state.apply(BlockOps.move(state.blocks, it.id, -1)) }
                }
                ToolButton(Icons.Outlined.ArrowDownward, "下移", enabled = block != null) {
                    block?.let { state.apply(BlockOps.move(state.blocks, it.id, 1)) }
                }
                ToolButton(Icons.Outlined.ContentCopy, "复制块", enabled = block != null) {
                    block?.let { state.apply(BlockOps.duplicate(state.blocks, it.id)) }
                }
                ToolButton(Icons.Outlined.Delete, "删除块", enabled = block != null) {
                    block?.let { state.apply(BlockOps.delete(state.blocks, it.id)) }
                }
                Separator()
                ToolButton(Icons.Outlined.KeyboardHide, "完成") { onDone() }
            }
        }
    }
}

private fun TextBlock?.covers(state: BlockEditorState, type: MarkType): Boolean {
    if (this == null) return false
    val range = state.selection(id)
    return !range.collapsed && text.covers(type, range.min, range.max)
}

@Composable
private fun Separator() {
    VerticalDivider(Modifier.padding(horizontal = 4.dp).heightIn(max = 24.dp).width(1.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            icon,
            contentDescription = label,
            tint = when {
                !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}
