package com.hanaretamae.kaede.desktop

import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.GallerySettingsStorage
import com.hanaretamae.kaede.core.settings.SettingsRepository
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopSettingsRepository(
    private val settingsFile: Path,
) : SettingsRepository {
    override suspend fun load(): RepositoryResult<GallerySettings> =
        withContext(Dispatchers.IO) {
            try {
                val parent = settingsFile.parent
                    ?: return@withContext RepositoryResult.Failure(
                        RepositoryError.STORAGE_UNAVAILABLE,
                    )
                val parentAttributes = try {
                    Files.readAttributes(
                        parent,
                        BasicFileAttributes::class.java,
                        LinkOption.NOFOLLOW_LINKS,
                    )
                } catch (_: NoSuchFileException) {
                    return@withContext RepositoryResult.Success(GallerySettings())
                }
                if (!parentAttributes.isDirectory || parentAttributes.isSymbolicLink) {
                    return@withContext RepositoryResult.Failure(
                        RepositoryError.STORAGE_UNAVAILABLE,
                    )
                }
                if (!Files.exists(settingsFile, LinkOption.NOFOLLOW_LINKS)) {
                    return@withContext RepositoryResult.Success(GallerySettings())
                }
                if (
                    Files.isSymbolicLink(settingsFile) ||
                    !Files.isRegularFile(settingsFile, LinkOption.NOFOLLOW_LINKS) ||
                    Files.size(settingsFile) > MAX_SETTINGS_BYTES
                ) {
                    return@withContext RepositoryResult.Failure(
                        RepositoryError.OPERATION_FAILED,
                    )
                }
                val properties = Properties()
                Files.newInputStream(settingsFile).use(properties::load)
                GallerySettingsStorage.read(PropertiesReader(properties))
                    ?.let { RepositoryResult.Success(it) }
                    ?: RepositoryResult.Failure(RepositoryError.OPERATION_FAILED)
            } catch (_: SecurityException) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            } catch (_: IOException) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            }
        }

    override suspend fun save(settings: GallerySettings): RepositoryResult<Unit> =
        withContext(Dispatchers.IO) {
            val parent = settingsFile.parent
                ?: return@withContext RepositoryResult.Failure(
                    RepositoryError.STORAGE_UNAVAILABLE,
                )
            val temporary = parent.resolve(".settings-${UUID.randomUUID()}.tmp")
            val result = try {
                when {
                    !hasPrivateParent() ->
                        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
                    Files.exists(settingsFile, LinkOption.NOFOLLOW_LINKS) &&
                        (
                            Files.isSymbolicLink(settingsFile) ||
                                !Files.isRegularFile(settingsFile, LinkOption.NOFOLLOW_LINKS)
                            ) -> RepositoryResult.Failure(RepositoryError.OPERATION_FAILED)
                    else -> {
                        val properties = Properties()
                        GallerySettingsStorage.write(settings, PropertiesWriter(properties))
                        createPrivateFile(temporary)
                        Files.newOutputStream(temporary).use { output ->
                            properties.store(output, null)
                            output.flush()
                        }
                        try {
                            Files.move(
                                temporary,
                                settingsFile,
                                StandardCopyOption.ATOMIC_MOVE,
                                StandardCopyOption.REPLACE_EXISTING,
                            )
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(temporary, settingsFile, StandardCopyOption.REPLACE_EXISTING)
                        }
                        RepositoryResult.Success(Unit)
                    }
                }
            } catch (_: SecurityException) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            } catch (_: IOException) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            }
            val cleanupFailed = try {
                Files.deleteIfExists(temporary)
                false
            } catch (_: SecurityException) {
                true
            } catch (_: IOException) {
                true
            }
            if (cleanupFailed) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            } else {
                result
            }
        }

    private fun hasPrivateParent(): Boolean {
        val parent = settingsFile.parent ?: return false
        return !Files.isSymbolicLink(parent) &&
            Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)
    }

    private fun createPrivateFile(path: Path) {
        try {
            Files.createFile(
                path,
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")),
            )
        } catch (_: UnsupportedOperationException) {
            Files.createFile(path)
        }
    }

    private companion object {
        const val MAX_SETTINGS_BYTES = 128 * 1024L
    }
}

/** Reads values written by [PropertiesWriter]; booleans must be exactly `true` or `false`. */
private class PropertiesReader(
    private val properties: Properties,
) : GallerySettingsStorage.Reader {
    override fun string(key: String): String? = properties.getProperty(key)

    override fun boolean(key: String): Boolean? = when (properties.getProperty(key)) {
        null -> null
        "true" -> true
        "false" -> false
        else -> throw IllegalArgumentException("invalid boolean setting")
    }

    override fun int(key: String): Int? = properties.getProperty(key)?.let {
        it.toIntOrNull() ?: throw IllegalArgumentException("invalid integer setting")
    }
}

private class PropertiesWriter(
    private val properties: Properties,
) : GallerySettingsStorage.Writer {
    override fun putString(key: String, value: String) {
        properties.setProperty(key, value)
    }

    override fun putBoolean(key: String, value: Boolean) {
        properties.setProperty(key, value.toString())
    }

    override fun putInt(key: String, value: Int) {
        properties.setProperty(key, value.toString())
    }

    override fun remove(key: String) {
        properties.remove(key)
    }
}
