package dev.taskutil.core.storage

import kotlinx.serialization.Serializable

@Serializable
data class VaultFileEntry(
    val relativePath: String,
    val lastModifiedMillis: Long,
    val sizeBytes: Long
)

interface VaultStorageAdapter {
    suspend fun listMarkdownFiles(): List<VaultFileEntry>
    suspend fun listFiles(relativeFolder: String = "", recursive: Boolean = true): List<VaultFileEntry>
    suspend fun readText(relativePath: String): String?
    suspend fun writeText(relativePath: String, content: String)
    suspend fun delete(relativePath: String): Boolean
    suspend fun move(fromRelativePath: String, toRelativePath: String): Boolean {
        val normFrom = fromRelativePath.replace('\\', '/').trim('/')
        val normTo = toRelativePath.replace('\\', '/').trim('/')
        if (normFrom == normTo) return readText(fromRelativePath) != null
        val content = readText(fromRelativePath) ?: return false
        writeText(toRelativePath, content)
        return delete(fromRelativePath)
    }

    companion object {
        val IGNORED_ROOT_DIRS = setOf(
            ".obsidian",
            ".trash",
            ".git",
            ".omo",
            ".typst",
            ".taskutil",
            "Attachments",
            "Templates"
        )

        fun isSyncConflictFilename(path: String): Boolean {
            val fileName = path.replace('\\', '/').substringAfterLast('/')
            return fileName.contains(".sync-conflict-", ignoreCase = true) ||
                fileName.contains("sync-conflict", ignoreCase = true)
        }

        fun isIgnoredForTaskScan(
            relativePath: String,
            extraExcludedFolders: List<String> = emptyList(),
            excludedPatterns: List<String> = emptyList()
        ): Boolean {
            val normalized = relativePath.replace('\\', '/').trimStart('/')
            if (isSyncConflictFilename(normalized)) {
                return true
            }
            val firstSegment = normalized.substringBefore('/')
            if (firstSegment in IGNORED_ROOT_DIRS ||
                normalized.contains("/.obsidian/") ||
                normalized.contains("/.trash/") ||
                normalized == "taskutil/Settings" ||
                normalized.startsWith("taskutil/Settings/") ||
                normalized == "TaskUtil/Settings" ||
                normalized.startsWith("TaskUtil/Settings/")
            ) {
                return true
            }
            for (folder in extraExcludedFolders) {
                val cleanFolder = folder.replace('\\', '/').trim('/')
                if (cleanFolder.isNotEmpty() && (normalized == cleanFolder || normalized.startsWith("$cleanFolder/"))) {
                    return true
                }
            }
            val fileName = normalized.substringAfterLast('/')
            for (pattern in excludedPatterns) {
                if (pattern.isNotBlank() && fileName.contains(pattern, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }
}
