package eth.arisaka.writer.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.isListItem

/** Which block list the toolbar is showing above the keyboard. */
enum class ToolbarPanel { Insert, TurnInto }

// Monochrome outlined icons like the rest of the toolbar; emoji would bring their own colours and style.
private val typeIcons: Map<BlockType, ImageVector> = mapOf(
    BlockType.Text to Icons.Outlined.TextFields,
    BlockType.Bullet to Icons.AutoMirrored.Outlined.FormatListBulleted,
    BlockType.Numbered to Icons.Outlined.FormatListNumbered,
    BlockType.Todo to Icons.Outlined.CheckBox,
    BlockType.Quote to Icons.Outlined.FormatQuote,
    BlockType.Callout to Icons.Outlined.Lightbulb,
    BlockType.Code to Icons.Outlined.Code,
    BlockType.Divider to Icons.Outlined.HorizontalRule,
    BlockType.Image to Icons.Outlined.Image,
    BlockType.Math to Icons.Outlined.Functions,
    BlockType.Markdown to Icons.Outlined.DataObject,
)

private val headingLabels = mapOf(BlockType.Heading1 to "H1", BlockType.Heading2 to "H2", BlockType.Heading3 to "H3")

/**
 * Block types in one row above the keyboard, so the page stays visible while choosing. With [highlightFirst]
 * the first card is marked: that is the one Enter picks from the `/` menu.
 */
@Composable
fun BlockTypeStrip(
    title: String,
    types: List<BlockType>,
    highlightFirst: Boolean,
    onChoose: (BlockType) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, tonalElevation = 3.dp) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭$title") }
                if (types.isEmpty()) {
                    Text("没有匹配的块", style = MaterialTheme.typography.bodyMedium, color = colors.outline)
                }
                types.forEachIndexed { index, type ->
                    val marked = highlightFirst && index == 0
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onChoose(type) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .widthIn(min = 52.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (marked) colors.primaryContainer else colors.surface,
                            border = if (marked) BorderStroke(1.dp, colors.primary) else null,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val icon = typeIcons[type]
                                if (icon != null) {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.onSurface)
                                } else {
                                    Text(headingLabels[type].orEmpty(), style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                                }
                            }
                        }
                        Text(
                            type.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 3.dp),
                        )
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
