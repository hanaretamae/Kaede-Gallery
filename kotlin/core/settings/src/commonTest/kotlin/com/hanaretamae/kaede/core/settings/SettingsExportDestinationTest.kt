package com.hanaretamae.kaede.core.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsExportDestinationTest {
    private val external = SettingsExportDestination.EXTERNAL_STORAGE_AUTHORITY

    private fun inside(vaultId: String, folderId: String, folderAuthority: String? = external) =
        SettingsExportDestination.mayBeInsideVault(external, vaultId, folderAuthority, folderId)

    @Test
    fun rejectsTheVaultAndItsDescendantsOnExternalStorage() {
        assertTrue(inside("primary:Notes/Vault", "primary:Notes/Vault"))
        assertTrue(inside("primary:Notes/Vault", "primary:Notes/Vault/Attachments"))
        assertTrue(inside("primary:Notes/Vault", "primary:Notes/Vault/a/b"))
    }

    @Test
    fun allowsSiblingsAndAncestorsOnExternalStorage() {
        assertFalse(inside("primary:Notes/Vault", "primary:Notes/Vault Backup"))
        assertFalse(inside("primary:Notes/Vault", "primary:Notes/Vault2/Exports"))
        assertFalse(inside("primary:Notes/Vault", "primary:Notes"))
        assertFalse(inside("primary:Notes/Vault", "primary:Download"))
        assertFalse(inside("primary:Notes/Vault", "1234-ABCD:Notes/Vault"))
    }

    @Test
    fun rejectsEveryFolderOnTheRootWhenTheVaultIsAStorageRoot() {
        assertTrue(inside("primary:", "primary:Download"))
        assertFalse(inside("primary:", "1234-ABCD:Download"))
    }

    @Test
    fun allowsFoldersOnAnotherProvider() {
        assertFalse(inside("primary:Notes/Vault", "downloads", folderAuthority = "com.example.other"))
    }

    @Test
    fun rejectsUnverifiableFoldersOnTheSameNonExternalProvider() {
        val other = "com.example.cloud"
        assertTrue(SettingsExportDestination.mayBeInsideVault(other, "vault", other, "exports"))
    }
}
