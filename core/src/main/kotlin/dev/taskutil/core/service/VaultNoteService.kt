package dev.taskutil.core.service

import dev.taskutil.core.config.VaultDialect
import dev.taskutil.core.model.ErrorCode
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.parser.FrontmatterDocument
import dev.taskutil.core.parser.YamlTaskCodec
import dev.taskutil.core.storage.VaultStorageAdapter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Serializable
data class NoteBlock(
    val stable_id: String,
    val kind: String,
    val index: Int,
    val depth: Int,
    val parent_id: String? = null,
    val raw: String
)

@Serializable
data class ReadNoteResult(
    val path: String,
    val frontmatter: Map<String, JsonElement>,
    val blocks: List<NoteBlock>,
    val content_digest: String
)

@Serializable
data class MeetingNoteSummary(
    val path: String,
    val event: String,
    val series: String,
    val date: String,
    val attendees: List<String> = emptyList(),
    val open_items: List<TaskItem>? = null
)

@Serializable
data class BaseBlockHint(
    val index: Int? = null,
    val count: Int? = null,
    val kind: String? = null,
    val raw: String? = null
)

class VaultNoteService(
    private val storage: VaultStorageAdapter
) {
    private val taskLineRegex = Regex("^(\\s*[-*+]\\s+)\\[(.)\\]\\s+(.*)$")
    private val listLineRegex = Regex("^(\\s*)([-*+]|\\d+\\.)\\s+(.*)$")
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")

    suspend fun createNote(
        title: String,
        content: String = "",
        folder: String? = null,
        daily: Boolean = false,
        dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset(),
        today: LocalDate = LocalDate.now()
    ): String {
        val targetPath = if (daily) {
            val dateName = formatDailyDate(dialect.dailyNoteFormat, today)
            val baseFolder = folder?.trim('/') ?: ""
            if (baseFolder.isEmpty()) "$dateName.md" else "$baseFolder/$dateName.md"
        } else {
            val safeName = YamlTaskCodec.sanitizeFileName(title)
            val baseFolder = folder?.trim('/') ?: ""
            if (baseFolder.isEmpty()) "$safeName.md" else "$baseFolder/$safeName.md"
        }

        val existing = storage.readText(targetPath)
        if (existing != null && !daily) {
            throw TaskUtilException(ErrorCode.ALREADY_EXISTS, "Note already exists: $targetPath")
        }
        val newContent = if (existing != null && daily) {
            val trimmed = existing.trimEnd()
            if (content.isBlank()) existing else if (trimmed.isEmpty()) "$content\n" else "$trimmed\n\n$content\n"
        } else {
            val body = if (content.isBlank()) "" else "${content.trimEnd()}\n"
            body
        }
        storage.writeText(targetPath, newContent)
        return targetPath
    }

    suspend fun readNote(relativePath: String): ReadNoteResult {
        val raw = storage.readText(relativePath)
            ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $relativePath")
        enforceSizeLimit(raw, relativePath)

        val doc = FrontmatterDocument.parse(raw)
        val fm = linkedMapOf<String, JsonElement>()
        for (k in doc.allKeys()) {
            doc.getJsonValue(k)?.let { fm[k] = it }
        }

        val blocks = parseBlocks(doc.body)
        return ReadNoteResult(
            path = relativePath,
            frontmatter = fm,
            blocks = blocks,
            content_digest = sha256Hex(raw)
        )
    }

    suspend fun patchNoteBlock(
        relativePath: String,
        blockId: String,
        op: String,
        newRaw: String? = null,
        position: String? = null,
        offset: Int? = null,
        secondId: String? = null,
        expectedDigest: String,
        onConflict: String = "reject",
        baseBlock: BaseBlockHint? = null,
        dryRun: Boolean = false
    ): ReadNoteResult {
        val raw = storage.readText(relativePath)
            ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $relativePath")
        enforceSizeLimit(raw, relativePath)

        val currentDigest = sha256Hex(raw)
        val doc = FrontmatterDocument.parse(raw)
        val blocks = parseBlocks(doc.body).toMutableList()
        var targetIdx = blocks.indexOfFirst { it.stable_id == blockId }

        if (currentDigest != expectedDigest) {
            if (targetIdx < 0 && baseBlock?.index != null && baseBlock.index in blocks.indices) {
                val diskAtIdx = blocks[baseBlock.index]
                if (baseBlock.raw != null && diskAtIdx.raw == baseBlock.raw) {
                    targetIdx = baseBlock.index
                } else {
                    throw TaskUtilException(
                        ErrorCode.BLOCK_CHANGED,
                        "Block changed on disk since read",
                        hint = "Re-read note and rebase against disk_raw"
                    )
                }
            }
            if (targetIdx < 0) {
                throw TaskUtilException(
                    ErrorCode.BLOCK_GONE,
                    "Target block no longer exists or file changed",
                    hint = "Re-read note with read_note"
                )
            }
            if (onConflict != "allow_untouched_block") {
                throw TaskUtilException(
                    ErrorCode.DIGEST_CONFLICT,
                    "File changed since read (expected $expectedDigest, got $currentDigest)",
                    hint = "Pass on_conflict=allow_untouched_block or re-read"
                )
            }
        }

        if (targetIdx < 0) {
            throw TaskUtilException(ErrorCode.BLOCK_GONE, "Block '$blockId' not found in $relativePath")
        }

        val target = blocks[targetIdx]
        val normOp = op.lowercase()
        if (target.kind == "task" && normOp in setOf("replace", "delete", "split", "merge", "indent", "outdent")) {
            throw TaskUtilException(
                ErrorCode.TASK_BLOCK_PROTECTED,
                "Operation '$normOp' is refused on task-kind block '${target.stable_id}'",
                hint = "Use update_task, complete_task, or delete_task instead"
            )
        }

        val bodyLines = doc.body.replace("\r\n", "\n").split('\n').toMutableList()
        val lineMap = mapBlockIndicesToBodyLine(doc.body)
        val targetLineIdx = lineMap[targetIdx]

        when (normOp) {
            "replace" -> {
                val rep = newRaw ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "new_raw required for replace")
                bodyLines[targetLineIdx] = rep
            }
            "delete" -> {
                bodyLines.removeAt(targetLineIdx)
            }
            "split" -> {
                val off = offset ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "offset required for split")
                val line = bodyLines[targetLineIdx]
                val clamped = off.coerceIn(0, line.length)
                val first = line.substring(0, clamped)
                val second = line.substring(clamped)
                bodyLines[targetLineIdx] = first
                bodyLines.add(targetLineIdx + 1, second)
            }
            "insert" -> {
                val ins = newRaw ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "new_raw required for insert")
                val insertAt = when (position?.lowercase()) {
                    "before" -> targetLineIdx
                    "child_of" -> targetLineIdx + 1
                    else -> targetLineIdx + 1
                }
                val finalLine = if (position?.lowercase() == "child_of" && !ins.startsWith("  ")) "  $ins" else ins
                bodyLines.add(insertAt.coerceIn(0, bodyLines.size), finalLine)
            }
            "merge" -> {
                val sId = secondId ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "second_id required for merge")
                val secondIdx = blocks.indexOfFirst { it.stable_id == sId }
                if (secondIdx < 0) throw TaskUtilException(ErrorCode.BLOCK_GONE, "second_id '$sId' not found")
                if (secondIdx == targetIdx) {
                    throw TaskUtilException(ErrorCode.USAGE_ERROR, "Cannot merge block with itself")
                }
                if (blocks[secondIdx].kind == "task") {
                    throw TaskUtilException(
                        ErrorCode.TASK_BLOCK_PROTECTED,
                        "Operation 'merge' is refused on task-kind block '${blocks[secondIdx].stable_id}'",
                        hint = "Use update_task, complete_task, or delete_task instead"
                    )
                }
                val secondLineIdx = lineMap[secondIdx]
                bodyLines[targetLineIdx] = bodyLines[targetLineIdx] + " " + bodyLines[secondLineIdx].trimStart()
                bodyLines.removeAt(secondLineIdx)
            }
            "indent" -> {
                bodyLines[targetLineIdx] = "  " + bodyLines[targetLineIdx]
            }
            "outdent" -> {
                val cur = bodyLines[targetLineIdx]
                bodyLines[targetLineIdx] = when {
                    cur.startsWith("  ") -> cur.substring(2)
                    cur.startsWith("\t") -> cur.substring(1)
                    else -> cur
                }
            }
            else -> throw TaskUtilException(ErrorCode.USAGE_ERROR, "Unsupported patch op: $op")
        }

        doc.body = bodyLines.joinToString("\n")
        val updatedContent = doc.render()
        if (!dryRun) {
            storage.writeText(relativePath, updatedContent)
        }
        val updatedBlocks = parseBlocks(doc.body)
        val fm = linkedMapOf<String, JsonElement>()
        for (k in doc.allKeys()) doc.getJsonValue(k)?.let { fm[k] = it }
        return ReadNoteResult(relativePath, fm, updatedBlocks, sha256Hex(updatedContent))
    }

    suspend fun updateNote(
        relativePath: String,
        content: String,
        expectedDigest: String,
        dialect: VaultDialect,
        dryRun: Boolean = false
    ): ReadNoteResult {
        val existing = storage.readText(relativePath)
            ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $relativePath")
        enforceSizeLimit(existing, relativePath)
        enforceSizeLimit(content, relativePath)

        val currentDigest = sha256Hex(existing)
        if (currentDigest != expectedDigest) {
            throw TaskUtilException(
                ErrorCode.DIGEST_CONFLICT,
                "File changed since read (expected $expectedDigest, got $currentDigest)"
            )
        }

        val oldDoc = FrontmatterDocument.parse(existing)
        val newDoc = FrontmatterDocument.parse(content)
        if (YamlTaskCodec.isTaskNote(relativePath, oldDoc, dialect)) {
            val fn = dialect.yamlNotes.fieldNames
            if (oldDoc.getScalar(fn.title) != newDoc.getScalar(fn.title)) {
                throw TaskUtilException(
                    ErrorCode.USAGE_ERROR,
                    "update_note refuses to rename a YamlNotes title; use update_task instead"
                )
            }
        }

        if (!dryRun) {
            storage.writeText(relativePath, content)
        }
        val fm = linkedMapOf<String, JsonElement>()
        for (k in newDoc.allKeys()) newDoc.getJsonValue(k)?.let { fm[k] = it }
        return ReadNoteResult(relativePath, fm, parseBlocks(newDoc.body), sha256Hex(content))
    }

    suspend fun patchNoteFrontmatter(
        relativePath: String,
        key: String,
        value: JsonElement? = null,
        remove: Boolean = false,
        expectedDigest: String,
        dryRun: Boolean = false
    ): ReadNoteResult {
        val existing = storage.readText(relativePath)
            ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $relativePath")
        enforceSizeLimit(existing, relativePath)

        val currentDigest = sha256Hex(existing)
        if (currentDigest != expectedDigest) {
            throw TaskUtilException(
                ErrorCode.DIGEST_CONFLICT,
                "File changed since read (expected $expectedDigest, got $currentDigest)"
            )
        }

        val doc = FrontmatterDocument.parse(existing)
        if (remove) {
            doc.removeKey(key)
        } else if (value != null) {
            doc.setJsonValue(key, value)
        }
        val updated = doc.render()
        if (!dryRun) {
            storage.writeText(relativePath, updated)
        }
        val fm = linkedMapOf<String, JsonElement>()
        for (k in doc.allKeys()) doc.getJsonValue(k)?.let { fm[k] = it }
        return ReadNoteResult(relativePath, fm, parseBlocks(doc.body), sha256Hex(updated))
    }

    suspend fun moveNote(fromPath: String, toPath: String): Boolean {
        if (!storage.move(fromPath, toPath)) {
            throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $fromPath")
        }
        val oldBase = fromPath.substringAfterLast('/').removeSuffix(".md")
        val newBase = toPath.substringAfterLast('/').removeSuffix(".md")
        if (oldBase != newBase) {
            rewriteVaultReferences(oldBase, newBase, unlinkOnly = false)
        }
        return true
    }

    suspend fun deleteNote(relativePath: String, confirmTitle: String): String {
        val baseTitle = relativePath.substringAfterLast('/').removeSuffix(".md")
        if (!confirmTitle.equals(baseTitle, ignoreCase = true) && !confirmTitle.equals(relativePath, ignoreCase = true)) {
            throw TaskUtilException(
                ErrorCode.CONFIRM_TITLE_MISMATCH,
                "confirm_title '$confirmTitle' does not match note '$baseTitle'"
            )
        }
        val trashPath = uniqueTrashPath(relativePath.substringAfterLast('/'))
        if (!storage.move(relativePath, trashPath)) {
            throw TaskUtilException(ErrorCode.NOT_FOUND, "Note not found: $relativePath")
        }
        rewriteVaultReferences(baseTitle, "", unlinkOnly = true)
        return trashPath
    }

    private suspend fun uniqueTrashPath(fileName: String): String {
        val base = fileName.removeSuffix(".md")
        var candidate = ".trash/$fileName"
        var counter = 2
        while (storage.readText(candidate) != null) {
            candidate = ".trash/$base ($counter).md"
            counter++
        }
        return candidate
    }

    suspend fun listMeetingNotes(
        allTasks: List<TaskItem>,
        series: String? = null,
        fromDate: String? = null,
        toDate: String? = null,
        includeOpenItems: Boolean = false,
        includeClosed: Boolean = false
    ): List<MeetingNoteSummary> {
        val mdFiles = storage.listMarkdownFiles()
        val summaries = mutableListOf<MeetingNoteSummary>()
        for (entry in mdFiles) {
            if (VaultStorageAdapter.isIgnoredForTaskScan(entry.relativePath)) continue
            val content = storage.readText(entry.relativePath) ?: continue
            val doc = FrontmatterDocument.parse(content)
            val event = doc.getScalar("event") ?: continue
            val eventSeries = doc.getScalar("event_series") ?: event
            val eventDate = doc.getScalar("event_date") ?: continue

            if (!series.isNullOrBlank() && eventSeries != series) continue
            if (!fromDate.isNullOrBlank() && eventDate < fromDate) continue
            if (!toDate.isNullOrBlank() && eventDate > toDate) continue

            val attendees = doc.getList("attendees")
            val items = if (includeOpenItems) {
                allTasks.filter { t ->
                    (t.source.relativePath == entry.relativePath || t.meetingEvent == event) &&
                        (includeClosed || !t.status.isTerminal)
                }
            } else null

            summaries.add(
                MeetingNoteSummary(
                    path = entry.relativePath,
                    event = event,
                    series = eventSeries,
                    date = eventDate,
                    attendees = attendees,
                    open_items = items
                )
            )
        }
        return summaries.sortedByDescending { it.date }
    }

    private suspend fun rewriteVaultReferences(oldName: String, newName: String, unlinkOnly: Boolean) {
        val files = storage.listMarkdownFiles()
        val linkRegex = Regex("\\[\\[${Regex.escape(oldName)}(\\|[^\\]]*)?\\]\\]")
        for (entry in files) {
            if (VaultStorageAdapter.isIgnoredForTaskScan(entry.relativePath)) continue
            val content = storage.readText(entry.relativePath) ?: continue
            if (!content.contains("[[$oldName")) continue
            val updated = if (unlinkOnly) {
                linkRegex.replace(content) { m -> m.groupValues[1].removePrefix("|").ifEmpty { oldName } }
            } else {
                linkRegex.replace(content) { m -> "[[$newName${m.groupValues[1]}]]" }
            }
            if (updated != content) {
                storage.writeText(entry.relativePath, updated)
            }
        }
    }

    private fun parseBlocks(body: String): List<NoteBlock> {
        val lines = body.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<NoteBlock>()
        val parentStack = mutableListOf<Pair<Int, String>>()
        var idx = 0
        for (rawLine in lines) {
            if (rawLine.isBlank()) continue
            val headingMatch = headingRegex.matchEntire(rawLine.trim())
            val taskMatch = taskLineRegex.matchEntire(rawLine)
            val listMatch = listLineRegex.matchEntire(rawLine)
            val (kind, depth) = when {
                headingMatch != null -> "heading" to headingMatch.groupValues[1].length
                taskMatch != null -> "task" to (taskMatch.groupValues[1].takeWhile { it.isWhitespace() }.length / 2)
                listMatch != null -> "list" to (listMatch.groupValues[1].length / 2)
                else -> "paragraph" to 0
            }
            while (parentStack.isNotEmpty() && parentStack.last().first >= depth) {
                parentStack.removeAt(parentStack.lastIndex)
            }
            val parentId = parentStack.lastOrNull()?.second
            val stableId = "blk-${sha256Hex("$idx:$rawLine").take(10)}"
            blocks.add(NoteBlock(stableId, kind, idx, depth, parentId, rawLine))
            if (kind == "heading" || kind == "list" || kind == "task") {
                parentStack.add(depth to stableId)
            }
            idx++
        }
        return blocks
    }

    private fun mapBlockIndicesToBodyLine(body: String): List<Int> {
        val lines = body.replace("\r\n", "\n").split('\n')
        val mapping = mutableListOf<Int>()
        lines.forEachIndexed { lineIdx, line ->
            if (line.isNotBlank()) mapping.add(lineIdx)
        }
        return mapping
    }

    private fun formatDailyDate(format: String, date: LocalDate): String {
        val javaFmt = format
            .replace("YYYY", "yyyy")
            .replace("DD", "dd")
        return runCatching { date.format(DateTimeFormatter.ofPattern(javaFmt)) }
            .getOrDefault(date.toString())
    }

    private fun enforceSizeLimit(content: String, path: String) {
        if (content.toByteArray().size > 5 * 1024 * 1024) {
            throw TaskUtilException(ErrorCode.USAGE_ERROR, "Note '$path' exceeds 5 MiB size limit")
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
