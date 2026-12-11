package com.hanaretamae.kaede.core.settings

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException

internal actual fun isSymbolicLink(file: File): Boolean = try {
    OsConstants.S_ISLNK(Os.lstat(file.path).st_mode)
} catch (_: ErrnoException) {
    false
}

// The app's files directory is already private to the app.
internal actual fun restrictToOwner(file: File, isDirectory: Boolean) = Unit

@Throws(IOException::class)
internal actual fun replaceAtomically(source: File, target: File) {
    try {
        Os.rename(source.path, target.path)
    } catch (failure: ErrnoException) {
        throw IOException("Rename failed.", failure)
    }
}
