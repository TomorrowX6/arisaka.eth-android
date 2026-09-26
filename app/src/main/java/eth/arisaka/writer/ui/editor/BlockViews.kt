package eth.arisaka.writer.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import eth.arisaka.writer.data.markdown.Block
import eth.arisaka.writer.data.markdown.CodeBlock
import eth.arisaka.writer.data.markdown.DividerBlock
import eth.arisaka.writer.data.markdown.ImageBlock
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.MarkdownBlock
import eth.arisaka.writer.data.markdown.MarkdownBlocks
import eth.arisaka.writer.data.markdown.MathBlock
import eth.arisaka.writer.data.markdown.StyledText
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.data.markdown.TextKind
import eth.arisaka.writer.ui.CodeFont
import eth.arisaka.writer.ui.NO_LIGATURES

private val bullets = listOf("•", "◦", "▪")

/** Colours and icons of the site's admonition types. */
internal data class CalloutLook(val icon: ImageVector, val label: String, val tint: Color)

internal val calloutLooks = mapOf(
    "note" to CalloutLook(Icons.Outlined.Info, "注意", Color(0xFF3B82F6)),
    "tip" to CalloutLook(Icons.Outlined.Lightbulb, "提示", Color(0xFF10B981)),
    "important" to CalloutLook(Icons.Outlined.NewReleases, "重要", Color(0xFF8B5CF6)),
    "warning" to CalloutLook(Icons.Outlined.WarningAmber, "警告", Color(0xFFF59E0B)),
    "caution" to CalloutLook(Icons.Outlined.Report, "危险", Color(0xFFEF4444)),
)

@Composable
internal fun BlockView(
    block: Block,
    state: BlockEditorState,
    number: Int?,
    onRetryUpload: (Long) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val pending = state.pendingCaret
    LaunchedEffect(pending) {
        if (pending?.blockId == block.id) {
            focusRequester.requestFocus()
            state.pendingCaret = null
        }
    }
    val selected = state.focusedId == block.id
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
    when (block) {
        is TextBlock -> TextBlockView(block, state, number, focusRequester, modifier)
        is CodeBlock -> CodeBlockView(block, state, focusRequester, modifier)
        is MathBlock -> SourceBlockView(block, state, "公式 · TeX", focusRequester, modifier)
        is MarkdownBlock -> SourceBlockView(block, state, "Markdown", focusRequester, modifier)
        is ImageBlock -> ImageBlockView(block, state, selected, focusRequester, onRetryUpload, modifier)
        is DividerBlock -> SelectableBlock(block, state, selected, focusRequester, modifier) {
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun TextBlockView(
    block: TextBlock,
    state: BlockEditorState,
    number: Int?,
    focusRequester: FocusRequester,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val base = typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 27.sp)
    val style = when {
        block.kind == TextKind.Heading && block.level == 1 -> typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
        block.kind == TextKind.Heading && block.level == 2 -> typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
        block.kind == TextKind.Heading && block.level == 3 -> typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
        block.kind == TextKind.Heading -> typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        else -> base
    }.copy(color = colors.onSurface)
    val placeholder = when (block.kind) {
        TextKind.Heading -> "标题 ${block.level}"
        TextKind.Bullet, TextKind.Numbered -> "列表"
        TextKind.Todo -> "待办事项"
        TextKind.Quote -> "引用"
        TextKind.Callout -> "提示内容"
        TextKind.Paragraph -> "输入文字，或输入 / 选择块"
    }
    var focused by remember { mutableStateOf(false) }
    val done = block.kind == TextKind.Todo && block.checked
    val transformation = remember(block.text, done, colors) {
        MarkTransformation(block.text, link = colors.primary, code = colors.surfaceContainerHighest, done = done, dim = colors.outline)
    }
    val topPadding = when {
        block.kind == TextKind.Heading && block.level <= 2 -> 18.dp
        block.kind == TextKind.Heading -> 12.dp
        else -> 2.dp
    }
    val field: @Composable (Modifier) -> Unit = { fieldModifier ->
        BasicTextField(
            value = state.field(block),
            onValueChange = { state.onTextFieldChange(block.id, it) },
            textStyle = style,
            visualTransformation = transformation,
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = fieldModifier
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) state.focusedId = block.id
                },
            decorationBox = { inner ->
                Box {
                    val showPlaceholder = block.text.text.isEmpty() && (focused || block.kind == TextKind.Heading)
                    if (showPlaceholder) Text(placeholder, style = style.copy(color = colors.outline))
                    inner()
                }
            },
        )
    }
    val indent = (block.indent * 24).dp
    val look = calloutLooks[block.callout] ?: calloutLooks.getValue("note")
    val shape = when (block.kind) {
        TextKind.Callout -> Modifier.clip(RoundedCornerShape(10.dp)).background(look.tint.copy(alpha = 0.12f)).padding(12.dp)
        TextKind.Quote -> Modifier.height(IntrinsicSize.Min)
        TextKind.Bullet, TextKind.Numbered, TextKind.Todo -> Modifier.padding(start = indent)
        else -> Modifier
    }
    // One layout for every kind, with the field always in the same place: turning a paragraph into a list
    // item must not replace the focused text field.
    Row(modifier.padding(top = topPadding, bottom = 2.dp).then(shape), verticalAlignment = Alignment.Top) {
        when (block.kind) {
            TextKind.Bullet, TextKind.Numbered, TextKind.Todo -> Box(
                Modifier.width(32.dp).heightIn(min = 27.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                when (block.kind) {
                    TextKind.Todo -> Checkbox(
                        checked = block.checked,
                        onCheckedChange = { checked -> state.update(block.id) { (it as TextBlock).copy(checked = checked, raw = null) } },
                        modifier = Modifier.size(24.dp),
                    )
                    TextKind.Numbered -> Text("${number ?: 1}.", style = base.copy(color = colors.onSurfaceVariant))
                    else -> Text(bullets[block.indent % bullets.size], style = base.copy(color = colors.onSurfaceVariant))
                }
            }
            TextKind.Quote -> {
                Box(Modifier.width(3.dp).fillMaxHeight().background(colors.onSurface))
                Spacer(Modifier.width(14.dp))
            }
            TextKind.Callout -> {
                Icon(
                    look.icon,
                    contentDescription = "${look.label}，点按切换类型",
                    tint = look.tint,
                    modifier = Modifier.padding(top = 3.dp).size(20.dp).clickable {
                        // Tapping the icon cycles through the callout types the site supports.
                        val types = MarkdownBlocks.calloutTypes
                        val next = types[(types.indexOf(block.callout) + 1) % types.size]
                        state.update(block.id) { (it as TextBlock).copy(callout = next, raw = null) }
                    },
                )
                Spacer(Modifier.width(10.dp))
            }
            else -> Unit
        }
        field(Modifier.weight(1f))
    }
}

/** Draws the block's styles over its plain text; the sentinel in front shifts every range by one. */
private class MarkTransformation(
    private val styled: StyledText,
    private val link: Color,
    private val code: Color,
    private val done: Boolean,
    private val dim: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val builder = AnnotatedString.Builder(text.text)
        styled.marks.forEach { mark ->
            val start = mark.start + 1
            val end = mark.end + 1
            if (end > text.length) return@forEach
            val style = when (mark.type) {
                MarkType.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
                MarkType.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
                MarkType.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                MarkType.Code -> SpanStyle(fontFamily = CodeFont, fontFeatureSettings = NO_LIGATURES, background = code, fontSize = 15.sp)
                MarkType.Link -> SpanStyle(color = link, textDecoration = TextDecoration.Underline)
            }
            builder.addStyle(style, start, end)
        }
        if (done) builder.addStyle(SpanStyle(color = dim, textDecoration = TextDecoration.LineThrough), 0, text.length)
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

@Composable
private fun CodeBlockView(block: CodeBlock, state: BlockEditorState, focusRequester: FocusRequester, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.padding(vertical = 6.dp), color = colors.surfaceContainer, shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            BasicTextField(
                value = block.language,
                onValueChange = { language ->
                    val rest = block.info.substringAfter(' ', "").let { if (it.isEmpty()) "" else " $it" }
                    val clean = language.filterNot { it.isWhitespace() || it == '`' }
                    state.update(block.id) { (it as CodeBlock).copy(info = clean + rest, raw = null) }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.labelMedium.copy(color = colors.onSurfaceVariant),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { inner ->
                    Box {
                        if (block.language.isEmpty()) Text("语言", style = MaterialTheme.typography.labelMedium.copy(color = colors.outline))
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(6.dp))
            // Code keeps its lines: long ones scroll sideways instead of wrapping, so aligned text stays aligned.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                BasicTextField(
                    value = state.field(block),
                    onValueChange = { state.onSourceFieldChange(block.id, it) },
                    textStyle = TextStyle(fontFamily = CodeFont, fontFeatureSettings = NO_LIGATURES, fontSize = 13.sp, lineHeight = 20.sp, color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                        .widthIn(min = maxWidth)
                        .heightIn(min = 24.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged { if (it.isFocused) state.focusedId = block.id },
                )
            }
        }
    }
}

@Composable
private fun SourceBlockView(block: Block, state: BlockEditorState, label: String, focusRequester: FocusRequester, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(vertical = 6.dp)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.outline)
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = state.field(block),
            onValueChange = { state.onSourceFieldChange(block.id, it) },
            textStyle = TextStyle(fontFamily = CodeFont, fontFeatureSettings = NO_LIGATURES, fontSize = 13.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) state.focusedId = block.id },
        )
    }
}

