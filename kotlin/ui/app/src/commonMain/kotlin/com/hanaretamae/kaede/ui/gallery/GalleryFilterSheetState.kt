package com.hanaretamae.kaede.ui.gallery

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.SavedGallerySearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * UI state and actions of the gallery filter sheet and its saved-search dialogs.
 *
 * The gallery query itself stays in [gallery]; this holder owns only what the sheet edits before
 * it is applied (the note-search draft and saved-search name), the tag-option search and category
 * expansion, and the progress and errors of saved-search operations. [hideSheet] animates the
 * platform sheet away before [visible] becomes false.
 */
@Stable
internal class GalleryFilterSheetState(
    private val gallery: GalleryStateHolder,
    private val scope: CoroutineScope,
    private val hideSheet: suspend () -> Unit,
) {
    var visible by mutableStateOf(false)
        private set

    /** Note-search text being edited; applied to the query only by [applyNoteSearch]. */
    var noteSearchDraft by mutableStateOf("")

    /** Text filtering the tag options; matching categories are temporarily expanded. */
    var tagSearch by mutableStateOf("")
        private set
    var expandedCategories by mutableStateOf(emptySet<String>())
        private set
    private var expandedBeforeTagSearch: Set<String>? = null

    var savedSearchMenuExpanded by mutableStateOf(false)

    /** The saved search whose criteria are loaded for editing, or null when creating a new one. */
    var editingSavedSearchName by mutableStateOf<String?>(null)
        private set
    var savedSearchDetails by mutableStateOf<SavedGallerySearch?>(null)
    var saveDialogVisible by mutableStateOf(false)
        private set
    var savedSearchNameDraft by mutableStateOf("")
        private set
    var savedSearchError by mutableStateOf<RepositoryError?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    fun open() {
        noteSearchDraft = gallery.state.value.query.searchText
        visible = true
    }

    /** Called after the platform sheet was dismissed by a gesture or outside tap. */
    fun onDismissed() {
        visible = false
    }

    fun close() {
        scope.launch {
            hideSheet()
            visible = false
        }
    }

    fun updateTagSearch(text: String) {
        val wasSearching = tagSearch.isNotBlank()
        val searching = text.isNotBlank()
        if (searching && !wasSearching) {
            expandedBeforeTagSearch = expandedCategories
        } else if (!searching && wasSearching) {
            expandedCategories = expandedBeforeTagSearch.orEmpty()
            expandedBeforeTagSearch = null
        }
        tagSearch = text
    }

    fun isExpanded(categoryPath: String): Boolean =
        tagSearch.isNotBlank() || categoryPath in expandedCategories

    /** Toggles a category; expansion is fixed while a tag search shows every match. */
    fun toggleCategory(categoryPath: String) {
        if (tagSearch.isNotBlank()) return
        expandedCategories = if (categoryPath in expandedCategories) {
            expandedCategories - categoryPath
        } else {
            expandedCategories + categoryPath
        }
    }

    fun applyNoteSearch() {
        gallery.setQuery(gallery.state.value.query.copy(searchText = noteSearchDraft))
        close()
    }

    fun clearAll() {
        noteSearchDraft = ""
        updateTagSearch("")
        gallery.setQuery(
            gallery.state.value.query.copy(
                searchText = "",
                includeTags = emptySet(),
                andTags = emptySet(),
                excludedTags = emptySet(),
                virtualFilters = emptySet(),
            ),
        )
    }

    fun cancelEditing() {
        editingSavedSearchName = null
    }

    /** Updates the saved search being edited, or asks for a name for a new one. */
    fun saveCurrentSearch(onSaveSearch: (suspend (SavedGallerySearch) -> RepositoryResult<Unit>)?) {
        savedSearchMenuExpanded = false
        val updateName = editingSavedSearchName
        if (updateName != null && onSaveSearch != null) {
            save(updateName, onSaveSearch) { editingSavedSearchName = null }
        } else {
            savedSearchNameDraft = ""
            savedSearchError = null
            saveDialogVisible = true
        }
    }

    fun updateSavedSearchName(name: String) {
        savedSearchNameDraft = name.take(MAX_SAVED_SEARCH_NAME_LENGTH)
    }

    fun confirmSaveDialog(onSaveSearch: (suspend (SavedGallerySearch) -> RepositoryResult<Unit>)?) {
        val saveSearch = onSaveSearch ?: return
        save(savedSearchNameDraft, saveSearch) { saveDialogVisible = false }
    }

    fun cancelSaveDialog() {
        saveDialogVisible = false
        savedSearchError = null
    }

    fun showDetails(search: SavedGallerySearch) {
        savedSearchMenuExpanded = false
        savedSearchDetails = search
    }

    /** Applies a saved search and closes the sheet. */
    fun applySavedSearch(search: SavedGallerySearch) {
        savedSearchMenuExpanded = false
        editingSavedSearchName = null
        loadSavedSearch(search)
        close()
    }

    /** Loads a saved search into the sheet so saving updates it in place. */
    fun editSavedSearch(search: SavedGallerySearch) {
        loadSavedSearch(search)
        editingSavedSearchName = search.name
        savedSearchError = null
        savedSearchDetails = null
    }

    fun deleteSavedSearch(name: String, onDeleteSavedSearch: (suspend (String) -> RepositoryResult<Unit>)?) {
        val deleteSearch = onDeleteSavedSearch ?: return
        scope.launch {
            when (val result = deleteSearch(name)) {
                is RepositoryResult.Success -> {
                    savedSearchError = null
                    if (editingSavedSearchName?.equals(name, ignoreCase = true) == true) {
                        editingSavedSearchName = null
                    }
                }
                is RepositoryResult.Failure -> savedSearchError = result.error
            }
        }
    }

    private fun loadSavedSearch(search: SavedGallerySearch) {
        noteSearchDraft = search.searchText
        updateTagSearch("")
        gallery.setQuery(search.toQuery(gallery.state.value.query.pageSize))
    }

    /** Saves the current query with the note-search draft applied, then closes the sheet. */
    private fun save(
        name: String,
        saveSearch: suspend (SavedGallerySearch) -> RepositoryResult<Unit>,
        onSaved: () -> Unit,
    ) {
        val query = gallery.state.value.query.copy(searchText = noteSearchDraft)
        gallery.setQuery(query)
        saving = true
        scope.launch {
            try {
                when (val result = saveSearch(SavedGallerySearch.fromQuery(name, query))) {
                    is RepositoryResult.Success -> {
                        savedSearchError = null
                        onSaved()
                        close()
                    }
                    is RepositoryResult.Failure -> savedSearchError = result.error
                }
            } finally {
                saving = false
            }
        }
    }

    private companion object {
        const val MAX_SAVED_SEARCH_NAME_LENGTH = 64
    }
}
