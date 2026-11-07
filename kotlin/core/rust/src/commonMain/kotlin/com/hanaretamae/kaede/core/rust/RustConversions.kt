package com.hanaretamae.kaede.core.rust

import com.hanaretamae.kaede.core.repository.RepositoryError

/** Maps a Rust FFI error to the privacy-safe repository error exposed to Kotlin callers. */
internal fun GalleryException.toRepositoryError(): RepositoryError = when (this) {
    is GalleryException.VaultUnavailable -> RepositoryError.VAULT_UNAVAILABLE
    is GalleryException.InvalidVault -> RepositoryError.INVALID_VAULT
    is GalleryException.StorageUnavailable -> RepositoryError.STORAGE_UNAVAILABLE
    is GalleryException.IndexUnavailable -> RepositoryError.INDEX_UNAVAILABLE
    is GalleryException.InvalidRequest -> RepositoryError.INVALID_REQUEST
    is GalleryException.OperationFailed -> RepositoryError.OPERATION_FAILED
}

/** Converts an FFI count to [Long], or null when it does not fit. */
internal fun ULong.toLongOrNull(): Long? =
    if (this <= Long.MAX_VALUE.toULong()) toLong() else null
