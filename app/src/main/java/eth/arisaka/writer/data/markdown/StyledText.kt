package eth.arisaka.writer.data.markdown

enum class MarkType { Bold, Italic, Strike, Code, Link }

/** One style over `[start, end)` of a [StyledText]. Only links carry a [url]. */
data class Mark(val type: MarkType, val start: Int, val end: Int, val url: String? = null)

/**
 * The text of one block without Markdown syntax, plus its inline styles. `\n` is a hard line break.
 * Marks of the same type never overlap once [normalized].
 */
data class StyledText(val text: String = "", val marks: List<Mark> = emptyList()) {
    val length: Int get() = text.length

    fun normalized(): StyledText {
        val merged = mutableListOf<Mark>()
        marks
            .map { it.copy(start = it.start.coerceIn(0, text.length), end = it.end.coerceIn(0, text.length)) }
            .filter { it.start < it.end }
            .sortedWith(compareBy<Mark>({ it.type }, { it.url ?: "" }, { it.start }))
            .forEach { mark ->
                val last = merged.lastOrNull()
                if (last != null && last.type == mark.type && last.url == mark.url && mark.start <= last.end) {
                    merged[merged.lastIndex] = last.copy(end = maxOf(last.end, mark.end))
                } else {
                    merged += mark
                }
            }
        return copy(marks = merged.sortedWith(compareBy({ it.start }, { it.type })))
    }

    /** True when every character of the non-empty range carries [type]. */
    fun covers(type: MarkType, start: Int, end: Int): Boolean {
        if (start >= end) return false
        return (start until end).all { index -> marks.any { it.type == type && index >= it.start && index < it.end } }
    }

    fun linkAt(index: Int): Mark? = marks.firstOrNull { it.type == MarkType.Link && index >= it.start && index < it.end }

    /** Adds [type] to the range, or removes it if the whole range already has it. */
    fun toggle(type: MarkType, start: Int, end: Int, url: String? = null): StyledText {
        if (start >= end) return this
        return if (covers(type, start, end) && type != MarkType.Link) remove(type, start, end) else add(type, start, end, url)
    }

    fun add(type: MarkType, start: Int, end: Int, url: String? = null): StyledText {
        val cleared = if (type == MarkType.Link) remove(MarkType.Link, start, end) else this
        return cleared.copy(marks = cleared.marks + Mark(type, start, end, url)).normalized()
    }

    fun remove(type: MarkType, start: Int, end: Int): StyledText {
        val kept = marks.flatMap { mark ->
            if (mark.type != type || mark.end <= start || mark.start >= end) listOf(mark)
            else listOfNotNull(
                mark.copy(end = start).takeIf { it.start < it.end },
                mark.copy(start = end).takeIf { it.start < it.end },
            )
        }
        return copy(marks = kept).normalized()
    }

    fun substring(start: Int, end: Int = text.length): StyledText {
        val from = start.coerceIn(0, text.length)
        val to = end.coerceIn(from, text.length)
        return StyledText(
            text.substring(from, to),
            marks.mapNotNull { mark ->
                val a = maxOf(mark.start, from)
                val b = minOf(mark.end, to)
                if (a < b) mark.copy(start = a - from, end = b - from) else null
            },
        ).normalized()
    }

    operator fun plus(other: StyledText): StyledText = StyledText(
        text + other.text,
        marks + other.marks.map { it.copy(start = it.start + text.length, end = it.end + text.length) },
    ).normalized()

    /**
     * Applies a text change made by the text field. Styles follow the characters they were on; text typed
     * right after bold, italic or struck text continues that style, while links and code stop at their end.
     */
    fun edited(newText: String): StyledText {
        if (newText == text) return this
        var prefix = 0
        val maxPrefix = minOf(text.length, newText.length)
        while (prefix < maxPrefix && text[prefix] == newText[prefix]) prefix++
        var suffix = 0
        val maxSuffix = minOf(text.length, newText.length) - prefix
        while (suffix < maxSuffix && text[text.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
        val removedEnd = text.length - suffix
        val inserted = newText.length - suffix - prefix
        val delta = newText.length - text.length

        val pureInsert = removedEnd == prefix && inserted > 0

        fun mapStart(position: Int): Int = when {
            position < prefix -> position
            position == prefix -> if (pureInsert) prefix + inserted else prefix
            position >= removedEnd -> position + delta
            else -> prefix + inserted
        }

        fun mapEnd(position: Int, extends: Boolean): Int = when {
            position < prefix -> position
            position == prefix && !(extends && pureInsert) -> prefix
            position >= removedEnd -> position + delta
            else -> prefix + inserted
        }

        val moved = marks.mapNotNull { mark ->
            val extends = mark.type != MarkType.Link && mark.type != MarkType.Code
            val start = mapStart(mark.start)
            val end = mapEnd(mark.end, extends)
            if (start < end) mark.copy(start = start, end = end) else null
        }
        return StyledText(newText, moved).normalized()
    }
}
