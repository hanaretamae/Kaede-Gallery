package com.hanaretamae.kaede.core.settings

import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** Files the app keeps in its private data directory, shared by Android and desktop. */
object PrivateDataFiles {
    /** The tag settings the Rust core reads when it scans a Vault. */
    const val RUST_TAG_SETTINGS_FILE_NAME = "gallery-tag-settings.json"

    /**
     * Writes the Rust tag settings when they differ from the defaults or a file already exists,
     * so that a reset reaches the Rust core.
     */
    suspend fun syncRustTagSettings(
        directory: File,
        settings: GallerySettings,
    ): RepositoryResult<Unit> =
        if (
            settings.galleryTagPrefixes != GalleryTagPrefixesCodec.DEFAULT_PREFIXES ||
            settings.tagSettingsJson != null ||
            File(directory, RUST_TAG_SETTINGS_FILE_NAME).exists()
        ) {
            writeRustTagSettings(directory, settings.galleryTagPrefixes, settings.tagSettingsJson)
        } else {
            RepositoryResult.Success(Unit)
        }

    suspend fun writeRustTagSettings(
        directory: File,
        prefixes: List<String>,
        tagSettingsJson: String?,
    ): RepositoryResult<Unit> = withContext(Dispatchers.IO) {
        val content = try {
            GalleryTagCategoryCodec.encodeRustSettings(prefixes, tagSettingsJson)
                .toByteArray(Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return@withContext RepositoryResult.Failure(RepositoryError.INVALID_REQUEST)
        }
        if (content.size > GalleryTagPrefixesCodec.MAX_ENCODED_LENGTH) {
            return@withContext RepositoryResult.Failure(RepositoryError.INVALID_REQUEST)
        }
        try {
            if (writeAtomically(directory, RUST_TAG_SETTINGS_FILE_NAME, content)) {
                RepositoryResult.Success(Unit)
            } else {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            }
        } catch (_: IOException) {
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        } catch (_: SecurityException) {
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
    }

    /**
     * Replaces [name] in [directory] with [content] through a synced temporary file. Returns
     * false, without writing, when the directory or the existing file is a symbolic link or
     * not of the expected type.
     */
    internal fun writeAtomically(directory: File, name: String, content: ByteArray): Boolean {
        if (isSymbolicLink(directory)) return false
        if (!directory.isDirectory) directory.mkdirs()
        if (isSymbolicLink(directory) || !directory.isDirectory) return false
        restrictToOwner(directory, isDirectory = true)
        val target = File(directory, name)
        if (isSymbolicLink(target) || (target.exists() && !target.isFile)) return false
        val temporary = File.createTempFile(".$name-", ".tmp", directory)
        try {
            restrictToOwner(temporary, isDirectory = false)
            FileOutputStream(temporary).use { output ->
                output.write(content)
                output.fd.sync()
            }
            replaceAtomically(temporary, target)
            return true
        } finally {
            temporary.delete()
        }
    }
}

/** Reads a settings transfer file: at most [SettingsTransferCodec.MAX_BYTES] of strict UTF-8. */
@Throws(IOException::class)
fun readSettingsTransferFile(input: InputStream): String {
    val bytes = ByteArrayOutputStream().use { output ->
        val buffer = ByteArray(1024)
        var total = 0
        while (true) {
            val count = input.read(
                buffer,
                0,
                minOf(buffer.size, SettingsTransferCodec.MAX_BYTES + 1 - total),
            )
            if (count < 0) break
            if (count == 0) throw IOException("Settings file could not be read.")
            total += count
            if (total > SettingsTransferCodec.MAX_BYTES) {
                throw IOException("Settings file exceeds size limit.")
            }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (malformed: java.nio.charset.CharacterCodingException) {
        throw IOException("Settings file is not UTF-8.", malformed)
    }
}

internal expect fun isSymbolicLink(file: File): Boolean

/** Limits [file] to its owner where the file system supports it. */
internal expect fun restrictToOwner(file: File, isDirectory: Boolean)

/** Renames [source] over [target] in one step. */
@Throws(IOException::class)
internal expect fun replaceAtomically(source: File, target: File)
