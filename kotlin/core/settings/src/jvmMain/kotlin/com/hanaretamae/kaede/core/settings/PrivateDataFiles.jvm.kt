package com.hanaretamae.kaede.core.settings

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

internal actual fun isSymbolicLink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

internal actual fun restrictToOwner(file: File, isDirectory: Boolean) {
    try {
        Files.setPosixFilePermissions(
            file.toPath(),
            PosixFilePermissions.fromString(if (isDirectory) "rwx------" else "rw-------"),
        )
    } catch (_: UnsupportedOperationException) {
        // Windows: the private data directory is already under the user's profile.
    }
}

@Throws(IOException::class)
internal actual fun replaceAtomically(source: File, target: File) {
    Files.move(
        source.toPath(),
        target.toPath(),
        StandardCopyOption.ATOMIC_MOVE,
        StandardCopyOption.REPLACE_EXISTING,
    )
}
