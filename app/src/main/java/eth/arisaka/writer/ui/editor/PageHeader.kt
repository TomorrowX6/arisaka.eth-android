package eth.arisaka.writer.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import eth.arisaka.writer.ui.EditorDocument
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun PageHeader(
    document: EditorDocument,
    isNew: Boolean,
    coverUploading: Boolean,
    coverError: String?,
    onChange: (EditorDocument) -> Unit,
    onPickCover: () -> Unit,
    onTitleDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Cover(document.image, coverUploading, onPickCover, onRemove = { onChange(document.copy(image = "")) })
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (document.image.isBlank()) {
                TextButton(onClick = onPickCover, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.outline)
                    Spacer(Modifier.width(6.dp))
                    Text(if (coverUploading) "封面上传中…" else "添加封面", color = colors.outline)
                }
            } else {
                Spacer(Modifier.height(16.dp))
            }
            if (coverError != null) {
                Text("封面上传失败：$coverError", style = MaterialTheme.typography.bodySmall, color = colors.error)
            }
            BasicTextField(
                value = document.title,
                onValueChange = { onChange(document.copy(title = it.replace('\n', ' '))) },
                textStyle = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onTitleDone() }),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box {
                        if (document.title.isEmpty()) {
                            Text("无标题", style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, color = colors.outlineVariant))
                        }
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            // Properties fold into one line so the text is close to the top; new posts start unfolded.
            var expanded by rememberSaveable(isNew) { mutableStateOf(isNew) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { expanded = !expanded }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起属性" else "展开属性",
                    modifier = Modifier.size(18.dp),
                    tint = colors.outline,
                )
                Spacer(Modifier.width(8.dp))
                val summary = listOf(
                    document.published,
                    document.tags.split(',', '，').map(String::trim).filter(String::isNotEmpty).joinToString(" "),
                    document.category,
                    if (document.draft) "草稿" else "公开",
                    if (document.encrypted) "已加密" else "",
                ).filter(String::isNotBlank).joinToString(" · ")
                Text(
                    if (expanded) "属性" else summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedVisibility(visible = expanded) { Properties(document, isNew, onChange) }
            HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp), color = colors.outlineVariant)
        }
    }
}

@Composable
private fun Cover(image: String, uploading: Boolean, onChange: () -> Unit, onRemove: () -> Unit) {
    if (image.isBlank()) return
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(180.dp)) {
        if (image.startsWith("http://") || image.startsWith("https://")) {
            SubcomposeAsyncImage(
                model = image,
                contentDescription = "封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(180.dp),
                error = { CoverNote("封面加载失败") },
            )
        } else {
            CoverNote("封面：$image\n（相对路径，发布后由网站解析）")
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (uploading) {
                Surface(shape = RoundedCornerShape(8.dp), color = colors.surface.copy(alpha = 0.9f)) {
                    CircularProgressIndicator(Modifier.padding(8.dp).size(16.dp), strokeWidth = 2.dp)
                }
            }
            CoverButton("更换封面", onChange)
            CoverButton("移除", onRemove)
        }
    }
}

