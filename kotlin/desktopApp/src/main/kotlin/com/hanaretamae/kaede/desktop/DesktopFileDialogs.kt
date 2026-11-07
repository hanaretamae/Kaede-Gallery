@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.desktop




import com.hanaretamae.kaede.ui.gallery.GalleryPlatformStrings
import java.awt.EventQueue
import java.awt.FileDialog
import java.io.IOException
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileSystemView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

internal suspend fun chooseVaultDirectory(strings: GalleryPlatformStrings): String? {
    if (isLinuxDesktop()) {
        try {
            return withContext(Dispatchers.IO) {
                LinuxPortalDirectoryPicker.chooseDirectory(strings.selectVault)
            }?.toString()
        } catch (failure: IOException) {
            if (!shouldUseSwingFallback(failure)) throw failure
            return chooseVaultDirectoryWithSwing("${strings.folderPickerFailed} ${strings.selectVault}")
        }
    }
    if (isWindowsDesktop()) {
        try {
            return withContext(Dispatchers.IO) { chooseWindowsDirectory(strings.selectVault) }
        } catch (_: IOException) {
            return chooseVaultDirectoryWithSwing(strings.selectVault)
        }
    }
    return chooseVaultDirectoryWithSwing(strings.selectVault)
}

internal suspend fun chooseVaultDirectoryWithSwing(
    dialogTitle: String,
): String? = withContext(Dispatchers.IO) {
    runOnAwtEventThread {
        val chooser = JFileChooser(FileSystemView.getFileSystemView().homeDirectory).apply {
            this.dialogTitle = dialogTitle
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile?.path
        } else {
            null
        }
    }
}

internal fun <T> runOnAwtEventThread(action: () -> T): T {
    if (EventQueue.isDispatchThread()) return action()
    val result = AtomicReference<Result<T>?>(null)
    EventQueue.invokeAndWait { result.set(runCatching(action)) }
    return requireNotNull(result.get()).getOrThrow()
}

internal suspend fun showVaultDirectoryPickerError(strings: GalleryPlatformStrings) {
    withContext(Dispatchers.IO) {
        runOnAwtEventThread {
            JOptionPane.showMessageDialog(
                null,
                strings.folderPickerNotOpened,
                "Kaede Gallery",
                JOptionPane.ERROR_MESSAGE,
            )
        }
    }
}

internal suspend fun importSettingsFile(
    strings: GalleryPlatformStrings,
    onImported: (String) -> Unit,
) {
    try {
        val selected = chooseSettingsPath(save = false) ?: return
        onImported(withContext(Dispatchers.IO) { DesktopSettingsTransfer.read(selected) })
    } catch (_: IOException) {
        showSettingsTransferError(strings)
    } catch (_: SecurityException) {
        showSettingsTransferError(strings)
    } catch (_: IllegalArgumentException) {
        showSettingsTransferError(strings)
    }
}

internal suspend fun exportSettingsFile(
    strings: GalleryPlatformStrings,
    content: String,
    vaultPath: String?,
) {
    try {
        val selected = chooseSettingsPath(
            save = true,
            fileName = "kaede-gallery-settings.kgsettings",
        ) ?: return
        val vault = vaultPath?.let(::desktopPathOf)
            ?: throw IOException("No Vault is selected.")
        withContext(Dispatchers.IO) {
            DesktopSettingsTransfer.write(selected, content, vault)
        }
    } catch (_: IOException) {
        showSettingsTransferError(strings)
    } catch (_: SecurityException) {
        showSettingsTransferError(strings)
    } catch (_: IllegalArgumentException) {
        showSettingsTransferError(strings)
    }
}

internal suspend fun chooseSettingsPath(save: Boolean, fileName: String? = null): Path? {
    if (isLinuxDesktop()) {
        try {
            return withContext(Dispatchers.IO) {
                if (save) {
                    LinuxPortalDirectoryPicker.saveFile(
                        "Export Kaede Gallery settings",
                        fileName ?: "kaede-gallery-settings.kgsettings",
                    )
                } else {
                    LinuxPortalDirectoryPicker.chooseFile("Import Kaede Gallery settings")
                }
            }
        } catch (failure: IOException) {
            if (!shouldUseSwingFallback(failure)) throw failure
        }
    }
    val chooser = FileDialog(
        null as java.awt.Frame?,
        "Kaede Gallery settings",
        if (save) FileDialog.SAVE else FileDialog.LOAD,
    ).apply {
        if (save) file = fileName ?: "kaede-gallery-settings.kgsettings"
    }
    chooser.isVisible = true
    val selectedFile = chooser.file ?: return null
    val selectedDirectory = chooser.directory ?: return null
    return Path.of(selectedDirectory, selectedFile)
}

internal fun showSettingsTransferError(strings: GalleryPlatformStrings) {
    JOptionPane.showMessageDialog(
        null,
        strings.settingsFileTransferFailed,
        "Kaede Gallery",
        JOptionPane.ERROR_MESSAGE,
    )
}
