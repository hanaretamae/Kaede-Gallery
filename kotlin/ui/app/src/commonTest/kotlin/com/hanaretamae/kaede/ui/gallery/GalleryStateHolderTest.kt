package com.hanaretamae.kaede.ui.gallery

import com.hanaretamae.kaede.core.model.GalleryContent
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.GalleryCategory
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.model.NoteSummary
import com.hanaretamae.kaede.core.model.VirtualFilter
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryStateHolderTest {
    @Test
    fun initialScanRunsOnlyOnceBeforeRequestingTheGallery() = runTest {
        var scans = 0
        val repository = FakeGalleryRepository { query ->
            assertEquals(1, scans)
            RepositoryResult.Success(GalleryPage(emptyList(), 0, query.offset))
        }
        val holder = testGalleryStateHolder(repository)
        holder.start { scans++; RepositoryResult.Success(Unit) }
        advanceUntilIdle()
        holder.start { scans++; RepositoryResult.Success(Unit) }
        advanceUntilIdle()
        assertEquals(1, scans)
        assertEquals(1, repository.queries.size)
    }
    @Test
    fun visibleRangeTracksConfiguredPageRatherThanPrefetchedItems() {
        assertEquals(1L..24L, galleryVisibleRange(0, 80, 100, 5, 24))
        assertEquals(25L..48L, galleryVisibleRange(0, 80, 100, 30, 24))
        assertEquals(73L..80L, galleryVisibleRange(72, 8, 80, 7, 24))
        assertEquals(null, galleryVisibleRange(0, 0, 80, 0, 24))
    }

    @Test
    fun loadsPagesAndAppendsUntilTotalCount() = runTest {
        val repository = FakeGalleryRepository { query ->
            val item = note(query.offset + 1)
            RepositoryResult.Success(
                GalleryPage(
                    entries = listOf(item),
                    totalCount = 2,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(repository)

        holder.start()
        advanceUntilIdle()
        assertEquals(listOf(0L), repository.queries.map { it.offset })
        assertTrue(holder.state.value.canLoadMore)

        holder.loadMore()
        advanceUntilIdle()

        assertEquals(listOf(0L, 1L), repository.queries.map { it.offset })
        assertEquals(listOf(NoteId(1), NoteId(2)), holder.state.value.entries.map { (it as NoteSummary).id })
        assertFalse(holder.state.value.canLoadMore)
    }

    @Test
    fun repositoryExceptionsEndFilterLoadingWithAnError() = runTest {
        var lastRequestedOffset = 0L
        val repository = object : GalleryRepository {
            override suspend fun queryPage(query: GalleryQuery): RepositoryResult<GalleryPage> {
                if (query.includeTags.isNotEmpty()) error("fictional query failure")
                lastRequestedOffset = query.offset
                return RepositoryResult.Success(
                    GalleryPage(
                        entries = (query.offset + 1..minOf(query.offset + query.pageSize, 6L))
                            .map(::note),
                        totalCount = 6,
                        offset = query.offset,
                    ),
                )
            }

            override suspend fun categories(
                query: GalleryQuery,
            ): RepositoryResult<List<GalleryCategory>> {
                if (query.includeTags.isNotEmpty()) error("fictional category failure")
                return RepositoryResult.Success(emptyList())
            }

            override suspend fun noteDetail(
                noteId: NoteId,
                safContent: ByteArray?,
            ): RepositoryResult<GalleryNoteDetail?> = RepositoryResult.Success(null)

            override suspend fun notePath(noteId: NoteId): RepositoryResult<String?> =
                RepositoryResult.Success(null)

            override suspend fun mediaLocation(mediaId: MediaId): RepositoryResult<String?> =
                RepositoryResult.Success(null)

            override suspend fun thumbnail(
                mediaId: MediaId,
                size: Int,
            ): RepositoryResult<ByteArray?> = RepositoryResult.Success(null)
        }
        val holder = testGalleryStateHolder(repository, GalleryQuery(pageSize = 2))
        holder.start()
        advanceUntilIdle()
        holder.loadMore()
        advanceUntilIdle()
        holder.loadMore()
        advanceUntilIdle()
        assertEquals(4L, lastRequestedOffset)

        holder.setQuery(holder.state.value.query.copy(includeTags = setOf("source/fictional")))
        advanceUntilIdle()

        assertFalse(holder.state.value.loading)
        assertFalse(holder.state.value.searching)
        assertFalse(holder.state.value.categoriesLoading)
        assertEquals(RepositoryError.OPERATION_FAILED, holder.state.value.error)
        assertEquals(RepositoryError.OPERATION_FAILED, holder.state.value.categoriesError)
    }

    @Test
    fun restartingGalleryCompositionKeepsTheLoadedWindow() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage((1L..12L).map(::note), totalCount = 12, offset = query.offset),
            )
        }
        val holder = testGalleryStateHolder(repository)

        holder.start()
        advanceUntilIdle()
        holder.start()
        advanceUntilIdle()

        assertEquals(1, repository.queries.size)
        assertEquals(12, holder.state.value.entries.size)
    }

    @Test
    fun jumpLoadsPreviousAndTargetPagesThenContinuesForward() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(
                    entries = (query.offset + 1..minOf(query.offset + query.pageSize, 18))
                        .map(::note),
                    totalCount = 18,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(
            repository,
            initialQuery = GalleryQuery(pageSize = 3),
        )

        holder.start()
        advanceUntilIdle()
        holder.jumpTo(10)
        advanceUntilIdle()

        assertEquals(listOf(0L, 6L, 9L), repository.queries.map { it.offset })
        assertEquals(6L, holder.state.value.pageOffset)
        assertEquals(
            (7L..12L).map(::noteId),
            holder.state.value.entries.map { (it as NoteSummary).id },
        )
        assertTrue(holder.state.value.canLoadMore)

        holder.loadMore()
        advanceUntilIdle()

        assertEquals(12L, repository.queries.last().offset)
        assertEquals(6L, holder.state.value.pageOffset)
        assertEquals(NoteId(15), (holder.state.value.entries.last() as NoteSummary).id)
    }

    @Test
    fun loadsPreviousPageAndKeepsTheWindowContiguous() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(
                    entries = (query.offset + 1..minOf(query.offset + query.pageSize, 20))
                        .map(::note),
                    totalCount = 20,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(repository, GalleryQuery(pageSize = 3))
        holder.start()
        advanceUntilIdle()
        holder.jumpTo(10)
        advanceUntilIdle()

        holder.loadPrevious()
        advanceUntilIdle()

        assertEquals(3L, holder.state.value.pageOffset)
        assertEquals(
            (4L..12L).map(::noteId),
            holder.state.value.entries.map { (it as NoteSummary).id },
        )
    }

    @Test
    fun filteringFromALaterPageDoesNotPrefetchOldPagesDuringDebounce() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(
                    entries = (query.offset + 1..minOf(query.offset + query.pageSize, 30))
                        .map(::note),
                    totalCount = 30,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(repository, GalleryQuery(pageSize = 3))
        holder.start()
        advanceUntilIdle()
        holder.jumpTo(10)
        advanceUntilIdle()
        assertEquals(6L, holder.state.value.pageOffset)

        holder.setQuery(
            holder.state.value.query.copy(includeTags = setOf("type/image")),
            debounceSearch = true,
        )
        holder.loadPrevious()
        holder.loadMore()
        runCurrent()

        assertEquals(listOf(0L, 6L, 9L), repository.queries.map { it.offset })
        assertEquals(6L, holder.state.value.pageOffset)
        assertTrue(holder.state.value.searching)

        advanceTimeBy(250)
        advanceUntilIdle()

        assertEquals(listOf(0L, 6L, 9L, 0L), repository.queries.map { it.offset })
        assertEquals(0L, holder.state.value.pageOffset)
        assertFalse(holder.state.value.searching)
        assertFalse(holder.state.value.loading)
    }

    @Test
    fun cancellingJumpRestoresPreviouslyLoadedResults() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(
                    entries = (query.offset + 1..minOf(query.offset + query.pageSize, 12))
                        .map(::note),
                    totalCount = 12,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(
            repository,
            GalleryQuery(pageSize = 3),
        )
        holder.start()
        advanceUntilIdle()
        val originalIds = holder.state.value.entries.map { (it as NoteSummary).id }

        holder.jumpTo(10)
        holder.cancelJump()
        advanceUntilIdle()

        assertEquals(originalIds, holder.state.value.entries.map { (it as NoteSummary).id })
        assertEquals(0L, holder.state.value.pageOffset)
        assertFalse(holder.state.value.loading)
    }

    @Test
    fun rejectsJumpWhenTargetPageNoLongerContainsRequestedItem() = runTest {
        val repository = FakeGalleryRepository { query ->
            val currentTotal = if (query.offset == 9L) 4L else 12L
            RepositoryResult.Success(
                GalleryPage(
                    entries = if (query.offset >= currentTotal) {
                        emptyList()
                    } else {
                        (query.offset + 1..minOf(query.offset + query.pageSize, currentTotal))
                            .map(::note)
                    },
                    totalCount = currentTotal,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(
            repository,
            initialQuery = GalleryQuery(pageSize = 3),
        )
        holder.start()
        advanceUntilIdle()

        holder.jumpTo(10)
        advanceUntilIdle()

        assertEquals(RepositoryError.INVALID_REQUEST, holder.state.value.error)
        assertFalse(holder.state.value.loading)
    }

    @Test
    fun rejectsJumpOutsideKnownResultRange() = runTest {
        val repository = FakeGalleryRepository {
            RepositoryResult.Success(
                GalleryPage((1L..4L).map(::note), totalCount = 4, offset = it.offset),
            )
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()

        holder.jumpTo(5)

        assertEquals(1, repository.queries.size)
        assertEquals(RepositoryError.INVALID_REQUEST, holder.state.value.error)
    }

    @Test
    fun rejectsJumpWhenResultCountShrinksAfterThePositionWasValidated() = runTest {
        var currentTotal = 12L
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(
                    entries = (query.offset + 1..currentTotal).map(::note),
                    totalCount = currentTotal,
                    offset = query.offset,
                ),
            )
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()

        currentTotal = 4
        holder.jumpTo(10)
        advanceUntilIdle()

        assertEquals(RepositoryError.INVALID_REQUEST, holder.state.value.error)
        assertFalse(holder.state.value.loading)
        assertTrue(holder.state.value.entries.isEmpty())
    }

    @Test
    fun debouncesSearchAndResetsPaging() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(emptyList(), totalCount = 0, offset = query.offset),
            )
        }
        val holder = testGalleryStateHolder(
            repository,
            initialQuery = GalleryQuery(offset = 12),
        )

        holder.start()
        advanceUntilIdle()
        holder.setQuery(
            holder.state.value.query.copy(
                searchText = "#tag",
                fuzzySearchEnabled = false,
            ),
            debounceSearch = true,
        )
        assertTrue(holder.state.value.searching)
        advanceTimeBy(249)
        assertEquals(1, repository.queries.size)
        advanceTimeBy(1)
        advanceUntilIdle()

        assertEquals(2, repository.queries.size)
        assertEquals("#tag", repository.queries.last().searchText)
        assertFalse(repository.queries.last().fuzzySearchEnabled)
        assertEquals(0L, repository.queries.last().offset)
        assertFalse(holder.state.value.searching)
    }

    @Test
    fun doesNotJumpUsingStaleCountsWhileSearchIsPending() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage((1L..8L).map(::note), totalCount = 8, offset = query.offset),
            )
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()
        val entriesBeforeSearch = holder.state.value.entries
        val queriesBeforeSearch = repository.queries.size

        holder.setQuery(
            holder.state.value.query.copy(searchText = "fictional"),
            debounceSearch = true,
        )
        holder.jumpTo(7)

        assertEquals(entriesBeforeSearch, holder.state.value.entries)
        assertEquals(queriesBeforeSearch, repository.queries.size)
        assertTrue(holder.state.value.searching)

        advanceTimeBy(250)
        advanceUntilIdle()
        assertEquals("fictional", repository.queries.last().searchText)
        assertFalse(holder.state.value.searching)
    }

    @Test
    fun coalescesRapidTagChangesIntoOneRepositoryRefresh() = runTest {
        val repository = FakeGalleryRepository { query ->
            RepositoryResult.Success(
                GalleryPage(emptyList(), totalCount = 0, offset = query.offset),
            )
        }
        val holder = testGalleryStateHolder(repository)

        holder.start()
        advanceUntilIdle()
        holder.cycleTagSelection("type/image")
        holder.cycleTagSelection("source/x")
        advanceTimeBy(249)
        assertEquals(1, repository.queries.size)
        advanceTimeBy(1)
        advanceUntilIdle()

        assertEquals(2, repository.queries.size)
        assertEquals(setOf("type/image", "source/x"), repository.queries.last().includeTags)
    }

    @Test
    fun keepsVisibleEntriesUntilFilteredPageArrives() = runTest {
        val repository = FakeGalleryRepository { query ->
            val entry = note(if (query.includeTags.isEmpty()) 1 else 2)
            RepositoryResult.Success(GalleryPage(listOf(entry), 1, query.offset))
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()
        val originalEntries = holder.state.value.entries

        holder.cycleTagSelection("type/image")
        assertEquals(originalEntries, holder.state.value.entries)
        advanceTimeBy(250)
        advanceUntilIdle()

        assertEquals(listOf(NoteId(2)), holder.state.value.entries.map { (it as NoteSummary).id })
    }

    @Test
    fun exposesSanitizedRepositoryFailure() = runTest {
        val repository = FakeGalleryRepository {
            RepositoryResult.Failure(RepositoryError.INDEX_UNAVAILABLE)
        }
        val holder = testGalleryStateHolder(repository)

        holder.start()
        advanceUntilIdle()

        assertEquals(RepositoryError.INDEX_UNAVAILABLE, holder.state.value.error)
        assertFalse(holder.state.value.loading)
    }

    @Test
    fun rescanRefreshesGalleryOnlyAfterSuccessfulScan() = runTest {
        val repository = FakeGalleryRepository {
            RepositoryResult.Success(GalleryPage(emptyList(), totalCount = 0, offset = it.offset))
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()
        var scanCount = 0

        holder.rescan {
            scanCount++
            RepositoryResult.Success(Unit)
        }
        assertTrue(holder.state.value.rescanning)
        advanceUntilIdle()

        assertEquals(1, scanCount)
        assertEquals(2, repository.queries.size)
        assertFalse(holder.state.value.rescanning)
        assertEquals(null, holder.state.value.rescanError)
        assertEquals(1L, holder.state.value.indexRevision)
    }

    @Test
    fun failedRescanKeepsCurrentGalleryAndExposesSanitizedError() = runTest {
        val repository = FakeGalleryRepository {
            RepositoryResult.Success(GalleryPage(emptyList(), totalCount = 0, offset = it.offset))
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()

        holder.rescan {
            RepositoryResult.Failure(RepositoryError.INDEX_UNAVAILABLE)
        }
        advanceUntilIdle()

        assertEquals(1, repository.queries.size)
        assertFalse(holder.state.value.rescanning)
        assertEquals(RepositoryError.INDEX_UNAVAILABLE, holder.state.value.rescanError)
        assertEquals(0L, holder.state.value.indexRevision)
    }

    @Test
    fun indexChangedOutsideTheGalleryReloadsEntriesAndInvalidatesTileKeys() = runTest {
        var title = "Before"
        val repository = FakeGalleryRepository {
            RepositoryResult.Success(
                GalleryPage(listOf(note(1).copy(title = title)), totalCount = 1, offset = it.offset),
            )
        }
        val holder = testGalleryStateHolder(repository)
        holder.start()
        advanceUntilIdle()
        val before = holder.state.value.entries.single()

        // A rebuilt index may reuse the same ID for different content.
        title = "After"
        holder.indexChanged()
        advanceUntilIdle()

        val after = holder.state.value.entries.single()
        assertEquals("After", (after as NoteSummary).title)
        assertEquals(2, repository.queries.size)
        assertEquals(1L, holder.state.value.indexRevision)
        assertTrue(before.stableKey(0) != after.stableKey(holder.state.value.indexRevision))
    }

    @Test
    fun cyclesTagSelectionModesAndClearsAllFilters() = runTest {
        val repository = FakeGalleryRepository {
            RepositoryResult.Success(GalleryPage(emptyList(), totalCount = 0, offset = 0))
        }
        val holder = testGalleryStateHolder(repository)

        holder.cycleTagSelection("type/image")
        assertEquals(setOf("type/image"), holder.state.value.query.includeTags)
        holder.cycleTagSelection("type/image")
        assertEquals(setOf("type/image"), holder.state.value.query.andTags)
        holder.cycleTagSelection("type/image")
        assertEquals(setOf("type/image"), holder.state.value.query.excludedTags)
        holder.setVirtualFilter(VirtualFilter.HAS_VIDEO, enabled = true)
        assertEquals(setOf(VirtualFilter.HAS_VIDEO), holder.state.value.query.virtualFilters)

        holder.clearFilters()

        assertTrue(holder.state.value.query.includeTags.isEmpty())
        assertTrue(holder.state.value.query.andTags.isEmpty())
        assertTrue(holder.state.value.query.excludedTags.isEmpty())
        assertTrue(holder.state.value.query.virtualFilters.isEmpty())
    }
}

private fun TestScope.testGalleryStateHolder(
    repository: GalleryRepository,
    initialQuery: GalleryQuery = GalleryQuery(),
) = GalleryStateHolder(
    repository = repository,
    scope = this,
    initialQuery = initialQuery,
    repositoryDispatcher = StandardTestDispatcher(testScheduler),
)

private class FakeGalleryRepository(
    private val query: suspend (GalleryQuery) -> RepositoryResult<GalleryPage>,
) : GalleryRepository {
    val queries = mutableListOf<GalleryQuery>()

    override suspend fun queryPage(query: GalleryQuery): RepositoryResult<GalleryPage> {
        queries += query
        return this.query(query)
    }

    override suspend fun categories(
        query: GalleryQuery,
    ): RepositoryResult<List<GalleryCategory>> = RepositoryResult.Success(emptyList())

    override suspend fun noteDetail(
        noteId: NoteId,
        safContent: ByteArray?,
    ): RepositoryResult<GalleryNoteDetail?> = RepositoryResult.Success(null)

    override suspend fun notePath(noteId: NoteId): RepositoryResult<String?> =
        RepositoryResult.Success(null)

    override suspend fun mediaLocation(mediaId: MediaId): RepositoryResult<String?> =
        RepositoryResult.Success(null)

    override suspend fun thumbnail(mediaId: MediaId, size: Int): RepositoryResult<ByteArray?> =
        RepositoryResult.Success(null)
}

private fun note(id: Long) = NoteSummary(
    id = NoteId(id),
    path = "notes/$id.md",
    title = "Note $id",
    representativeMediaId = null,
    mediaCount = 0,
    videoCount = 0,
    memoCount = 0,
    relatedCount = 0,
)

private fun noteId(id: Long) = NoteId(id)
