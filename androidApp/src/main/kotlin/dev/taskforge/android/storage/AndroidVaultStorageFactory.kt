package dev.taskforge.android.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import dev.taskforge.core.storage.NioVaultStorageAdapter
import dev.taskforge.core.storage.VaultStorageAdapter
import java.io.File

object AndroidVaultStorageFactory {
    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun tryResolveDirectPathFromTreeUri(uri: Uri): String? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        return resolveExternalDocId(docId, Environment.getExternalStorageDirectory().absolutePath)
    }

    internal fun resolveExternalDocId(docId: String, primaryRoot: String): String? {
        val parts = docId.split(':', limit = 2)
        if (parts.isEmpty()) return null
        val volume = parts[0]
        val rel = parts.getOrNull(1).orEmpty().trimStart('/')
        return when {
            volume.equals("primary", ignoreCase = true) -> {
                if (rel.isEmpty()) primaryRoot else "$primaryRoot/$rel"
            }
            volume.isNotBlank() -> {
                val base = "/storage/$volume"
                val candidate = if (rel.isEmpty()) base else "$base/$rel"
                if (File(candidate).exists()) candidate else null
            }
            else -> null
        }
    }

    fun hasVaultConfigured(prefs: AppPreferencesState): Boolean {
        return !prefs.vaultDirectPath.isNullOrBlank() || !prefs.vaultTreeUri.isNullOrBlank()
    }

    fun resolveDirectPath(prefs: AppPreferencesState): String? {
        return prefs.vaultDirectPath?.trim()?.takeIf { it.isNotEmpty() }
            ?: prefs.vaultTreeUri?.let { runCatching { tryResolveDirectPathFromTreeUri(Uri.parse(it)) }.getOrNull() }
    }

    fun isUsingDirectAccess(prefs: AppPreferencesState): Boolean {
        val directPath = resolveDirectPath(prefs) ?: return false
        if (!prefs.preferDirectFileAccess || !hasAllFilesAccess()) return false
        val dir = File(directPath)
        return dir.exists() && dir.isDirectory
    }

    fun describeStorageMode(prefs: AppPreferencesState): String {
        return if (isUsingDirectAccess(prefs)) {
            "Direct Filesystem (Fast)"
        } else {
            "SAF DocumentTree"
        }
    }

    fun create(context: Context, prefs: AppPreferencesState): VaultStorageAdapter? {
        if (isUsingDirectAccess(prefs)) {
            val directPath = resolveDirectPath(prefs)
            if (directPath != null) {
                return NioVaultStorageAdapter(File(directPath).toPath())
            }
        }
        val uriStr = prefs.vaultTreeUri?.takeIf { it.isNotBlank() } ?: return null
        return SafVaultStorageAdapter(context, Uri.parse(uriStr))
    }
}
