package dev.taskforge.android.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.AppPreferencesState
import java.io.File

object ExternalAppLauncher {
    fun resolveVaultName(prefs: AppPreferencesState): String? {
        val direct = AndroidVaultStorageFactory.resolveDirectPath(prefs)
        if (!direct.isNullOrBlank()) {
            val name = File(direct).name
            if (name.isNotBlank()) return name
        }
        val uriStr = prefs.vaultTreeUri ?: return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uriStr)) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val seg = docId.substringAfter(':', docId).trimEnd('/').substringAfterLast('/')
            if (seg.isNotBlank()) return seg
        }
        return null
    }

    fun openInObsidian(context: Context, prefs: AppPreferencesState, relativePath: String): Boolean {
        val vaultName = resolveVaultName(prefs)
        val fileNoExt = relativePath.removeSuffix(".md")
        val uriStr = if (!vaultName.isNullOrBlank()) {
            "obsidian://open?vault=${Uri.encode(vaultName)}&file=${Uri.encode(fileNoExt)}"
        } else {
            "obsidian://open?file=${Uri.encode(fileNoExt)}"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
