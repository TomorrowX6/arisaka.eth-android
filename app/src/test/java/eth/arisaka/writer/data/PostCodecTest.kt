package eth.arisaka.writer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PostCodecTest {
    @Test
    fun preservesUnknownMetadataAndChineseBodyWhenEditingKnownFields() {
        val source = """---
title: '旧标题'
published: 2026-09-24
description: '原始摘要'
tags: [随笔, 'a:b']
category: 随笔
draft: true
image: ./cover.jpeg
customNote: 'x: y'
---

第一段，中文内容。
"""

        val post = PostCodec.parse("hello", source, "old-sha")
        val result = PostCodec.serialize(post.copy(title = "新标题：\"你好\"", tags = listOf("随笔", "a:b")))
        val reparsed = PostCodec.parse("hello", result, "old-sha")

        assertEquals("新标题：\"你好\"", reparsed.title)
        assertEquals("2026-09-24", reparsed.published)
        assertEquals(listOf("随笔", "a:b"), reparsed.tags)
        assertEquals("./cover.jpeg", reparsed.extraFrontmatter["image"])
        assertEquals("x: y", reparsed.extraFrontmatter["customNote"])
        assertEquals("\n第一段，中文内容。\n", reparsed.body)
        assertEquals("old-sha", reparsed.sha)
    }

    @Test
    fun escapesQuotesAndNewlinesInYamlScalars() {
        val post = EditablePost(
            slug = "my-post",
            title = "她说 \"你好\": it's fine",
            published = "2026-09-24",
            description = "第一行\n第二行",
            tags = listOf("AB", "x: y", "#话题"),
            category = "读书:笔记",
            draft = true,
            body = "正文\n",
        )

        val parsed = PostCodec.parse(post.slug, PostCodec.serialize(post))

        assertEquals(post.title, parsed.title)
        assertEquals(post.description, parsed.description)
        assertEquals(post.tags, parsed.tags)
        assertEquals(post.category, parsed.category)
        assertEquals("正文\n", parsed.body)
    }

    @Test
    fun readsEncryptedPostsAndChecksTheirPasswordSettingsLikeTheBlog() {
        val encrypted = """---
title: Secret
published: 2026-09-24
encrypted: true
password: 'p@ss: word'
passwordHint: 'the usual'
---
hidden
"""
        val post = PostCodec.parse("secret", encrypted)
        assertEquals(mapOf("encrypted" to true, "password" to "p@ss: word", "passwordHint" to "the usual"), post.extraFrontmatter)
        assertEquals(post.extraFrontmatter, PostCodec.parse("secret", PostCodec.serialize(post)).extraFrontmatter)
        val byEnv = PostCodec.parse("env", "---\ntitle: Env\npublished: 2026-09-24\nencrypted: true\npasswordEnv: PRIVATE_PASSWORD\n---\nx")
        assertEquals("PRIVATE_PASSWORD", byEnv.extraFrontmatter["passwordEnv"])

        val base = EditablePost(slug = "safe", title = "Title", published = "2026-09-24")
        listOf(
            mapOf("encrypted" to true),
            mapOf("encrypted" to true, "password" to "a", "passwordEnv" to "A"),
            mapOf("encrypted" to true, "passwordEnv" to "lower"),
            mapOf("encrypted" to true, "passwordEnv" to "PUBLIC_A"),
            mapOf("encrypted" to "yes", "password" to "a"),
            mapOf("encrypted" to true, "password" to 123),
        ).forEach { extras ->
            try {
                PostCodec.serialize(base.copy(extraFrontmatter = extras))
                fail("Accepted password settings the blog cannot build: $extras")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }
    }

    @Test
    fun rejectsUnsafeSlugsAndInvalidDates() {
        listOf("../oops", "a/b", "a.md", "", " spaced ", "中文-note").forEach { slug ->
            try {
                PostCodec.validateSlug(slug)
                fail("Accepted unsafe slug: $slug")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }

        try {
            PostCodec.serialize(EditablePost(slug = "safe", title = "Title", published = "2026-02-30"))
            fail("Accepted invalid date")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        assertEquals("AxisNow", PostCodec.validateSlug("AxisNow"))
    }

    @Test
    fun defaultsMissingOptionalFieldsAccordingToAstroSchema() {
        val post = PostCodec.parse("short", "---\ntitle: Short\npublished: 2026-09-24\n---\nText")
        assertEquals("", post.description)
        assertEquals(emptyList<String>(), post.tags)
        assertEquals("", post.category)
        assertFalse(post.draft)
        assertEquals("Text", post.body)
    }

    @Test
    fun rejectsNestedFrontmatterThatWorkerCannotWrite() {
        val article = "---\ntitle: Nested\npublished: 2026-09-24\ncustom:\n  nested: value\n---\nBody"
        try {
            PostCodec.parse("nested", article)
            fail("Accepted nested metadata that the Worker rejects")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun preservesUpdatedDateAsYamlDateForAstro() {
        val source = "---\ntitle: 日期\npublished: 2024-11-28\nupdated: 2024-11-29\ndraft: false\n---\n正文"
        val post = PostCodec.parse("markdown-extended", source)
        val saved = PostCodec.serialize(post.copy(title = "修改后"))

        assertTrue(saved.contains("\nupdated: 2024-11-29\n"))
        assertEquals("修改后", PostCodec.parse("markdown-extended", saved).title)
    }
}
