package dev.taskutil.core.parser

/**
 * Line-preserving YAML frontmatter reader/writer.
 * Preserves key order, comments, unknown fields, and body markdown verbatim.
 */
class FrontmatterDocument private constructor(
    private val hadFrontmatter: Boolean,
    private val lines: MutableList<String>,
    var body: String,
    private val newline: String
) {
    fun hasKey(key: String): Boolean = findKeyRange(key) != null

    fun allKeys(): List<String> {
        val keys = mutableListOf<String>()
        for (line in lines) {
            if (line.isNotEmpty() && !line[0].isWhitespace() && !line.startsWith("#")) {
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    keys.add(line.substring(0, colonIdx).trim())
                }
            }
        }
        return keys
    }

    fun getJsonValue(key: String): kotlinx.serialization.json.JsonElement? {
        val range = findKeyRange(key) ?: return null
        val firstLine = lines[range.first]
        val colonIdx = firstLine.indexOf(':')
        if (colonIdx < 0) return null
        val inlineRaw = firstLine.substring(colonIdx + 1).trim()
        if ((inlineRaw.startsWith("[") && inlineRaw.endsWith("]")) ||
            (range.last > range.first && lines.subList(range.first + 1, range.last + 1).any { it.trim().startsWith("- ") || it.trim() == "-" })
        ) {
            val items = getList(key)
            return kotlinx.serialization.json.JsonArray(items.map { parseTypedPrimitive(it) })
        }
        if (inlineRaw.isEmpty() || inlineRaw == "null" || inlineRaw == "~") {
            return kotlinx.serialization.json.JsonNull
        }
        if ((inlineRaw.startsWith("\"") && inlineRaw.endsWith("\"")) || (inlineRaw.startsWith("'") && inlineRaw.endsWith("'"))) {
            return kotlinx.serialization.json.JsonPrimitive(unquoteYamlScalar(inlineRaw))
        }
        return parseTypedPrimitive(inlineRaw)
    }

    fun setJsonValue(key: String, value: kotlinx.serialization.json.JsonElement) {
        when (value) {
            is kotlinx.serialization.json.JsonNull -> setScalar(key, "")
            is kotlinx.serialization.json.JsonPrimitive -> {
                if (value.isString) {
                    setScalar(key, formatScalarIfNeeded(value.content))
                } else {
                    setScalar(key, value.content)
                }
            }
            is kotlinx.serialization.json.JsonArray -> {
                val items = value.map { el ->
                    when (el) {
                        is kotlinx.serialization.json.JsonPrimitive -> el.content
                        else -> el.toString()
                    }
                }
                setInlineList(key, items)
            }
            else -> setScalar(key, formatScalarIfNeeded(value.toString()))
        }
    }

    private fun parseTypedPrimitive(raw: String): kotlinx.serialization.json.JsonPrimitive {
        val unquoted = unquoteYamlScalar(raw)
        if (unquoted.equals("true", ignoreCase = true)) return kotlinx.serialization.json.JsonPrimitive(true)
        if (unquoted.equals("false", ignoreCase = true)) return kotlinx.serialization.json.JsonPrimitive(false)
        unquoted.toLongOrNull()?.let { return kotlinx.serialization.json.JsonPrimitive(it) }
        unquoted.toDoubleOrNull()?.let { return kotlinx.serialization.json.JsonPrimitive(it) }
        return kotlinx.serialization.json.JsonPrimitive(unquoted)
    }

    fun getScalar(key: String): String? {
        val range = findKeyRange(key) ?: return null
        val line = lines[range.first]
        val colonIdx = line.indexOf(':')
        if (colonIdx < 0) return null
        val rawValue = line.substring(colonIdx + 1).trim()
        if (rawValue.isEmpty()) return null
        return unquoteYamlScalar(rawValue)
    }

    fun getList(key: String): List<String> {
        val range = findKeyRange(key) ?: return emptyList()
        val firstLine = lines[range.first]
        val colonIdx = firstLine.indexOf(':')
        val inlineRaw = firstLine.substring(colonIdx + 1).trim()

        if (inlineRaw.startsWith("[") && inlineRaw.endsWith("]")) {
            val inner = inlineRaw.substring(1, inlineRaw.length - 1).trim()
            if (inner.isEmpty()) return emptyList()
            return splitInlineYamlList(inner)
                .map { unquoteYamlScalar(it.trim()) }
                .filter { it.isNotEmpty() }
        }

        if (range.last > range.first) {
            return (range.first + 1..range.last)
                .map { lines[it].trim() }
                .filter { it.startsWith("- ") || it == "-" }
                .map { item ->
                    unquoteYamlScalar(item.removePrefix("-").trim())
                }
                .filter { it.isNotEmpty() }
        }

        if (inlineRaw.isNotEmpty()) {
            return listOf(unquoteYamlScalar(inlineRaw))
        }

        return emptyList()
    }

    fun setScalar(key: String, rawFormattedValue: String) {
        val renderedLine = "$key: $rawFormattedValue"
        val range = findKeyRange(key)
        if (range != null) {
            for (idx in range.last downTo range.first + 1) {
                lines.removeAt(idx)
            }
            lines[range.first] = renderedLine
        } else {
            lines.add(renderedLine)
        }
    }

    fun setInlineList(key: String, values: List<String>) {
        val formatted = values.joinToString(", ") { formatYamlListItem(it) }
        val renderedLine = "$key: [$formatted]"
        val range = findKeyRange(key)
        if (range != null) {
            for (idx in range.last downTo range.first + 1) {
                lines.removeAt(idx)
            }
            lines[range.first] = renderedLine
        } else {
            lines.add(renderedLine)
        }
    }

    fun removeKey(key: String) {
        val range = findKeyRange(key) ?: return
        for (idx in range.last downTo range.first) {
            lines.removeAt(idx)
        }
    }

    fun render(): String {
        if (!hadFrontmatter && lines.isEmpty()) {
            return body
        }
        val sb = StringBuilder()
        sb.append("---").append(newline)
        for (line in lines) {
            sb.append(line).append(newline)
        }
        sb.append("---").append(newline)
        if (body.isNotEmpty()) {
            sb.append(body)
        }
        return sb.toString()
    }

    private fun findKeyRange(key: String): IntRange? {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isNotEmpty() && !line[0].isWhitespace() && !line.startsWith("#")) {
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    val currentKey = line.substring(0, colonIdx).trim()
                    if (currentKey == key) {
                        var end = i
                        var j = i + 1
                        while (j < lines.size) {
                            val next = lines[j]
                            if (next.isEmpty() || next[0].isWhitespace()) {
                                if (next.trimStart().startsWith("- ") || next.trim() == "-") {
                                    end = j
                                    j++
                                    continue
                                }
                                // Stop on blank line unless followed by indented item
                                if (next.isEmpty()) break
                                end = j
                                j++
                            } else {
                                break
                            }
                        }
                        return i..end
                    }
                }
            }
            i++
        }
        return null
    }

    companion object {
        fun empty(newline: String = "\n"): FrontmatterDocument {
            return FrontmatterDocument(
                hadFrontmatter = true,
                lines = mutableListOf(),
                body = "",
                newline = newline
            )
        }

        fun parse(content: String): FrontmatterDocument {
            val newline = if (content.contains("\r\n")) "\r\n" else "\n"
            val normalized = content.replace("\r\n", "\n")

            if (!normalized.startsWith("---\n") && normalized != "---") {
                return FrontmatterDocument(
                    hadFrontmatter = false,
                    lines = mutableListOf(),
                    body = content,
                    newline = newline
                )
            }

            val firstNewline = normalized.indexOf('\n')
            if (firstNewline < 0) {
                return FrontmatterDocument(false, mutableListOf(), content, newline)
            }

            val rest = normalized.substring(firstNewline + 1)
            val restLines = rest.split('\n')
            val closingIndex = restLines.indexOfFirst { it == "---" || it == "..." }
            if (closingIndex < 0) {
                return FrontmatterDocument(false, mutableListOf(), content, newline)
            }

            val fmLines = restLines.subList(0, closingIndex).toMutableList()
            val bodyText = if (closingIndex + 1 < restLines.size) {
                restLines.subList(closingIndex + 1, restLines.size).joinToString(newline)
            } else {
                ""
            }

            return FrontmatterDocument(
                hadFrontmatter = true,
                lines = fmLines,
                body = bodyText,
                newline = newline
            )
        }

        private fun splitInlineYamlList(inner: String): List<String> {
            val items = mutableListOf<String>()
            val sb = StringBuilder()
            var quoteChar: Char? = null
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (quoteChar == '"' && c == '\\' && i + 1 < inner.length) {
                    sb.append(c).append(inner[i + 1])
                    i += 2
                    continue
                }
                if (c == '"' || c == '\'') {
                    if (quoteChar == null) quoteChar = c else if (quoteChar == c) quoteChar = null
                    sb.append(c)
                } else if (c == ',' && quoteChar == null) {
                    items.add(sb.toString())
                    sb.setLength(0)
                } else {
                    sb.append(c)
                }
                i++
            }
            if (sb.isNotEmpty()) items.add(sb.toString())
            return items
        }

        fun unquoteYamlScalar(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.length >= 2) {
                if (trimmed.startsWith('"') && trimmed.endsWith('"')) {
                    return trimmed.substring(1, trimmed.length - 1)
                        .replace("\\n", "\n")
                        .replace("\\r", "\r")
                        .replace("\\\"", "\"")
                        .replace("\\\\", "\\")
                }
                if (trimmed.startsWith('\'') && trimmed.endsWith('\'')) {
                    return trimmed.substring(1, trimmed.length - 1)
                        .replace("''", "'")
                }
            }
            return trimmed
        }

        fun formatScalarIfNeeded(value: String): String {
            val needsQuotes = value.isEmpty() ||
                value.contains('\n') ||
                value.contains('\r') ||
                value.startsWith("[[") ||
                value.startsWith("#") ||
                value.startsWith("\"") ||
                value.startsWith("'") ||
                value.contains(": ") ||
                value.endsWith(":") ||
                value.startsWith("- ") ||
                value.startsWith("[") ||
                value.startsWith("{")
            return if (needsQuotes) {
                "\"" + escapeDoubleQuoted(value) + "\""
            } else {
                value
            }
        }

        private fun formatYamlListItem(value: String): String {
            return if (value.any { it == ',' || it == ':' || it == '[' || it == ']' || it == '#' || it == ' ' || it == '\n' || it == '\r' || it == '"' }) {
                "\"" + escapeDoubleQuoted(value) + "\""
            } else {
                value
            }
        }

        private fun escapeDoubleQuoted(value: String): String {
            return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
        }
    }
}
