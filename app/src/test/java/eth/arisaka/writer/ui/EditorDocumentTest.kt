package eth.arisaka.writer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorDocumentTest {
    private val blank = EditorDocument(published = "2026-09-27")

    @Test
    fun emptyEditorNewlineIsNotAnUnsavedChange() {
        assertFalse(blank.copy(markdown = "\n").differsFrom(blank))
        assertFalse(blank.copy(title = "  ", markdown = "\n\n").differsFrom(blank))
    }

    @Test
    fun realEditsAreUnsavedChanges() {
        assertTrue(blank.copy(markdown = "Hello\n").differsFrom(blank))
        assertTrue(blank.copy(title = "Title").differsFrom(blank))
        assertTrue(blank.copy(draft = false).differsFrom(blank))
    }

    @Test
    fun undoingAnEditLeavesNothingUnsaved() {
        val opened = blank.copy(slug = "post", title = "Post", markdown = "Body\n", sha = "abc")
        val edited = opened.copy(markdown = "Body edited\n")
        assertTrue(edited.differsFrom(opened))
        assertFalse(edited.copy(markdown = "Body").differsFrom(opened))
    }
}
