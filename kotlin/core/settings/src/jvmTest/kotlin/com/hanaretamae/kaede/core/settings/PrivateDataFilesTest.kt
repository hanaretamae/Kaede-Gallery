package com.hanaretamae.kaede.core.settings

import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class PrivateDataFilesTest {
    private val root = Files.createTempDirectory("kaede-private-data-test").toFile()

    @AfterTest
    fun deleteRoot() {
        root.deleteRecursively()
    }

    private fun encoded(prefixes: List<String>) =
        GalleryTagCategoryCodec.encodeRustSettings(prefixes, null)

    @Test
    fun writesTagSettingsIntoANewDirectoryAndReplacesThem() = runTest {
        val directory = File(root, "data")
        assertEquals(
            RepositoryResult.Success(Unit),
            PrivateDataFiles.writeRustTagSettings(directory, listOf("source/art"), null),
        )
        assertEquals(
            RepositoryResult.Success(Unit),
            PrivateDataFiles.writeRustTagSettings(directory, listOf("fictional/one"), null),
        )
        val file = File(directory, PrivateDataFiles.RUST_TAG_SETTINGS_FILE_NAME)
        assertEquals(encoded(listOf("fictional/one")), file.readText())
        assertEquals(listOf(file.name), directory.list()!!.toList(), "no temporary file is left")
    }

    @Test
    fun refusesToWriteThroughASymbolicLink() = runTest {
        val directory = File(root, "data").apply { mkdirs() }
        val outside = File(root, "outside.json").apply { writeText("kept") }
        val link = Files.createSymbolicLink(
            File(directory, PrivateDataFiles.RUST_TAG_SETTINGS_FILE_NAME).toPath(),
            outside.toPath(),
        )
        assertEquals(
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE),
            PrivateDataFiles.writeRustTagSettings(directory, listOf("source/art"), null),
        )
        assertEquals("kept", outside.readText())

        Files.delete(outside.toPath())
        assertEquals(
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE),
            PrivateDataFiles.writeRustTagSettings(directory, listOf("source/art"), null),
        )
        assertTrue(Files.isSymbolicLink(link))
        assertFalse(outside.exists())
    }

    @Test
    fun syncSkipsDefaultsUntilAFileExists() = runTest {
        val directory = File(root, "data")
        val file = File(directory, PrivateDataFiles.RUST_TAG_SETTINGS_FILE_NAME)
        PrivateDataFiles.syncRustTagSettings(directory, GallerySettings())
        assertFalse(file.exists())

        PrivateDataFiles.syncRustTagSettings(
            directory,
            GallerySettings(galleryTagPrefixes = listOf("fictional/one")),
        )
        assertEquals(encoded(listOf("fictional/one")), file.readText())

        // A reset to the defaults must still reach the Rust core.
        PrivateDataFiles.syncRustTagSettings(directory, GallerySettings())
        assertEquals(encoded(GalleryTagPrefixesCodec.DEFAULT_PREFIXES), file.readText())
    }

    @Test
    fun readsSettingsFilesUpToTheLimitAsStrictUtf8() {
        val text = "a".repeat(SettingsTransferCodec.MAX_BYTES)
        assertEquals(text, readSettingsTransferFile(ByteArrayInputStream(text.toByteArray())))
        assertFailsWith<IOException> {
            readSettingsTransferFile(ByteArrayInputStream("a$text".toByteArray()))
        }
        assertFailsWith<IOException> {
            readSettingsTransferFile(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
        }
        assertTrue(readSettingsTransferFile(ByteArrayInputStream(ByteArray(0))).isEmpty())
    }
}
