package eth.arisaka.writer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditorDefaults

/** A mobile-first screen. The caller owns authentication, persistence and network effects. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriterScreen(state: WriterUiState, onAction: (WriterAction) -> Unit) {
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var sourceMode by rememberSaveable { mutableStateOf(false) }
    var editorTab by rememberSaveable { mutableIntStateOf(BODY_TAB) }
    var rawMarkdown by remember { mutableStateOf("") }
    var richBaseline by remember { mutableStateOf("") }
    var richEdited by remember { mutableStateOf(false) }
    var loadedRevision by remember { mutableIntStateOf(-1) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var showImageDialog by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var imageAlt by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var pendingOpenRevision by remember { mutableStateOf<Int?>(null) }
    var pendingDelete by remember { mutableStateOf<PostSummary?>(null) }
    val richState = rememberRichTextState()

    LaunchedEffect(state.documentRevision) {
        // A revision denotes a genuine document switch. Ordinary state updates must not reset
        // the editor, selection or undo history while the user types.
        if (loadedRevision != -1) {
            // Skip the first run so a recreated screen keeps its saved tab.
            editorTab = if (state.document.sha == null && state.document.slug.isBlank()) INFO_TAB else BODY_TAB
        }
        loadedRevision = state.documentRevision
        rawMarkdown = state.document.markdown
        richState.setMarkdown(rawMarkdown)
        richBaseline = richState.toMarkdown()
        richEdited = false
        sourceMode = false
    }
    LaunchedEffect(state.documentRevision, state.error) {
        val pending = pendingOpenRevision
        if (pending != null) {
            if (state.error != null) {
                pendingOpenRevision = null
                showEditor = false
            } else if (state.documentRevision != pending) {
                pendingOpenRevision = null
            }
        }
    }

    fun currentMarkdown(): String = when {
        sourceMode -> rawMarkdown
        richEdited -> richState.toMarkdown()
        else -> rawMarkdown // Preserve syntax the rich editor cannot round-trip.
    }

    fun currentDocument(): EditorDocument = state.document.copy(markdown = currentMarkdown())

    fun publishRichChange() {
        if (sourceMode || loadedRevision != state.documentRevision) return
        val markdown = richState.toMarkdown()
        if (markdown == richBaseline) return
        richBaseline = markdown
        richEdited = true
        rawMarkdown = markdown
        onAction(WriterAction.UpdateDocument(state.document.copy(markdown = markdown)))
    }

    LaunchedEffect(richState.annotatedString, state.documentRevision, sourceMode) {
        publishRichChange()
    }

    val changeDocument: (EditorDocument) -> Unit = { changed ->
        onAction(WriterAction.UpdateDocument(changed.copy(markdown = currentMarkdown())))
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showEditor) "写作" else "arisaka.eth",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (showEditor) {
                            TextButton(onClick = { showEditor = false }) { Text("返回") }
                        }
                    },
                    actions = {
                        if (state.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        if (showEditor) {
                            val openSha = state.document.sha
                            if (openSha != null && pendingOpenRevision == null) {
                                IconButton(
                                    onClick = {
                                        pendingDelete = PostSummary(state.document.slug, state.document.title, sha = openSha)
                                    },
                                    enabled = !state.busy,
                                ) { Icon(Icons.Outlined.Delete, contentDescription = "删除") }
                            }
                            if (editorTab == BODY_TAB) {
                                TextButton(
                                    onClick = {
                                        if (sourceMode) {
                                            richState.setMarkdown(rawMarkdown)
                                            richBaseline = richState.toMarkdown()
                                            richEdited = false
                                        } else if (richEdited) {
                                            rawMarkdown = richState.toMarkdown()
                                        }
                                        sourceMode = !sourceMode
                                    },
                                    enabled = pendingOpenRevision == null,
                                ) { Text(if (sourceMode) "富文本" else "源码") }
                            }
                            Button(
                                onClick = {
                                    if (state.document.slug.isBlank() || state.document.title.isBlank()) editorTab = INFO_TAB
                                    onAction(WriterAction.Save(currentDocument()))
                                },
                                enabled = !state.busy && pendingOpenRevision == null && state.account != null,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                modifier = Modifier.padding(end = 12.dp),
                            ) { Text("保存") }
                        } else if (state.account != null) {
                            TextButton(
                                onClick = { onAction(WriterAction.RefreshPosts) },
                                enabled = !state.busy,
                                modifier = Modifier.padding(end = 8.dp),
                            ) { Text("刷新") }
                        }
                    },
                )
                if (showEditor && pendingOpenRevision == null) {
                    PrimaryTabRow(selectedTabIndex = editorTab) {
                        Tab(selected = editorTab == BODY_TAB, onClick = { editorTab = BODY_TAB }, text = { Text("正文") })
                        Tab(selected = editorTab == INFO_TAB, onClick = { editorTab = INFO_TAB }, text = { Text("信息") })
                    }
                }
            }
        },
        bottomBar = {
            if (showEditor && pendingOpenRevision == null && editorTab == BODY_TAB && !sourceMode) {
                FormatBar(
                    state = richState,
                    onChange = ::publishRichChange,
                    onLink = {
                        val selection = richState.selection
                        linkText = if (selection.collapsed) "" else
                            richState.annotatedString.text.substring(selection.min, selection.max)
                        linkUrl = richState.selectedLinkUrl ?: ""
                        showLinkDialog = true
                    },
                    onImage = {
                        imageAlt = ""
                        imageUrl = ""
                        showImageDialog = true
                    },
                )
            }
        },
        floatingActionButton = {
            if (!showEditor && state.account != null) {
                FloatingActionButton(
                    onClick = {
                        pendingOpenRevision = state.documentRevision
                        onAction(WriterAction.NewPost)
                        showEditor = true
                    },
                ) { Text("＋", style = MaterialTheme.typography.headlineSmall) }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                showEditor && pendingOpenRevision != null -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Feedback(state)
                    }
                }
                showEditor && editorTab == INFO_TAB -> InfoPage(
                    state = state,
                    onDocumentChange = changeDocument,
                )
                showEditor -> BodyPage(
                    state = state,
                    sourceMode = sourceMode,
                    rawMarkdown = rawMarkdown,
                    richState = richState,
                    onMarkdownChange = { markdown ->
                        rawMarkdown = markdown
                        onAction(WriterAction.UpdateDocument(state.document.copy(markdown = markdown)))
                    },
                )
                state.account == null -> ConnectionPage(
                    state = state,
                    onAction = onAction,
                )
                else -> LibraryPage(
                    state = state,
                    onAction = onAction,
                    onContinueDraft = { showEditor = true },
                    onOpen = { slug ->
                        pendingOpenRevision = state.documentRevision
                        onAction(WriterAction.OpenPost(slug))
                        showEditor = true
                    },
                    onDelete = { post -> pendingDelete = post },
                )
            }
        }
    }

    pendingDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除文章？") },
            text = { Text(post.title?.takeIf(String::isNotBlank) ?: post.slug) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sha = post.sha
                        pendingDelete = null
                        if (sha != null) {
                            showEditor = false
                            onAction(WriterAction.DeletePost(post.slug, sha))
                        }
                    },
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text("插入链接") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (richState.selection.collapsed) {
                        OutlinedTextField(
                            value = linkText,
                            onValueChange = { linkText = it },
                            label = { Text("显示文字") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = linkUrl,
                        onValueChange = { linkUrl = it },
                        label = { Text("链接地址") },
                        placeholder = { Text("https://") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = linkUrl.trim()
                        when {
                            richState.isLink -> richState.updateLink(url)
                            !richState.selection.collapsed -> richState.addLinkToSelection(url)
                            else -> richState.addLink(linkText.ifBlank { url }, url)
                        }
                        publishRichChange()
                        showLinkDialog = false
                    },
                    enabled = linkUrl.trim().isNotEmpty(),
                ) { Text("插入") }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) { Text("取消") }
            },
        )
    }

    if (showImageDialog) {
        AlertDialog(
            onDismissRequest = { showImageDialog = false },
            title = { Text("插入图片") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = imageUrl,
                        onValueChange = { imageUrl = it },
                        label = { Text("图片地址") },
                        placeholder = { Text("https://") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = imageAlt,
                        onValueChange = { imageAlt = it },
                        label = { Text("替代文字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val alt = imageAlt.replace("[", "\\[").replace("]", "\\]")
                        val url = imageUrl.trim().replace(" ", "%20")
                        richState.insertMarkdownAfterSelection("![$alt]($url)")
                        publishRichChange()
                        showImageDialog = false
                    },
                    enabled = imageUrl.trim().isNotEmpty(),
                ) { Text("插入") }
            },
            dismissButton = {
                TextButton(onClick = { showImageDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ConnectionPage(
    state: WriterUiState,
    onAction: (WriterAction) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(44.dp))
        Text("Arisaka Writer", style = MaterialTheme.typography.headlineLarge)
        Feedback(state)
        if (state.deviceAuth == null) {
            Button(
                onClick = { onAction(WriterAction.StartLogin) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("使用 GitHub 登录") }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(24.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        state.deviceAuth.userCode,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Button(
                onClick = { onAction(WriterAction.OpenVerification) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("打开 GitHub") }
        }
    }
}

@Composable
private fun LibraryPage(
    state: WriterUiState,
    onAction: (WriterAction) -> Unit,
    onContinueDraft: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (PostSummary) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "@${state.account}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { onAction(WriterAction.Logout) },
                        enabled = !state.busy,
                    ) { Text("退出") }
                }
                Feedback(state)
                if (state.document.hasEditableContent()) {
                    OutlinedButton(
                        onClick = onContinueDraft,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("继续编辑") }
                }
                HorizontalDivider()
            }
        }
        if (state.posts.isEmpty()) {
            item {
                Text(
                    "暂无文章",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.posts, key = { it.slug }) { post ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(post.slug) },
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                post.title?.takeIf(String::isNotBlank) ?: post.slug,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    post.slug,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (post.draft == true) {
                                    Text(
                                        "草稿",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { onOpen(post.slug) }, enabled = !state.busy) {
                            Icon(Icons.Outlined.Edit, contentDescription = "编辑")
                        }
                        IconButton(onClick = { onDelete(post) }, enabled = !state.busy && post.sha != null) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "删除",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPage(
    state: WriterUiState,
    onDocumentChange: (EditorDocument) -> Unit,
) {
    val document = state.document
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Feedback(state)
        OutlinedTextField(
            value = document.title,
            onValueChange = { onDocumentChange(document.copy(title = it)) },
            label = { Text("标题") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = document.slug,
            onValueChange = { onDocumentChange(document.copy(slug = it)) },
            label = { Text("路径") },
            placeholder = { Text("mobile-writing") },
            readOnly = document.sha != null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = document.published,
            onValueChange = { onDocumentChange(document.copy(published = it)) },
            label = { Text("发布日期") },
            placeholder = { Text("YYYY-MM-DD") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = document.description,
            onValueChange = { onDocumentChange(document.copy(description = it)) },
            label = { Text("摘要") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = document.tags,
            onValueChange = { onDocumentChange(document.copy(tags = it)) },
            label = { Text("标签") },
            placeholder = { Text("标签1, 标签2") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = document.category,
            onValueChange = { onDocumentChange(document.copy(category = it)) },
            label = { Text("分类") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("草稿", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = document.draft,
                    onCheckedChange = { onDocumentChange(document.copy(draft = it)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BodyPage(
    state: WriterUiState,
    sourceMode: Boolean,
    rawMarkdown: String,
    richState: RichTextState,
    onMarkdownChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (state.error != null || state.message != null) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { Feedback(state) }
        }
        val editorModifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 4.dp)
        if (sourceMode) {
            TextField(
                value = rawMarkdown,
                onValueChange = onMarkdownChange,
                placeholder = { Text("Markdown") },
                textStyle = MaterialTheme.typography.bodyMedium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = editorModifier,
            )
        } else {
            RichTextEditor(
                state = richState,
                placeholder = { Text("正文") },
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = RichTextEditorDefaults.richTextEditorColors(
                    containerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = editorModifier,
            )
        }
    }
}

@Composable
private fun FormatBar(
    state: RichTextState,
    onChange: () -> Unit,
    onLink: () -> Unit,
    onImage: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormatButton("B", state.currentSpanStyle.fontWeight == FontWeight.Bold) {
                state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)); onChange()
            }
            FormatButton("I", state.currentSpanStyle.fontStyle == FontStyle.Italic) {
                state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic)); onChange()
            }
            FormatButton("H1", state.currentHeadingStyle == HeadingStyle.H1) {
                state.setHeadingStyle(if (state.currentHeadingStyle == HeadingStyle.H1) HeadingStyle.Normal else HeadingStyle.H1)
                onChange()
            }
            FormatButton("H2", state.currentHeadingStyle == HeadingStyle.H2) {
                state.setHeadingStyle(if (state.currentHeadingStyle == HeadingStyle.H2) HeadingStyle.Normal else HeadingStyle.H2)
                onChange()
            }
            FormatButton("• 列表", state.isUnorderedList) {
                state.toggleUnorderedList(); onChange()
            }
            FormatButton("1. 列表", state.isOrderedList) {
                state.toggleOrderedList(); onChange()
            }
            FormatButton("链接") { onLink() }
            FormatButton("图片") { onImage() }
            FormatButton("撤销", enabled = state.history.canUndo) {
                state.history.undo(); onChange()
            }
            FormatButton("重做", enabled = state.history.canRedo) {
                state.history.redo(); onChange()
            }
        }
    }
}

@Composable
private fun FormatButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (selected) {
        FilledTonalButton(onClick = onClick, enabled = enabled) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled) { Text(label) }
    }
}

@Composable
private fun Feedback(state: WriterUiState) {
    val text = state.error ?: state.message ?: return
    val isError = state.error != null
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(18.dp),
    ) {
        Text(
            text,
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

private const val BODY_TAB = 0
private const val INFO_TAB = 1

private fun EditorDocument.hasEditableContent(): Boolean =
    slug.isNotBlank() || title.isNotBlank() || description.isNotBlank() ||
        tags.isNotBlank() || category.isNotBlank() || markdown.isNotBlank() || sha != null
