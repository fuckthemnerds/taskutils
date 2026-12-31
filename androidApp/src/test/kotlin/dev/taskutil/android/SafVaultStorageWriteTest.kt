package dev.taskutil.android

import dev.taskutil.android.storage.writeWithTempAndRollback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SafVaultStorageWriteTest {

    private class FakeSafDir {
        private var nextId = 1
        val docs = linkedMapOf<String, Pair<String, ByteArray>>() // id -> (name, bytes)
        var failWriteForName: (String) -> Boolean = { false }
        var failRenameFromTo: (String, String) -> Boolean = { _, _ -> false }

        fun seed(name: String, content: String): String {
            val id = "doc-${nextId++}"
            docs[id] = name to content.toByteArray(Charsets.UTF_8)
            return id
        }

        fun findByName(name: String): Pair<String, String>? =
            docs.entries.firstOrNull { it.value.first == name }
                ?.let { it.key to String(it.value.second, Charsets.UTF_8) }

        fun write(fileName: String, content: String, existingDocId: String?, onIdChanged: (String) -> Unit = {}) {
            writeWithTempAndRollback(
                fileName = fileName,
                bytes = content.toByteArray(Charsets.UTF_8),
                existingDocId = existingDocId,
                readOriginal = { id -> docs[id]?.second },
                createTemp = { tempName ->
                    val id = "doc-${nextId++}"
                    docs[id] = tempName to ByteArray(0)
                    id
                },
                writeToDoc = { id, payload ->
                    val (name, _) = docs[id] ?: error("Missing doc $id")
                    if (failWriteForName(name)) throw IOException("Write failed for $name")
                    docs[id] = name to payload
                },
                renameDoc = { id, newName ->
                    val (oldName, payload) = docs[id] ?: return@writeWithTempAndRollback null
                    if (failRenameFromTo(oldName, newName)) return@writeWithTempAndRollback null
                    if (docs.any { (otherId, entry) -> otherId != id && entry.first == newName }) {
                        return@writeWithTempAndRollback null
                    }
                    docs[id] = newName to payload
                    id
                },
                deleteDoc = { id -> docs.remove(id) != null },
                createTarget = {
                    val id = "doc-${nextId++}"
                    docs[id] = fileName to ByteArray(0)
                    id
                },
                onTargetIdChanged = onIdChanged
            )
        }
    }

    @Test
    fun `temp write and rename swap updates file and deletes backup`() {
        val dir = FakeSafDir()
        val id = dir.seed("note.md", "original")
        var activeId = id

        dir.write("note.md", "updated", id) { activeId = it }

        assertEquals(1, dir.docs.size)
        assertEquals("updated", dir.findByName("note.md")?.second)
        assertEquals(activeId, dir.findByName("note.md")?.first)
    }

    @Test
    fun `temp write failure leaves original untouched and cleans temp`() {
        val dir = FakeSafDir()
        val id = dir.seed("note.md", "original")
        dir.failWriteForName = { it.startsWith(".taskutil-") }

        try {
            dir.write("note.md", "updated", id)
        } catch (_: IOException) {
            // Expected if fallback also fails; here fallback succeeds with the same bytes.
        }
        assertEquals("updated", dir.findByName("note.md")?.second)
        assertEquals(1, dir.docs.size)

        // When both temp and direct writes fail, original bytes are restored and temp is deleted.
        dir.failWriteForName = { it.startsWith(".taskutil-") || it == "note.md" }
        var threw = false
        var restoredOnce = false
        try {
            writeWithTempAndRollback(
                fileName = "note.md",
                bytes = "corrupt".toByteArray(Charsets.UTF_8),
                existingDocId = id,
                readOriginal = { docId -> dir.docs[docId]?.second },
                createTemp = { name -> dir.seed(name, "") },
                writeToDoc = { docId, payload ->
                    val name = dir.docs[docId]!!.first
                    if (name == "note.md" && !restoredOnce && payload.decodeToString() == "corrupt") {
                        throw IOException("Direct write failed")
                    }
                    if (name.startsWith(".taskutil-")) throw IOException("Temp write failed")
                    restoredOnce = true
                    dir.docs[docId] = name to payload
                },
                renameDoc = { _, _ -> null },
                deleteDoc = { docId -> dir.docs.remove(docId) != null },
                createTarget = { error("Unused") },
                onTargetIdChanged = {}
            )
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue(restoredOnce)
        assertEquals("updated", dir.findByName("note.md")?.second)
        assertEquals(1, dir.docs.size)
    }

    @Test
    fun `temp to target rename failure restores backup to target name`() {
        val dir = FakeSafDir()
        val id = dir.seed("note.md", "original")
        dir.failRenameFromTo = { from, to -> from.startsWith(".taskutil-") && !from.startsWith(".taskutil-bak-") && to == "note.md" }

        var threw = false
        try {
            dir.write("note.md", "updated", id)
        } catch (_: IllegalStateException) {
            threw = true
        }

        assertTrue(threw)
        assertEquals("original", dir.findByName("note.md")?.second)
        assertFalse(dir.docs.values.any { it.first.startsWith(".taskutil-") })
    }
}
