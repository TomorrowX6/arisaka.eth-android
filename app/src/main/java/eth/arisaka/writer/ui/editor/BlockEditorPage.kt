package eth.arisaka.writer.ui.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import eth.arisaka.writer.data.markdown.ImageBlock
import eth.arisaka.writer.data.markdown.MarkType
import eth.arisaka.writer.data.markdown.MarkdownBlocks
import eth.arisaka.writer.data.markdown.TextBlock
import eth.arisaka.writer.ui.EditorDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private sealed interface PickTarget {
    data object Cover : PickTarget
    data class Block(val id: Long) : PickTarget
}

@Composable
fun BlockEditorPage(
    state: BlockEditorState,
    document: EditorDocument,
    isNew: Boolean,
    feedback: @Composable () -> Unit,
    onDocumentChange: (EditorDocument) -> Unit,
    onCoverChange: (String) -> Unit,
    onUploadImage: suspend (Uri) -> String,
    uploadErrorText: (Exception) -> String,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val latestCoverChange by rememberUpdatedState(onCoverChange)
    var panel by remember { mutableStateOf<ToolbarPanel?>(null) }
    var linkDialog by remember { mutableStateOf<String?>(null) }
    var coverUploading by remember { mutableStateOf(false) }
    var coverError by remember { mutableStateOf<String?>(null) }
    var pickTarget by remember { mutableStateOf<PickTarget?>(null) }
    val uris = remember { mutableMapOf<Long, Uri>() }

    fun upload(id: Long, uri: Uri) {
        uris[id] = uri
        state.uploads[id] = ImageUpload(uri)
        scope.launch {
            try {
                state.imageUploaded(id, onUploadImage(uri))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.imageFailed(id, uploadErrorText(error))
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        when (val target = pickTarget) {
            PickTarget.Cover -> if (uri != null) {
                coverUploading = true
                coverError = null
                scope.launch {
                    try {
                        latestCoverChange(onUploadImage(uri))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        coverError = uploadErrorText(error)
                    } finally {
                        coverUploading = false
                    }
                }
            }
            is PickTarget.Block -> if (uri != null) {
                upload(target.id, uri)
            } else {
                // Cancelled: an image block that never got a picture is removed again.
                val block = state.blocks.firstOrNull { it.id == target.id } as? ImageBlock
                if (block != null && block.url.isBlank()) state.apply(BlockOps.delete(state.blocks, block.id))
            }
            null -> Unit
        }
        pickTarget = null
    }

    fun pick(target: PickTarget) {
        pickTarget = target
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun afterChoosing(type: BlockType, id: Long?) {
        panel = null
        if (type == BlockType.Image && id != null) pick(PickTarget.Block(id))
    }

    LaunchedEffect(state.pendingCaret) {
        val caret = state.pendingCaret ?: return@LaunchedEffect
        val index = state.blocks.indexOfFirst { it.id == caret.blockId }
        if (index < 0) return@LaunchedEffect
        val item = index + 1
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == item }) listState.scrollToItem(item)
    }

    LaunchedEffect(state.imagePickRequest) {
        val id = state.imagePickRequest ?: return@LaunchedEffect
        state.imagePickRequest = null
        pick(PickTarget.Block(id))
    }

    // The strip or toolbar takes room from the page; keep the block being edited above it.
    val density = LocalDensity.current
    // The keyboard slides in after focus moves, shrinking the page for a few frames, so this follows the
    // viewport height instead of acting once on focus.
    LaunchedEffect(listState, state) {
        snapshotFlow { state.focusedId to listState.layoutInfo.viewportEndOffset }
            .distinctUntilChanged()
            .collectLatest { (id, _) ->
                if (id == null) return@collectLatest
                delay(60)
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.key == id }
                if (item == null) {
                    val index = state.blocks.indexOfFirst { it.id == id }
                    if (index >= 0) listState.animateScrollToItem(index + 1)
                    return@collectLatest
                }
                val margin = with(density) { 48.dp.roundToPx() }
                val overflow = item.offset + item.size + margin - info.viewportEndOffset
                // A block taller than the page keeps its top in view rather than jumping to its end.
                val room = item.offset - info.viewportStartOffset
                if (overflow > 0) listState.animateScrollBy(minOf(overflow, room).toFloat().coerceAtLeast(0f))
            }
    }

    val numbers = remember(state.blocks) { MarkdownBlocks.numbering(state.blocks) }

    Column(modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            item(key = "header") {
                Column {
                    PageHeader(
                        document = document,
                        isNew = isNew,
                        coverUploading = coverUploading,
                        coverError = coverError,
                        onChange = onDocumentChange,
                        onPickCover = { pick(PickTarget.Cover) },
                        onTitleDone = {
                            val first = state.blocks.firstOrNull()
                            if (first is TextBlock) state.apply(EditResult(state.blocks, Caret(first.id, 0)))
                        },
                    )
                    Box(Modifier.padding(horizontal = 20.dp)) { feedback() }
                }
            }
            items(state.blocks, key = { it.id }, contentType = { it.shape }) { block ->
                BlockView(block, state, numbers[block.id]) { id -> uris[id]?.let { upload(id, it) } }
            }
            item(key = "footer") {
                Box(
                    Modifier.fillMaxWidth().height(240.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { state.focusEnd() },
                )
            }
        }
        val slash = state.slash
        when {
            slash != null -> BlockTypeStrip(
                title = "块菜单",
                types = BlockType.matching(slash.query),
                highlightFirst = slash.query.isNotEmpty(),
                onChoose = { type -> afterChoosing(type, state.chooseFromSlash(type)) },
                onDismiss = state::dismissSlash,
            )
            panel == ToolbarPanel.Insert -> BlockTypeStrip(
                title = "插入块",
                types = BlockType.entries,
                highlightFirst = false,
                onChoose = { type -> afterChoosing(type, state.insert(type)) },
                onDismiss = { panel = null },
            )
            panel == ToolbarPanel.TurnInto -> BlockTypeStrip(
                title = "转换为",
                types = BlockType.entries.filter { it != BlockType.Image },
                highlightFirst = false,
                onChoose = { type -> afterChoosing(type, state.convertFocused(type)) },
                onDismiss = { panel = null },
            )
            state.focusedId != null -> EditorToolbar(
                state = state,
                onPanel = { panel = it },
                onLink = { linkDialog = state.linkAtSelection().orEmpty() },
                onDone = { clearFocus(state, focusManager) },
            )
        }
    }

    linkDialog?.let { current ->
        var url by remember(current) { mutableStateOf(current) }
        AlertDialog(
            onDismissRequest = { linkDialog = null },
            title = { Text("链接") },
            text = {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.trim() },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    state.toggleMark(MarkType.Link, url.ifBlank { null })
                    linkDialog = null
                }) { Text(if (url.isBlank()) "移除链接" else "确定") }
            },
            dismissButton = { TextButton(onClick = { linkDialog = null }) { Text("取消") } },
        )
    }
}

private fun clearFocus(state: BlockEditorState, focusManager: FocusManager) {
    focusManager.clearFocus()
    state.focusedId = null
}
