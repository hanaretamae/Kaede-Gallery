@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import android.net.Uri
import androidx.compose.foundation.layout.size
import com.hanaretamae.kaede.core.model.GalleryCategory
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.MediaSummary
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.model.NoteSummary
import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.GalleryScanSummary
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.repository.SafScanNote
import com.hanaretamae.kaede.core.rust.AndroidSafVaultScanner
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal class AndroidSessionHandle(
    private val delegate: GallerySessionHandle,
    scanner: AndroidSafVaultScanner,
    treeUri: Uri,
) : GallerySessionHandle {
    private val closed = AtomicBoolean(false)
    private val notePathsById = ConcurrentHashMap<NoteId, String>()
    private val mediaLocationsById = ConcurrentHashMap<MediaId, CachedMediaLocation>()
    private val mediaLocationCacheLock = Any()
    private var mediaLocationCacheRevision = 0L

    override val gallery: GalleryRepository = object : GalleryRepository {
        override suspend fun queryPage(query: GalleryQuery): RepositoryResult<GalleryPage> {
            val result = delegate.gallery.queryPage(query)
            if (result is RepositoryResult.Success) {
                result.value.entries.forEach { entry ->
                    when (entry) {
                        is NoteSummary -> notePathsById[entry.id] = entry.path
                        is MediaSummary -> notePathsById[entry.noteId] = entry.notePath
                    }
                }
            }
            return result
        }

        override suspend fun categories(
            query: GalleryQuery,
        ): RepositoryResult<List<GalleryCategory>> = delegate.gallery.categories(query)

        override suspend fun noteDetail(
            noteId: NoteId,
            safContent: ByteArray?,
        ): RepositoryResult<GalleryNoteDetail?> {
            if (safContent != null) return delegate.gallery.noteDetail(noteId, safContent)
            val path = notePathsById[noteId] ?: when (val resolved = delegate.gallery.notePath(noteId)) {
                is RepositoryResult.Failure -> return resolved
                is RepositoryResult.Success -> resolved.value
                    ?: return RepositoryResult.Failure(RepositoryError.OPERATION_FAILED)
            }.also { notePathsById[noteId] = it }
            val content = try {
                scanner.readNoteContent(treeUri, path)
            } catch (_: AndroidSafVaultScanner.SafAccessException) {
                return RepositoryResult.Failure(RepositoryError.VAULT_UNAVAILABLE)
            }
            return delegate.gallery.noteDetail(noteId, content)
        }

        override suspend fun notePath(noteId: NoteId): RepositoryResult<String?> =
            delegate.gallery.notePath(noteId)

        override suspend fun mediaLocation(mediaId: MediaId): RepositoryResult<String?> {
            val revision = synchronized(mediaLocationCacheLock) {
                mediaLocationsById[mediaId]?.let {
                    return RepositoryResult.Success(it.path)
                }
                mediaLocationCacheRevision
            }
            return when (val result = delegate.gallery.mediaLocation(mediaId)) {
                is RepositoryResult.Failure -> result
                is RepositoryResult.Success -> {
                    synchronized(mediaLocationCacheLock) {
                        if (revision == mediaLocationCacheRevision) {
                            mediaLocationsById[mediaId] = CachedMediaLocation(result.value)
                        }
                    }
                    result
                }
            }
        }

        override suspend fun thumbnail(
            mediaId: MediaId,
            size: Int,
        ): RepositoryResult<ByteArray?> = delegate.gallery.thumbnail(mediaId, size)
    }

    override val initialScan: GalleryScanSummary
        get() = delegate.initialScan

    override suspend fun rescan(): RepositoryResult<GalleryScanSummary> {
        notePathsById.clear()
        clearMediaLocationCache()
        return try {
            delegate.rescan()
        } finally {
            clearMediaLocationCache()
        }
    }

    override suspend fun rescanSaf(
        filePaths: List<String>,
        batches: Flow<List<SafScanNote>>,
    ): RepositoryResult<GalleryScanSummary> {
        notePathsById.clear()
        clearMediaLocationCache()
        return try {
            delegate.rescanSaf(filePaths, batches)
        } finally {
            clearMediaLocationCache()
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) delegate.close()
    }

    private fun clearMediaLocationCache() {
        synchronized(mediaLocationCacheLock) {
            mediaLocationCacheRevision++
            mediaLocationsById.clear()
        }
    }
}

internal data class CachedMediaLocation(val path: String?)