@Composable
private fun SelectableBlock(
    block: Block,
    state: BlockEditorState,
    selected: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) state.focusedId = block.id }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                focusRequester.requestFocus()
            },
    ) { content() }
}

@Composable
private fun ImageBlockView(
    block: ImageBlock,
    state: BlockEditorState,
    selected: Boolean,
    focusRequester: FocusRequester,
    onRetryUpload: (Long) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val upload = state.uploads[block.id]
    Column(modifier.padding(vertical = 6.dp)) {
        SelectableBlock(block, state, selected, focusRequester, Modifier.fillMaxWidth()) {
            Box(Modifier.padding(if (selected) 4.dp else 0.dp)) {
                SubcomposeAsyncImage(
                    model = upload?.uri ?: block.url,
                    contentDescription = block.alt.ifBlank { null },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                    loading = { ImagePlaceholder("加载中…") },
                    error = { ImagePlaceholder(if (block.url.isBlank()) "未选择图片" else "无法加载：${block.url}") },
                )
                if (upload != null) {
                    Surface(Modifier.align(Alignment.Center), color = colors.surface.copy(alpha = 0.88f), shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (upload.error == null) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("压缩并上传中…", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Text(upload.error, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                                TextButton(onClick = { onRetryUpload(block.id) }) { Text("重试") }
                            }
                        }
                    }
                }
            }
        }
        BasicTextField(
            value = block.alt,
            onValueChange = { alt -> state.update(block.id) { (it as ImageBlock).copy(alt = alt.replace('\n', ' '), raw = null) } },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.onSurfaceVariant, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (block.alt.isEmpty() && selected) {
                        Text("添加图片说明", style = MaterialTheme.typography.bodySmall, color = colors.outline)
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun ImagePlaceholder(text: String) {
    Box(
        Modifier.fillMaxWidth().height(160.dp).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
            maxLines = 3,
        )
    }
}
