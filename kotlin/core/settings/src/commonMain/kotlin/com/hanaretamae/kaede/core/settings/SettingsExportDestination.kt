package com.hanaretamae.kaede.core.settings

/**
 * Decides from Storage Access Framework document IDs whether a settings
 * export folder may lie inside the Vault, for Android versions before API 29
 * that lack `DocumentsContract.isChildDocument`.
 *
 * Settings must never be written into the Vault, so a folder on the same
 * provider is treated as inside the Vault unless the provider's ID scheme
 * proves otherwise.
 */
object SettingsExportDestination {
    /** Authority of the platform `ExternalStorageProvider`, whose IDs are `root:relative/path`. */
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun mayBeInsideVault(
        vaultAuthority: String?,
        vaultDocumentId: String,
        folderAuthority: String?,
        folderDocumentId: String,
    ): Boolean {
        if (vaultAuthority != folderAuthority) return false
        if (vaultAuthority != EXTERNAL_STORAGE_AUTHORITY) return true
        if (folderDocumentId == vaultDocumentId) return true
        if (!folderDocumentId.startsWith(vaultDocumentId)) return false
        // A Vault at a storage root ("primary:") contains every path on that root;
        // otherwise only paths continuing with a separator are descendants.
        return vaultDocumentId.endsWith(':') ||
            vaultDocumentId.endsWith('/') ||
            folderDocumentId[vaultDocumentId.length] == '/'
    }
}
