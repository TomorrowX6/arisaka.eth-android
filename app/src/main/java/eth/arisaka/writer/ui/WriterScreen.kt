package eth.arisaka.writer.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eth.arisaka.writer.data.ApiException
import eth.arisaka.writer.ui.editor.BlockEditorPage
import eth.arisaka.writer.ui.editor.BlockEditorState
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** A mobile-first, Notion-style writing app. The caller owns authentication, persistence and network effects. */
@Composable
fun WriterScreen(
    state: WriterUiState,
    onAction: (WriterAction) -> Unit,
    onUploadImage: suspend (Uri) -> String,
) {
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var pendingOpenRevision by remember { mutableStateOf<Int?>(null) }
    var pendingDelete by remember { mutableStateOf<PostSummary?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(state.documentRevision, state.error) {
        val pending = pendingOpenRevision ?: return@LaunchedEffect
        if (state.error != null) {
            pendingOpenRevision = null
            showEditor = false
        } else if (state.documentRevision != pending) {
            pendingOpenRevision = null
        }
    }

    when {
        showEditor -> EditorScreen(
            state = state,
            loading = pendingOpenRevision != null,
            onAction = onAction,
            onUploadImage = onUploadImage,
            onBack = { showEditor = false },
            onDiscard = { confirmDiscard = true },
            onDelete = { pendingDelete = it },
        )
        state.account == null -> ConnectionScreen(state, onAction)
        else -> LibraryScreen(
            state = state,
            onAction = onAction,
            onContinue = {
                pendingOpenRevision = null
                onAction(WriterAction.ClearFeedback)
                showEditor = true
            },
            // With unsaved changes the ViewModel refuses to switch documents and explains why; the list stays,
            // instead of an editor that would wait for a document that never comes.
            onOpen = { slug ->
                if (!state.dirty) {
                    pendingOpenRevision = state.documentRevision
                    showEditor = true
                }
                onAction(WriterAction.OpenPost(slug))
            },
            onNew = {
                if (!state.dirty) {
                    pendingOpenRevision = state.documentRevision
                    showEditor = true
                }
                onAction(WriterAction.NewPost)
            },
            onDiscard = { confirmDiscard = true },
            onDelete = { pendingDelete = it },
        )
    }

    // Discarding cannot be undone, so it always asks first.
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃修改？") },
            text = { Text("未保存的修改会被丢弃，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onAction(WriterAction.DiscardChanges)
                }) { Text("放弃", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("取消") } },
        )
    }

    pendingDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除文章？") },
            text = { Text("“${post.title?.takeIf(String::isNotBlank) ?: post.slug}”会从 GitHub 仓库中删除。") },
            confirmButton = {
                TextButton(onClick = {
                    val sha = post.sha
                    pendingDelete = null
                    if (sha != null) {
                        showEditor = false
                        onAction(WriterAction.DeletePost(post.slug, sha))
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(
    state: WriterUiState,
    loading: Boolean,
    onAction: (WriterAction) -> Unit,
    onUploadImage: suspend (Uri) -> String,
    onBack: () -> Unit,
    onDiscard: () -> Unit,
    onDelete: (PostSummary) -> Unit,
) {
    val revision = state.documentRevision
    var generation by remember(revision) { mutableIntStateOf(0) }
    var seed by remember(revision) { mutableStateOf<String?>(null) }
    var sourceMode by remember(revision) { mutableStateOf(false) }
    var sourceText by remember(revision) { mutableStateOf(state.document.markdown) }
    val editor = remember(revision, generation) { BlockEditorState(seed ?: state.document.markdown) }
    var published by remember(revision) { mutableStateOf(state.document.markdown) }
    val latestDocument by rememberUpdatedState(state.document)
    var menu by remember { mutableStateOf(false) }

    fun currentMarkdown(): String = if (sourceMode) sourceText else editor.markdown()

    fun publish() {
        val markdown = currentMarkdown()
        if (markdown == published) return
        published = markdown
        onAction(WriterAction.UpdateDocument(latestDocument.copy(markdown = markdown)))
    }

    fun change(document: EditorDocument) {
        published = currentMarkdown()
        onAction(WriterAction.UpdateDocument(document.copy(markdown = published)))
    }

    LaunchedEffect(editor) {
        snapshotFlow { editor.blocks }.drop(1).collectLatest {
            delay(250)
            publish()
        }
    }

    BackHandler {
        publish()
        onBack()
    }

    val document = state.document
    val status = when {
        state.busy -> "正在同步…"
        state.dirty -> "有未保存的修改"
        document.sha != null -> "已与 GitHub 同步"
        else -> "新文章"
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = { publish(); onBack() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(
                            document.title.ifBlank { "无标题" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    if (state.busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(4.dp))
                    }
                    Box {
                        IconButton(onClick = { menu = true }, enabled = !loading) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (sourceMode) "切换到块编辑" else "查看 Markdown 源码") },
                                onClick = {
                                    menu = false
                                    if (sourceMode) {
                                        publish()
                                        seed = sourceText
                                        sourceMode = false
                                        generation++
                                    } else {
                                        sourceText = editor.markdown()
                                        sourceMode = true
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("放弃修改") },
                                enabled = state.dirty && !state.busy,
                                onClick = {
                                    menu = false
                                    onDiscard()
                                },
                            )
                            val sha = document.sha
                            if (sha != null) {
                                DropdownMenuItem(
                                    text = { Text("删除文章", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menu = false
                                        onDelete(PostSummary(document.slug, document.title, sha = sha))
                                    },
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            publish()
                            onAction(WriterAction.Save(latestDocument.copy(markdown = currentMarkdown())))
                        },
                        enabled = !state.busy && !loading && state.account != null,
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        modifier = Modifier.padding(end = 10.dp),
                    ) { Text("保存") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Feedback(state)
                }
                sourceMode -> Column(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(horizontal = 16.dp)) { Feedback(state) }
                    BasicTextField(
                        value = sourceText,
                        onValueChange = {
                            sourceText = it
                            publish()
                        },
                        textStyle = TextStyle(
                            fontFamily = CodeFont,
                            fontFeatureSettings = NO_LIGATURES,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
                else -> BlockEditorPage(
                    state = editor,
                    document = document,
                    isNew = document.sha == null,
                    feedback = { Feedback(state) },
                    onDocumentChange = ::change,
                    onCoverChange = { url -> change(latestDocument.copy(image = url)) },
                    onUploadImage = onUploadImage,
                    uploadErrorText = ::uploadErrorText,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryScreen(
    state: WriterUiState,
    onAction: (WriterAction) -> Unit,
    onContinue: () -> Unit,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onDiscard: () -> Unit,
    onDelete: (PostSummary) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var accountMenu by remember { mutableStateOf(false) }
    val posts = state.posts
        .filter { post ->
            query.isBlank() || listOfNotNull(post.title, post.slug).any { it.contains(query.trim(), ignoreCase = true) }
        }
        .sortedByDescending { it.date.orEmpty() }

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(30.dp).background(colors.primaryContainer, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Text("A", fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("arisaka.eth", style = MaterialTheme.typography.titleMedium)
                            Text("@${state.account}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    IconButton(onClick = { onAction(WriterAction.RefreshPosts) }, enabled = !state.busy) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                    Box {
                        IconButton(onClick = { accountMenu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "账号") }
                        DropdownMenu(expanded = accountMenu, onDismissRequest = { accountMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("退出登录") },
                                enabled = !state.busy,
                                onClick = {
                                    accountMenu = false
                                    onAction(WriterAction.Logout)
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNew,
                icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                text = { Text("新建") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        ) {
            item {
                Surface(
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.outline, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                Box {
                                    if (query.isEmpty()) Text("搜索文章", style = MaterialTheme.typography.bodyLarge, color = colors.outline)
                                    inner()
                                }
                            },
                        )
                    }
                }
            }
            item { Box(Modifier.padding(bottom = 8.dp)) { Feedback(state) } }
            // Opening or creating another post is refused while there are unsaved changes, so whenever there
            // are some this card offers a way back to them or out of them.
            if (state.dirty) {
                item {
                    Surface(
                        color = colors.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("有未保存的修改", style = MaterialTheme.typography.titleSmall, color = colors.onSecondaryContainer)
                            Text(
                                state.document.title.ifBlank { state.document.slug.ifBlank { "新文章" } },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = onContinue) { Text("继续编辑") }
                                OutlinedButton(onClick = onDiscard, enabled = !state.busy) { Text("放弃修改") }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "文章 · ${state.posts.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 6.dp),
                )
            }
            if (posts.isEmpty()) {
                item {
                    Text(
                        if (query.isBlank()) "暂无文章" else "没有匹配的文章",
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            items(posts, key = { it.slug }) { post ->
                var postMenu by remember { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                enabled = !state.busy,
                                onClick = { onOpen(post.slug) },
                                onLongClick = { postMenu = true },
                            )
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (post.encrypted == true) Icons.Outlined.Lock else Icons.Outlined.Description,
                            contentDescription = if (post.encrypted == true) "已加密" else null,
                            tint = if (post.encrypted == true) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                post.title?.takeIf(String::isNotBlank) ?: post.slug,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(post.date, post.slug).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (post.draft == true) {
                            Surface(color = colors.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    "草稿",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    DropdownMenu(expanded = postMenu, onDismissRequest = { postMenu = false }) {
                        DropdownMenuItem(text = { Text("打开") }, onClick = { postMenu = false; onOpen(post.slug) })
                        DropdownMenuItem(
                            text = { Text("删除", color = colors.error) },
                            enabled = post.sha != null,
                            onClick = { postMenu = false; onDelete(post) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionScreen(state: WriterUiState, onAction: (WriterAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Scaffold(containerColor = colors.surface) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(28.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(56.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.EditNote, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.height(20.dp))
            Text("Arisaka Writer", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            Text("在手机上为 arisaka.eth 写作，保存即提交到 GitHub。", color = colors.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Feedback(state)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onAction(WriterAction.StartLogin) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text("使用 GitHub 登录") }
        }
    }
}

@Composable
private fun Feedback(state: WriterUiState) {
    val text = state.error ?: state.message ?: return
    val isError = state.error != null
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(
            text,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

private fun uploadErrorText(error: Exception): String = when (error) {
    is ApiException -> when (error.status) {
        401 -> "登录已失效，请重新登录"
        403 -> "没有上传权限"
        413 -> "图片太大"
        415 -> "不支持的图片格式"
        else -> "上传失败（${error.status}${error.code?.let { "/$it" } ?: ""}）"
    }
    is IOException -> error.message ?: "网络错误"
    else -> error.message ?: "上传失败"
}
