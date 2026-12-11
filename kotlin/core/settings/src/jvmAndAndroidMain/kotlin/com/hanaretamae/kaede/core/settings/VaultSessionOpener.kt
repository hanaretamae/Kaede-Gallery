package com.hanaretamae.kaede.core.settings

import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.repository.VaultSelectionRepository
import java.io.File

/**
 * The steps of opening a Vault that Android and desktop share. Each platform finds the Vault,
 * releases what it holds for a replaced Vault, and opens the session itself.
 */
class VaultSessionOpener(
    private val vaultRepository: VaultSelectionRepository,
    private val settingsRepository: SettingsRepository,
    val privateDataDirectory: String,
) {
    val indexPath: String get() = File(privateDataDirectory, INDEX_FILE_NAME).path
    val thumbnailCachePath: String get() = File(privateDataDirectory, THUMBNAIL_DIRECTORY_NAME).path

    /** Whether an index from an earlier session exists, so opening can skip the initial scan. */
    val indexExists: Boolean get() = File(indexPath).isFile

    suspend fun selectedVault(): RepositoryResult<String?> =
        vaultRepository.loadSelected(privateDataDirectory)

    /** Deletes the index and selection of [vault]. */
    suspend fun forget(vault: String): RepositoryResult<Unit> =
        vaultRepository.clearSelectedData(privateDataDirectory, vault)

    /**
     * Loads the settings, writes the tag settings the Rust core reads, opens the session with
     * [openSession], and saves [vault] as the selection. A session whose selection could not be
     * saved is closed.
     */
    suspend fun open(
        vault: String,
        openSession: suspend () -> RepositoryResult<GallerySessionHandle>,
    ): VaultOpenResult {
        val settings = when (val loaded = settingsRepository.load()) {
            is RepositoryResult.Failure -> return VaultOpenResult.Failed(loaded.error, null)
            is RepositoryResult.Success -> loaded.value
        }
        val written = PrivateDataFiles.syncRustTagSettings(File(privateDataDirectory), settings)
        if (written is RepositoryResult.Failure) return VaultOpenResult.Failed(written.error, settings)
        val session = when (val opened = openSession()) {
            is RepositoryResult.Failure -> return VaultOpenResult.Failed(opened.error, settings)
            is RepositoryResult.Success -> opened.value
        }
        return when (val saved = vaultRepository.saveSelected(privateDataDirectory, vault)) {
            is RepositoryResult.Failure -> {
                session.close()
                VaultOpenResult.Failed(saved.error, settings)
            }
            is RepositoryResult.Success -> VaultOpenResult.Opened(session, settings)
        }
    }

    private companion object {
        const val INDEX_FILE_NAME = "gallery.sqlite"
        const val THUMBNAIL_DIRECTORY_NAME = "thumbnails"
    }
}

sealed interface VaultOpenResult {
    data class Opened(val session: GallerySessionHandle, val settings: GallerySettings) : VaultOpenResult

    /** [settings] are the loaded settings, or null when loading them failed. */
    data class Failed(val error: RepositoryError, val settings: GallerySettings?) : VaultOpenResult
}
