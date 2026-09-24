package eth.arisaka.writer.data

import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

data class EditablePost(
    val slug: String,
    val title: String,
    val published: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val category: String = "",
    val draft: Boolean = true,
    val body: String = "",
    val extraFrontmatter: Map<String, Any?> = emptyMap(),
    val sha: String? = null,
)

class UnsupportedPostException(message: String) : IllegalArgumentException(message)

/** Converts the site's Markdown and YAML frontmatter without discarding unrelated metadata. */
object PostCodec {
    private val slugPattern = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,119}$")
    private val frontmatterPattern = Regex("\\A---\\r?\\n(.*?)\\r?\\n---(?:\\r?\\n|\\z)", RegexOption.DOT_MATCHES_ALL)
    private val knownKeys = setOf("title", "published", "description", "tags", "category", "draft")
    private val passwordKeys = setOf("password", "passwordEnv", "passwordHint")

    fun validateSlug(slug: String): String {
        require(slugPattern.matches(slug)) { "Use a single safe article slug" }
        return slug
    }

    fun parse(slug: String, content: String, sha: String? = null): EditablePost {
        validateSlug(slug)
        val match = frontmatterPattern.find(content)
            ?: throw IllegalArgumentException("Article needs YAML frontmatter")
        val yamlHeader = match.groupValues[1]
        require(yamlHeader.length <= 65_536) { "Article frontmatter is too large" }
        yamlHeader.split(Regex("\\r?\\n")).forEach { line ->
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
            require(!line.startsWith(' ') && !line.startsWith('\t')) { "Multiline frontmatter is not supported" }
            require(Regex("^[A-Za-z][A-Za-z0-9_]*\\s*:").containsMatchIn(line)) {
                "Unsupported frontmatter field"
            }
        }
        val loaderOptions = LoaderOptions().apply { isAllowDuplicateKeys = false }
        val yaml = Yaml(SafeConstructor(loaderOptions))
        val loaded = yaml.load<Any?>(yamlHeader)
        require(loaded is Map<*, *>) { "Article frontmatter must be a map" }
        val metadata = linkedMapOf<String, Any?>()
        loaded.forEach { (key, value) ->
            require(key is String) { "Article frontmatter keys must be strings" }
            metadata[key] = value
        }
        if (metadata["encrypted"] == true || passwordKeys.any { !metadata[it].toStringValue().isNullOrBlank() }) {
            throw UnsupportedPostException("Encrypted/password-protected articles cannot be edited here")
        }
        val title = requiredString(metadata, "title")
        val published = dateString(metadata["published"])
        val description = optionalString(metadata, "description")
        val category = optionalString(metadata, "category")
        val tags = when (val rawTags = metadata["tags"]) {
            null -> emptyList()
            is List<*> -> rawTags.map { it as? String ?: throw IllegalArgumentException("tags must contain text") }
            else -> throw IllegalArgumentException("tags must be a list")
        }
        val draft = metadata["draft"] as? Boolean ?: when (metadata["draft"]) {
            null -> false
            else -> throw IllegalArgumentException("draft must be a boolean")
        }
        val extras = metadata.filterKeys { it !in knownKeys }
        validateExtras(extras)
        return EditablePost(
            slug = slug,
            title = title,
            published = published,
            description = description,
            tags = tags,
            category = category,
            draft = draft,
            body = content.substring(match.range.last + 1),
            extraFrontmatter = extras,
            sha = sha,
        )
    }

    fun serialize(post: EditablePost): String {
        validateSlug(post.slug)
        require(post.title.isNotBlank()) { "Article title is required" }
        require(post.title.length <= 200 && '\n' !in post.title && '\r' !in post.title) {
            "Article title must be a single line under 200 characters"
        }
        val date = validDate(post.published)
        require(post.extraFrontmatter.keys.none { it in knownKeys }) { "Extra metadata replaces a standard field" }
        validateExtras(post.extraFrontmatter)
        require(post.tags.none { tag -> tag.any { it == ',' || it == '[' || it == ']' || it == '{' || it == '}' } }) {
            "Tags cannot contain commas or brackets"
        }
        if (post.extraFrontmatter["encrypted"] == true || passwordKeys.any {
                !post.extraFrontmatter[it].toStringValue().isNullOrBlank()
            }) {
            throw UnsupportedPostException("Encrypted/password-protected articles cannot be edited here")
        }
        val lines = mutableListOf(
            "title: ${yamlString(post.title)}",
            "published: $date",
            "description: ${yamlString(post.description)}",
            "tags: [${post.tags.joinToString(", ") { yamlString(it) }}]",
            "category: ${yamlString(post.category)}",
            "draft: ${post.draft}",
        )
        if (post.extraFrontmatter.isNotEmpty()) {
            post.extraFrontmatter.forEach { (key, value) ->
                lines += "$key: ${renderExtra(value)}"
            }
        }
        return "---\n${lines.joinToString("\n")}\n---\n${post.body}"
    }

    private fun requiredString(metadata: Map<String, Any?>, key: String): String {
        val value = metadata[key] as? String ?: throw IllegalArgumentException("$key must be text")
        require(value.isNotBlank()) { "$key is required" }
        return value
    }

    private fun optionalString(metadata: Map<String, Any?>, key: String): String =
        when (val value = metadata[key]) {
            null -> ""
            is String -> value
            else -> throw IllegalArgumentException("$key must be text")
        }

    private fun dateString(value: Any?): String = when (value) {
        is Date -> formatDate(value)
        is String -> validDate(value)
        else -> throw IllegalArgumentException("published must be a date")
    }

    private fun validDate(value: String): String = try {
        LocalDate.parse(value).toString()
    } catch (_: DateTimeParseException) {
        throw IllegalArgumentException("published must be an ISO date")
    }

    private fun formatDate(value: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(value)

    private fun renderExtra(value: Any?): String = when (value) {
        null -> "null"
        is Date -> formatDate(value)
        is String -> yamlString(value)
        is Number, is Boolean -> value.toString()
        else -> throw IllegalArgumentException("Unsupported frontmatter value")
    }

    private fun validateExtras(extras: Map<String, Any?>) {
        val keyPattern = Regex("^[A-Za-z][A-Za-z0-9_]*$")
        extras.forEach { (key, value) ->
            require(keyPattern.matches(key)) { "Unsupported frontmatter field" }
            require(value == null || value is String || value is Number || value is Boolean || value is Date) {
                "Nested frontmatter is not supported"
            }
            if (value is String) require('\n' !in value && '\r' !in value) {
                "Multiline frontmatter is not supported"
            }
        }
    }

    private fun yamlString(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when (char) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u%04x".format(Locale.ROOT, char.code)) else append(char)
            }
        }
        append('"')
    }

    private fun Any?.toStringValue(): String? = when (this) {
        null -> null
        is String -> this
        else -> this.toString()
    }
}
