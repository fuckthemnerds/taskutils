package dev.taskforge.android.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.taskforge.core.storage.VaultFileEntry
import dev.taskforge.core.storage.VaultStorageAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

class SafVaultStorageAdapter(
    private val context: Context,
    private val treeUri: Uri
) : VaultStorageAdapter {

    private val resolver: ContentResolver = context.contentResolver
    private val docIdByRelativePath = ConcurrentHashMap<String, String>()
    private val dirIdByRelativePath = ConcurrentHashMap<String, String>()

    override suspend fun listMarkdownFiles(): List<VaultFileEntry> {
        return listFiles("", recursive = true).filter { it.relativePath.endsWith(".md", ignoreCase = true) }
    }

    override suspend fun listFiles(relativeFolder: String, recursive: Boolean): List<VaultFileEntry> = withContext(Dispatchers.IO) {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val cleanFolder = relativeFolder.replace('\\', '/').trim('/')
        if (cleanFolder.isEmpty()) {
            docIdByRelativePath.clear()
            dirIdByRelativePath.clear()
            dirIdByRelativePath[""] = rootDocId
            val entries = mutableListOf<VaultFileEntry>()
            traverseDirectory(rootDocId, "", recursive, allowDotFolders = false, entries)
            return@withContext entries.sortedBy { it.relativePath }
        }

        val parts = cleanFolder.split('/').filter { it.isNotEmpty() }
        var currentDirId = rootDocId
        for (part in parts) {
            currentDirId = findChildId(currentDirId, part, expectDir = true) ?: return@withContext emptyList()
        }
        dirIdByRelativePath[cleanFolder] = currentDirId
        val entries = mutableListOf<VaultFileEntry>()
        traverseDirectory(currentDirId, cleanFolder, recursive, allowDotFolders = cleanFolder.startsWith("."), entries)
        entries.sortedBy { it.relativePath }
    }

    private fun traverseDirectory(
        dirDocId: String,
        relPrefix: String,
        recursive: Boolean,
        allowDotFolders: Boolean,
        outEntries: MutableList<VaultFileEntry>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )

        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (cursor.moveToNext()) {
                val childDocId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                val lastMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L

                val relPath = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                if (isDir) {
                    if (!allowDotFolders && (name.startsWith(".") || name in setOf("Attachments", "Templates"))) {
                        continue
                    }
                    dirIdByRelativePath[relPath] = childDocId
                    if (recursive) {
                        traverseDirectory(childDocId, relPath, true, allowDotFolders, outEntries)
                    }
                } else {
                    docIdByRelativePath[relPath] = childDocId
                    outEntries.add(
                        VaultFileEntry(
                            relativePath = relPath,
                            lastModifiedMillis = lastMod,
                            sizeBytes = size
                        )
                    )
                }
            }
        }
    }

    override suspend fun readText(relativePath: String): String? = withContext(Dispatchers.IO) {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val docId = resolveDocumentId(normalized) ?: return@withContext null
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        resolver.openInputStream(docUri)?.use { input ->
            input.bufferedReader(StandardCharsets.UTF_8).readText()
        }
    }

    override suspend fun writeText(relativePath: String, content: String): Unit = withContext(Dispatchers.IO) {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val existingDocId = resolveDocumentId(normalized)
        val docId = existingDocId ?: createDocumentWithParents(normalized)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        val wroteWithWt = runCatching {
            resolver.openOutputStream(docUri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } != null
        }.getOrDefault(false)

        if (!wroteWithWt) {
            resolver.openFileDescriptor(docUri, "rwt")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.channel.truncate(0)
                    out.write(bytes)
                    out.flush()
                }
            } ?: error("Unable to open SAF output stream for $normalized")
        }
    }

    override suspend fun delete(relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val docId = resolveDocumentId(normalized) ?: return@withContext false
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val deleted = DocumentsContract.deleteDocument(resolver, docUri)
        if (deleted) {
            docIdByRelativePath.remove(normalized)
        }
        deleted
    }

    private fun resolveDocumentId(normalizedRelPath: String): String? {
        docIdByRelativePath[normalizedRelPath]?.let { return it }
        val parts = normalizedRelPath.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        var currentDirId = DocumentsContract.getTreeDocumentId(treeUri)
        for (i in 0 until parts.size - 1) {
            currentDirId = findChildId(currentDirId, parts[i], expectDir = true) ?: return null
        }
        val fileId = findChildId(currentDirId, parts.last(), expectDir = false) ?: return null
        docIdByRelativePath[normalizedRelPath] = fileId
        return fileId
    }

    private fun createDocumentWithParents(normalizedRelPath: String): String {
        val parts = normalizedRelPath.split('/').filter { it.isNotEmpty() }
        require(parts.isNotEmpty()) { "Invalid empty relative path" }

        var currentDirId = DocumentsContract.getTreeDocumentId(treeUri)
        var currentPrefix = ""
        for (i in 0 until parts.size - 1) {
            val dirName = parts[i]
            currentPrefix = if (currentPrefix.isEmpty()) dirName else "$currentPrefix/$dirName"
            val existing = dirIdByRelativePath[currentPrefix]
                ?: findChildId(currentDirId, dirName, expectDir = true)
            currentDirId = if (existing != null) {
                existing
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDirId)
                val createdUri = DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    dirName
                ) ?: error("Failed to create directory $dirName")
                DocumentsContract.getDocumentId(createdUri)
            }
            dirIdByRelativePath[currentPrefix] = currentDirId
        }

        val fileName = parts.last()
        val existingFile = findChildId(currentDirId, fileName, expectDir = false)
        if (existingFile != null) {
            docIdByRelativePath[normalizedRelPath] = existingFile
            return existingFile
        }

        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDirId)
        val mimeType = when {
            fileName.endsWith(".json", ignoreCase = true) -> "application/json"
            fileName.endsWith(".md", ignoreCase = true) -> "text/markdown"
            else -> "text/plain"
        }
        val createdUri = DocumentsContract.createDocument(
            resolver,
            parentUri,
            mimeType,
            fileName
        ) ?: error("Failed to create file $fileName")
        val newId = DocumentsContract.getDocumentId(createdUri)
        docIdByRelativePath[normalizedRelPath] = newId
        return newId
    }

    private fun findChildId(parentDocId: String, displayName: String, expectDir: Boolean): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                if (name == displayName) {
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir == expectDir) {
                        return cursor.getString(idIdx)
                    }
                }
            }
        }
        return null
    }
}
