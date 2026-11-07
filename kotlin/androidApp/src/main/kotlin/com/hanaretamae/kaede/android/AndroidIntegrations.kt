@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import android.app.WallpaperManager
import android.content.ClipData
import android.content.Intent
import android.content.Context
import android.provider.DocumentsContract
import android.net.Uri
import android.os.Build

internal fun androidObsidianOpenUri(vaultTreeUri: Uri, notePath: String): Uri? {
    if (!isSafeRelativeNotePath(notePath)) return null
    val vaultDocumentId = try {
        DocumentsContract.getTreeDocumentId(vaultTreeUri)
    } catch (_: IllegalArgumentException) {
        return null
    } catch (_: SecurityException) {
        return null
    }
    val vaultName = vaultDocumentId.substringAfter(':', vaultDocumentId).substringAfterLast('/')
    if (vaultName.isBlank()) return null
    return Uri.Builder()
        .scheme("obsidian")
        .authority("open")
        .appendQueryParameter("vault", vaultName)
        .appendQueryParameter("file", notePath)
        .build()
}

internal fun isSafeRelativeNotePath(notePath: String): Boolean {
    if (notePath.isBlank() || notePath.startsWith('/') || '\\' in notePath) return false
    return notePath.split('/').none { it.isEmpty() || it == "." || it == ".." }
}

internal fun createAndroidMediaIntent(
    context: Context,
    uri: Uri,
    relativePath: String,
    reveal: Boolean,
    wallpaper: Boolean,
): Intent {
    val extension = relativePath.substringAfterLast('.', "").lowercase()
    val mimeType = android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(extension)
    if (wallpaper) {
        require(mimeType?.startsWith("image/") == true) { "Wallpaper action requires an image" }
        val clip = ClipData.newRawUri("", uri)
        val cropIntent = if (Build.VERSION.SDK_INT >= 24) {
            try {
                WallpaperManager.getInstance(context).getCropAndSetWallpaperIntent(uri)
            } catch (_: IllegalArgumentException) {
                null
            }
        } else {
            null
        }
        val intent = cropIntent ?: Intent(Intent.ACTION_ATTACH_DATA).apply {
            setDataAndType(uri, mimeType)
            putExtra("mimeType", mimeType)
        }
        return intent.apply {
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, if (reveal) "*/*" else mimeType ?: "*/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
