package com.hanaretamae.kaede.core.settings

import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.GalleryScanSummary
import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.repository.VaultSelectionRepository
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class VaultSessionOpenerTest {
    private val root = Files.createTempDirectory("kaede-vault-opener-test").toFile()

    @AfterTest
    fun deleteRoot() {
        root.deleteRecursively()
    }

    private class FakeVaultSelection(var saveFails: Boolean = false) : VaultSelectionRepository {
        var selected: String? = null
        override suspend fun prepare(privateDataDirectory: String, vaultLocator: String) =
            RepositoryResult.Success(Unit)
        override suspend fun loadSelected(privateDataDirectory: String) =
            RepositoryResult.Success(selected)
        override suspend fun saveSelected(
            privateDataDirectory: String,
            vaultLocator: String,
        ): RepositoryResult<String> = if (saveFails) {
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        } else {
            selected = vaultLocator
            RepositoryResult.Success(vaultLocator)
        }
        override suspend fun clearSelectedData(
            privateDataDirectory: String,
            expectedVaultLocator: String,
        ): RepositoryResult<Unit> {
            selected = null
            return RepositoryResult.Success(Unit)
        }
    }

    private class FakeSettings(private val loaded: RepositoryResult<GallerySettings>) :
        SettingsRepository {
        override suspend fun load() = loaded
        override suspend fun save(settings: GallerySettings) = RepositoryResult.Success(Unit)
    }

    private class FakeSession : GallerySessionHandle {
        var closed = false
        override val gallery: GalleryRepository get() = error("not used")
        override val initialScan = GalleryScanSummary(notesIndexed = 0, warnings = 0)
        override suspend fun rescan() = RepositoryResult.Success(initialScan)
        override fun close() {
            closed = true
        }
    }

    @Test
    fun opensWritesTagSettingsAndSavesTheSelection() = runTest {
        val selection = FakeVaultSelection()
        val settings = GallerySettings(galleryTagPrefixes = listOf("fictional/one"))
        val opener = VaultSessionOpener(
            selection,
            FakeSettings(RepositoryResult.Success(settings)),
            root.path,
        )
        val session = FakeSession()
        val result = opener.open("/fictional/vault") { RepositoryResult.Success(session) }

        assertEquals(VaultOpenResult.Opened(session, settings), result)
        assertEquals("/fictional/vault", selection.selected)
        assertTrue(File(root, PrivateDataFiles.RUST_TAG_SETTINGS_FILE_NAME).isFile)
        assertEquals(File(root, "gallery.sqlite").path, opener.indexPath)
        assertFalse(opener.indexExists)
    }

    @Test
    fun closesTheSessionWhenTheSelectionCannotBeSaved() = runTest {
        val session = FakeSession()
        val result = VaultSessionOpener(
            FakeVaultSelection(saveFails = true),
            FakeSettings(RepositoryResult.Success(GallerySettings())),
            root.path,
        ).open("/fictional/vault") { RepositoryResult.Success(session) }

        assertEquals(VaultOpenResult.Failed(RepositoryError.STORAGE_UNAVAILABLE, GallerySettings()), result)
        assertTrue(session.closed)
    }

    @Test
    fun doesNotOpenWhenSettingsCannotBeLoaded() = runTest {
        var opened = false
        val result = VaultSessionOpener(
            FakeVaultSelection(),
            FakeSettings(RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)),
            root.path,
        ).open("/fictional/vault") {
            opened = true
            RepositoryResult.Success(FakeSession())
        }

        val failed = assertIs<VaultOpenResult.Failed>(result)
        assertNull(failed.settings)
        assertFalse(opened)
    }
}
