package eth.arisaka.writer.ui

import org.junit.Assert.assertEquals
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

    @Test
    fun encryptionIsWrittenIntoTheFrontmatterAndAStalePasswordIsDropped() {
        val extras = mapOf<String, Any?>("lang" to "zh")
        val locked = blank.copy(encrypted = true, password = " spaced pass ", passwordHint = " 提示 ").frontmatterOver(extras)
        assertEquals(mapOf("lang" to "zh", "encrypted" to true, "password" to " spaced pass ", "passwordHint" to "提示"), locked)
        val unlocked = blank.copy(passwordHint = "提示").frontmatterOver(locked)
        assertEquals(mapOf("lang" to "zh", "encrypted" to false, "password" to "", "passwordHint" to "提示"), unlocked)
        val byEnv = mapOf<String, Any?>("encrypted" to true, "passwordEnv" to "DIARY_PASSWORD")
        assertEquals(byEnv, blank.copy(encrypted = true, passwordEnv = "DIARY_PASSWORD").frontmatterOver(byEnv))
        assertEquals(mapOf("image" to "https://x/y.webp"), blank.copy(image = " https://x/y.webp ").frontmatterOver(emptyMap()))
    }

    @Test
    fun passwordChangesAreUnsavedEvenWhenOnlySpacesDiffer() {
        assertTrue(blank.copy(encrypted = true).differsFrom(blank))
        assertTrue(blank.copy(password = " ").differsFrom(blank))
        assertFalse(blank.copy(passwordHint = " ").differsFrom(blank))
    }
}
