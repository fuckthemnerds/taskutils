package dev.taskutil.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

class NioVaultStorageAdapter(
    private val vaultRoot: Path
) : VaultStorageAdapter {

    override suspend fun listMarkdownFiles(): List<VaultFileEntry> {
        return listFiles("", recursive = true).filter { it.relativePath.endsWith(".md", ignoreCase = true) }
    }

    override suspend fun listFiles(relativeFolder: String, recursive: Boolean): List<VaultFileEntry> = withContext(Dispatchers.IO) {
        val cleanFolder = relativeFolder.replace('\\', '/').trim('/')
        val baseDir = if (cleanFolder.isEmpty()) vaultRoot else resolveSafe(cleanFolder)
        if (!Files.exists(baseDir) || !Files.isDirectory(baseDir)) return@withContext emptyList()

        val allowDotFolder = cleanFolder.startsWith(".")
        val entries = mutableListOf<VaultFileEntry>()
        val maxDepth = if (recursive) Int.MAX_VALUE else 1

        Files.walkFileTree(baseDir, emptySet(), maxDepth, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (dir != baseDir) {
                    val name = dir.fileName?.toString() ?: ""
                    if (!allowDotFolder && (name in setOf(".git", ".obsidian", ".trash") || name.startsWith("."))) {
                        return FileVisitResult.SKIP_SUBTREE
                    }
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) {
                    val rel = vaultRoot.relativize(file).toString().replace('\\', '/')
                    entries.add(
                        VaultFileEntry(
                            relativePath = rel,
                            lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                            sizeBytes = attrs.size()
                        )
                    )
                }
                return FileVisitResult.CONTINUE
            }
        })
        entries.sortedBy { it.relativePath }
    }

    override suspend fun readText(relativePath: String): String? = withContext(Dispatchers.IO) {
        val target = resolveSafe(relativePath)
        if (!Files.exists(target) || !Files.isRegularFile(target)) return@withContext null
        String(Files.readAllBytes(target), StandardCharsets.UTF_8)
    }

    override suspend fun writeText(relativePath: String, content: String): Unit = withContext(Dispatchers.IO) {
        val target = resolveSafe(relativePath)
        target.parent?.let { Files.createDirectories(it) }
        val tmp = Files.createTempFile(target.parent, ".taskutil-", ".tmp")
        try {
            Files.write(tmp, content.toByteArray(StandardCharsets.UTF_8))
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: UnsupportedOperationException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    override suspend fun delete(relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val target = resolveSafe(relativePath)
        Files.deleteIfExists(target)
    }

    override suspend fun move(fromRelativePath: String, toRelativePath: String): Boolean = withContext(Dispatchers.IO) {
        val src = resolveSafe(fromRelativePath)
        if (!Files.exists(src)) return@withContext false
        val dest = resolveSafe(toRelativePath)
        if (src == dest) return@withContext true
        dest.parent?.let { Files.createDirectories(it) }
        Files.move(src, dest, StandardCopyOption.REPLACE_EXISTING)
        true
    }

    private fun resolveSafe(relativePath: String): Path {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val resolved = vaultRoot.resolve(normalized).normalize()
        require(resolved.startsWith(vaultRoot.normalize())) {
            "Path escapes vault root: $relativePath"
        }
        return resolved
    }
}
