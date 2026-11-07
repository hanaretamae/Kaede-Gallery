package com.hanaretamae.kaede.ui.gallery

import com.hanaretamae.kaede.core.model.GalleryCategory
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.SavedGallerySearch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryFilterSheetStateTest {
    @Test
    fun openingCopiesTheAppliedSearchAndApplyingADraftClosesTheSheet() = runTest {
        val (gallery, sheet) = sheetState(GalleryQuery(searchText = "fictional"))
        sheet.open()
        assertTrue(sheet.visible)
        assertEquals("fictional", sheet.noteSearchDraft)

        sheet.noteSearchDraft = "changed"
        assertEquals("fictional", gallery.state.value.query.searchText)
        sheet.applyNoteSearch()
        advanceUntilIdle()

        assertEquals("changed", gallery.state.value.query.searchText)
        assertFalse(sheet.visible)
    }

    @Test
    fun tagSearchExpandsMatchesAndRestoresThePreviousExpansion() = runTest {
        val (_, sheet) = sheetState()
        sheet.toggleCategory("source")
        assertTrue(sheet.isExpanded("source"))
        assertFalse(sheet.isExpanded("rating"))

        sheet.updateTagSearch("art")
        assertTrue(sheet.isExpanded("rating"))
        // Expansion cannot be changed while every match is shown.
        sheet.toggleCategory("source")
        assertTrue(sheet.isExpanded("source"))

        sheet.updateTagSearch("")
        assertEquals(setOf("source"), sheet.expandedCategories)
    }

    @Test
    fun updatingAnEditedSavedSearchSavesTheDraftAndStopsEditing() = runTest {
        val (gallery, sheet) = sheetState()
        val saved = mutableListOf<SavedGallerySearch>()
        sheet.editSavedSearch(
            SavedGallerySearch.fromQuery("Fictional", GalleryQuery(searchText = "before")),
        )
        assertEquals("Fictional", sheet.editingSavedSearchName)
        assertEquals("before", sheet.noteSearchDraft)
        sheet.open()
        sheet.noteSearchDraft = "after"

        sheet.saveCurrentSearch { search ->
            saved += search
            RepositoryResult.Success(Unit)
        }
        assertTrue(sheet.saving)
        advanceUntilIdle()

        assertEquals(listOf("after"), saved.map { it.searchText })
        assertEquals("after", gallery.state.value.query.searchText)
        assertNull(sheet.editingSavedSearchName)
        assertFalse(sheet.saving)
        assertFalse(sheet.visible)
    }

    @Test
    fun savingANewSearchAsksForANameAndKeepsTheDialogOpenOnFailure() = runTest {
        val (_, sheet) = sheetState()
        sheet.open()
        sheet.saveCurrentSearch { RepositoryResult.Success(Unit) }
        assertTrue(sheet.saveDialogVisible)

        sheet.updateSavedSearchName("x".repeat(100))
        assertEquals(64, sheet.savedSearchNameDraft.length)
        sheet.confirmSaveDialog { RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE) }
        advanceUntilIdle()

        assertTrue(sheet.saveDialogVisible)
        assertTrue(sheet.visible)
        assertEquals(RepositoryError.STORAGE_UNAVAILABLE, sheet.savedSearchError)
        sheet.cancelSaveDialog()
        assertFalse(sheet.saveDialogVisible)
        assertNull(sheet.savedSearchError)
    }

    @Test
    fun deletingTheEditedSavedSearchStopsEditingIt() = runTest {
        val (_, sheet) = sheetState()
        sheet.editSavedSearch(SavedGallerySearch.fromQuery("Fictional", GalleryQuery()))
        sheet.deleteSavedSearch("fictional") { RepositoryResult.Success(Unit) }
        advanceUntilIdle()
        assertNull(sheet.editingSavedSearchName)
    }

    @Test
    fun clearingResetsSearchFiltersAndTagSearch() = runTest {
        val (gallery, sheet) = sheetState(
            GalleryQuery(searchText = "fictional", includeTags = setOf("source/art")),
        )
        sheet.open()
        sheet.updateTagSearch("art")
        sheet.clearAll()
        assertEquals("", sheet.noteSearchDraft)
        assertEquals("", sheet.tagSearch)
        assertEquals("", gallery.state.value.query.searchText)
        assertEquals(emptySet(), gallery.state.value.query.includeTags)
    }
}

private fun TestScope.sheetState(
    query: GalleryQuery = GalleryQuery(),
): Pair<GalleryStateHolder, GalleryFilterSheetState> {
    val gallery = GalleryStateHolder(
        repository = EmptyGalleryRepository,
        scope = this,
        initialQuery = query,
        repositoryDispatcher = StandardTestDispatcher(testScheduler),
    )
    return gallery to GalleryFilterSheetState(gallery, this) {}
}

private object EmptyGalleryRepository : GalleryRepository {
    override suspend fun queryPage(query: GalleryQuery): RepositoryResult<GalleryPage> =
        RepositoryResult.Success(GalleryPage(emptyList(), totalCount = 0, offset = query.offset))

    override suspend fun categories(query: GalleryQuery): RepositoryResult<List<GalleryCategory>> =
        RepositoryResult.Success(emptyList())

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