@Composable
private fun CoverNote(text: String) {
    Box(
        Modifier.fillMaxWidth().height(180.dp).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CoverButton(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Properties(document: EditorDocument, isNew: Boolean, onChange: (EditorDocument) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Property(Icons.Outlined.CalendarToday, "发布日期") {
            Text(
                document.published.ifBlank { "空" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (document.published.isBlank()) colors.outline else colors.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { picking = true }.padding(vertical = 6.dp, horizontal = 2.dp),
            )
        }
        Property(Icons.Outlined.Sell, "标签") {
            val tags = document.tags.split(',', '，').map(String::trim).filter(String::isNotEmpty)
            var draft by remember { mutableStateOf("") }
            fun commit() {
                val tag = draft.trim().trim(',', '，')
                if (tag.isNotEmpty() && tag !in tags) onChange(document.copy(tags = (tags + tag).joinToString(", ")))
                draft = ""
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                tags.forEach { tag ->
                    InputChip(
                        selected = false,
                        onClick = {},
                        label = { Text(tag) },
                        trailingIcon = {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "移除 $tag",
                                modifier = Modifier.size(InputChipDefaults.IconSize).clickable {
                                    onChange(document.copy(tags = (tags - tag).joinToString(", ")))
                                },
                            )
                        },
                        modifier = Modifier.heightIn(max = 30.dp),
                    )
                }
                InlineField(
                    value = draft,
                    placeholder = if (tags.isEmpty()) "添加标签" else "+",
                    onValueChange = { value ->
                        if (value.endsWith(',') || value.endsWith('，')) {
                            draft = value
                            commit()
                        } else {
                            draft = value
                        }
                    },
                    imeAction = ImeAction.Done,
                    onDone = ::commit,
                    modifier = Modifier.width(96.dp).padding(vertical = 6.dp),
                )
            }
        }
        Property(Icons.Outlined.FolderOpen, "分类") {
            InlineField(document.category, "空", { onChange(document.copy(category = it.replace('\n', ' '))) })
        }
        Property(Icons.AutoMirrored.Outlined.Notes, "摘要") {
            InlineField(document.description, "空", { onChange(document.copy(description = it.replace('\n', ' '))) }, singleLine = false)
        }
        Property(Icons.Outlined.Link, "路径") {
            if (isNew) {
                InlineField(document.slug, "例如 mobile-writing", { onChange(document.copy(slug = it.trim())) })
            } else {
                Text(document.slug, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
        Property(Icons.Outlined.Visibility, "状态") {
            // A Notion-style select pill; tapping it switches between the two states.
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (document.draft) colors.surfaceContainerHighest else colors.primaryContainer,
                modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp))
                    .clickable { onChange(document.copy(draft = !document.draft)) },
            ) {
                Text(
                    if (document.draft) "草稿" else "公开",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (document.draft) colors.onSurfaceVariant else colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Property(Icons.Outlined.Lock, "加密") {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (document.encrypted) colors.primaryContainer else colors.surfaceContainerHighest,
                modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp))
                    .clickable { onChange(document.copy(encrypted = !document.encrypted)) },
            ) {
                Text(
                    if (document.encrypted) "已加密" else "未加密",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (document.encrypted) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        if (document.encrypted) {
            Property(Icons.Outlined.Key, "密码") {
                if (document.passwordEnv.isNotEmpty()) {
                    Text(
                        "环境变量 ${document.passwordEnv}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                } else {
                    var visible by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InlineField(
                            value = document.password,
                            placeholder = "添加密码",
                            onValueChange = { onChange(document.copy(password = it.replace("\n", "").replace("\r", ""))) },
                            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                            password = !visible,
                        )
                        Icon(
                            if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (visible) "隐藏密码" else "显示密码",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable { visible = !visible }.padding(8.dp),
                        )
                    }
                }
            }
            Property(Icons.AutoMirrored.Outlined.HelpOutline, "密码提示") {
                InlineField(document.passwordHint, "添加提示", { onChange(document.copy(passwordHint = it.replace('\n', ' '))) })
            }
        }
    }
    if (picking) {
        val initial = runCatching { LocalDate.parse(document.published) }.getOrNull() ?: LocalDate.now()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onChange(document.copy(published = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()))
                    }
                    picking = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("取消") } },
        ) { DatePicker(pickerState) }
    }
}

@Composable
private fun Property(icon: ImageVector, label: String, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(104.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.outline)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun InlineField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Default,
    onDone: () -> Unit = {},
    password: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val style: TextStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = style,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(
            imeAction = imeAction,
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
            autoCorrectEnabled = !password,
        ),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier,
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = colors.outline))
                inner()
            }
        },
    )
}
