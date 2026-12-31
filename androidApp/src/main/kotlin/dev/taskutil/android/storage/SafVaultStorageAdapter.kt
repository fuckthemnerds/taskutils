package dev.taskutil.android.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.taskutil.core.storage.VaultFileEntry
import dev.taskutil.core.storage.VaultStorageAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal fun writeWithTempAndRollback(
    fileName: String,
    bytes: ByteArray,
    existingDocId: String?,
    readOriginal: (String) -> ByteArray?,
    createTemp: (String) -> String?,
    writeToDoc: (String, ByteArray) -> Unit,
    renameDoc: (String, String) -> String?,
    deleteDoc: (String) -> Boolean,
    createTarget: () -> String,
    onTargetIdChanged: (String) -> Unit
) {
    val suffix = UUID.randomUUID().toString().take(8)
    val tempName = ".taskutil-$suffix.tmp"

    if (existingDocId == null) {
        val tempId = runCatching { createTemp(tempName) }.getOrNull()
        if (tempId != null) {
            val swappedId = runCatching {
                writeToDoc(tempId, bytes)
                renameDoc(tempId, fileName)
            }.getOrNull()
            if (swappedId != null) {
                onTargetIdChanged(swappedId)
                return
            }
            runCatching { deleteDoc(tempId) }
        }
        val createdId = createTarget()
        try {
            writeToDoc(createdId, bytes)
            onTargetIdChanged(createdId)
        } catch (err: Throwable) {
            runCatching { deleteDoc(createdId) }
            throw err
        }
        return
    }

    val originalBytes = readOriginal(existingDocId)
    val tempId = runCatching { createTemp(tempName) }.getOrNull()
    if (tempId != null) {
        val tempWritten = runCatching { writeToDoc(tempId, bytes) }.isSuccess
        if (tempWritten) {
            val backupName = ".taskutil-bak-$suffix.tmp"
            val backupId = runCatching { renameDoc(existingDocId, backupName) }.getOrNull()
            if (backupId != null) {
                val swappedId = runCatching { renameDoc(tempId, fileName) }.getOrNull()
                if (swappedId != null) {
                    runCatching { deleteDoc(backupId) }
                    onTargetIdChanged(swappedId)
                    return
                }
                val restoredId = runCatching { renameDoc(backupId, fileName) }.getOrNull()
                if (restoredId != null) {
                    onTargetIdChanged(restoredId)
                } else if (originalBytes != null) {
                    val recreated = runCatching { createTarget() }.getOrNull()
                    if (recreated != null) {
                        runCatching { writeToDoc(recreated, originalBytes) }
                        onTargetIdChanged(recreated)
                    }
                }
                runCatching { deleteDoc(tempId) }
                error("Failed to rename temporary SAF document to $fileName")
            }
        }
        runCatching { deleteDoc(tempId) }
    }

    try {
        writeToDoc(existingDocId, bytes)
    } catch (err: Throwable) {
        if (originalBytes != null) {
            runCatching { writeToDoc(existingDocId, originalBytes) }
        }
        throw err
    }
}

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
        val parentDirId = ensureParentDirId(normalized)
        val fileName = normalized.substringAfterLast('/')
        val existingDocId = resolveDocumentId(normalized)
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDirId)

        writeWithTempAndRollback(
            fileName = fileName,
            bytes = bytes,
            existingDocId = existingDocId,
            readOriginal = { docId ->
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            },
            createTemp = { tempName ->
                DocumentsContract.createDocument(resolver, parentUri, "application/octet-stream", tempName)
                    ?.let { DocumentsContract.getDocumentId(it) }
            },
            writeToDoc = { docId, payload ->
                writeBytesToUri(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId), payload, normalized)
            },
            renameDoc = { docId, newName ->
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val renamedUri = DocumentsContract.renameDocument(resolver, docUri, newName) ?: return@writeWithTempAndRollback null
                if (queryDisplayName(renamedUri) == newName) {
                    DocumentsContract.getDocumentId(renamedUri)
                } else {
                    null
                }
            },
            deleteDoc = { docId ->
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                DocumentsContract.deleteDocument(resolver, docUri)
            },
            createTarget = {
                val createdUri = DocumentsContract.createDocument(resolver, parentUri, mimeTypeFor(fileName), fileName)
                    ?: error("Failed to create file $fileName")
                DocumentsContract.getDocumentId(createdUri)
            },
            onTargetIdChanged = { newId ->
                docIdByRelativePath[normalized] = newId
            }
        )
    }

    private fun writeBytesToUri(docUri: Uri, bytes: ByteArray, normalized: String) {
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
                    runCatching { pfd.fileDescriptor.sync() }
                }
            } ?: error("Unable to open SAF output stream for $normalized")
        }
    }

    private fun queryDisplayName(docUri: Uri): String? {
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return runCatching {
            resolver.query(docUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun mimeTypeFor(fileName: String): String = when {
        fileName.endsWith(".json", ignoreCase = true) -> "application/json"
        fileName.endsWith(".md", ignoreCase = true) -> "text/markdown"
        else -> "text/plain"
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

    private fun ensureParentDirId(normalizedRelPath: String): String {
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
        return currentDirId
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
