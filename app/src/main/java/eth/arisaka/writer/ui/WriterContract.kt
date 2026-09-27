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
    /** The cover image (frontmatter `image`); a URL or a path relative to the post. */
    val image: String = "",
    val sha: String? = null,
)

/**
 * Whether this differs from [baseline] by more than surrounding whitespace. An empty block editor hands
 * back a trailing newline, which alone must not count as an unsaved change.
 */
fun EditorDocument.differsFrom(baseline: EditorDocument): Boolean = normalized() != baseline.normalized()

private fun EditorDocument.normalized() = copy(
    slug = slug.trim(),
    title = title.trim(),
    published = published.trim(),
    description = description.trim(),
    tags = tags.trim(),
    category = category.trim(),
    markdown = markdown.trim(),
    image = image.trim(),
)

data class PostSummary(
    val slug: String,
    val title: String? = null,
    val draft: Boolean? = null,
    val sha: String? = null,
    val date: String? = null,
)

data class WriterUiState(
    val account: String? = null,
    /** GitHub's sign-in page, set until the activity has opened it in a Custom Tab. */
    val authorizeUrl: String? = null,
    val posts: List<PostSummary> = emptyList(),
    val document: EditorDocument = EditorDocument(),
    /** Increment only when opening or replacing a document, never for ordinary edits or save status. */
    val documentRevision: Int = 0,
    val busy: Boolean = false,
    /** True while the open document has changes that are not on GitHub yet. */
    val dirty: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

sealed interface WriterAction {
    data object StartLogin : WriterAction
    data object Logout : WriterAction
    data object NewPost : WriterAction
    data class OpenPost(val slug: String) : WriterAction
    data class UpdateDocument(val document: EditorDocument) : WriterAction
    data class Save(val document: EditorDocument) : WriterAction
    data class DeletePost(val slug: String, val sha: String) : WriterAction
    data object RefreshPosts : WriterAction
    /** Drops unsaved changes: back to the loaded post, or to a blank one. */
    data object DiscardChanges : WriterAction
    /** Hides the current error or message. */
    data object ClearFeedback : WriterAction
}
