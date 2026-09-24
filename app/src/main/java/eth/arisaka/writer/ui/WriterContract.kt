package eth.arisaka.writer.ui

/** The editable fields of one post. Dates use yyyy-MM-dd and tags are comma separated in the UI. */
data class EditorDocument(
    val slug: String = "",
    val title: String = "",
    val published: String = "",
    val description: String = "",
    val tags: String = "",
    val category: String = "",
    val draft: Boolean = true,
    val markdown: String = "",
    val sha: String? = null,
)

data class PostSummary(
    val slug: String,
    val title: String? = null,
    val draft: Boolean? = null,
    val sha: String? = null,
)

data class DeviceAuthorization(
    val userCode: String,
    val verificationUri: String,
    val expiresAt: String,
)

data class WriterUiState(
    val account: String? = null,
    val deviceAuth: DeviceAuthorization? = null,
    val posts: List<PostSummary> = emptyList(),
    val document: EditorDocument = EditorDocument(),
    /** Increment only when opening or replacing a document, never for ordinary edits or save status. */
    val documentRevision: Int = 0,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

sealed interface WriterAction {
    data object StartLogin : WriterAction
    data object OpenVerification : WriterAction
    data object Logout : WriterAction
    data object NewPost : WriterAction
    data class OpenPost(val slug: String) : WriterAction
    data class UpdateDocument(val document: EditorDocument) : WriterAction
    data class Save(val document: EditorDocument) : WriterAction
    data class DeletePost(val slug: String, val sha: String) : WriterAction
    data object RefreshPosts : WriterAction
}
