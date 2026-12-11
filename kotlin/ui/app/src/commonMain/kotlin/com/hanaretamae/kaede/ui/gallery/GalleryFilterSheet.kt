@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.hanaretamae.kaede.ui.gallery
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.SheetState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.model.GalleryContent
import com.hanaretamae.kaede.core.model.GallerySortField
import com.hanaretamae.kaede.core.model.SortDirection
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule
import com.hanaretamae.kaede.core.settings.SavedGallerySearch
import com.hanaretamae.kaede.core.settings.isGalleryTagDisplayed

/** The filter and search sheet; all of its UI state and actions live in [sheet]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GalleryFilterSheet(
    sheet: GalleryFilterSheetState,
    sheetState: SheetState,
    state: GalleryUiState,
    stateHolder: GalleryStateHolder,
    strings: GalleryStrings,
    savedSearches: List<SavedGallerySearch>,
    onSaveSearch: (suspend (SavedGallerySearch) -> RepositoryResult<Unit>)?,
    onDeleteSavedSearch: (suspend (String) -> RepositoryResult<Unit>)?,
    includedTagPrefixes: List<String>,
    hiddenTagPrefixes: List<String>,
    tagColorRules: List<GalleryTagColorRule>,
) {
    if (sheet.visible) {
        ModalBottomSheet(
            modifier = Modifier.testTag("GalleryFilterSheet"),
            onDismissRequest = sheet::onDismissed,
            sheetState = sheetState,
            sheetMaxWidth = BottomSheetDefaults.SheetMaxWidth,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .height(72.dp)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(strings.filters, style = MaterialTheme.typography.titleLarge)
                        sheet.editingSavedSearchName?.let { name ->
                            Text(
                                "${strings.editingSavedSearch}: $name",
                                modifier = Modifier.testTag("editing-saved-search"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (sheet.editingSavedSearchName != null) {
                        IconButton(onClick = sheet::cancelEditing, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, strings.cancel)
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("GalleryFilterSortSurface"),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ConnectedChoiceGroup(
                            options = listOf(
                                GallerySortField.CREATED,
                                GallerySortField.PUBLISHED,
                            ),
                            selected = state.query.sortField,
                            label = {
                                if (it == GallerySortField.CREATED) strings.created
                                else strings.published
                            },
                            onSelect = {
                                stateHolder.setQuery(state.query.copy(sortField = it))
                            },
                        )
                        ConnectedChoiceGroup(
                            options = listOf(
                                SortDirection.DESCENDING,
                                SortDirection.ASCENDING,
                            ),
                            selected = state.query.sortDirection,
                            label = {
                                if (it == SortDirection.DESCENDING) strings.descending
                                else strings.ascending
                            },
                            onSelect = {
                                stateHolder.setQuery(state.query.copy(sortDirection = it))
                            },
                        )
                    }
                }
                SegmentedListItem(
                    onClick = {
                        stateHolder.setQuery(
                            state.query.copy(
                                fuzzySearchEnabled = !state.query.fuzzySearchEnabled,
                            ),
                            debounceSearch = true,
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    trailingContent = {
                        Switch(
                            checked = state.query.fuzzySearchEnabled,
                            onCheckedChange = null,
                            thumbContent = if (state.query.fuzzySearchEnabled) {
                                {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    },
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Text(strings.fuzzySearch)
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        value = sheet.noteSearchDraft,
                        onValueChange = { sheet.noteSearchDraft = it },
                        placeholder = { Text(strings.searchNotes) },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null)
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { sheet.applyNoteSearch() },
                        ),
                        shape = CircleShape,
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    // Material 3 Expressive standard button group: the pressed action widens
                    // and its neighbors yield. Overflowing actions move into the group menu.
                    val applySource = remember { MutableInteractionSource() }
                    val savedSource = remember { MutableInteractionSource() }
                    val clearSource = remember { MutableInteractionSource() }
                    ButtonGroup(
                        overflowIndicator = { menuState ->
                            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        customItem(
                            buttonGroupContent = {
                                KaedeTooltip(strings.applySearch) {
                                    FilledTonalIconButton(
                                        modifier = Modifier.size(56.dp).animateWidth(applySource),
                                        interactionSource = applySource,
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        onClick = { sheet.applyNoteSearch() },
                                    ) { Icon(Icons.Filled.Search, strings.applySearch, Modifier.size(28.dp)) }
                                }
                            },
                            menuContent = { menuState ->
                                DropdownMenuItem(
                                    text = { Text(strings.applySearch) },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    onClick = {
                                        menuState.dismiss()
                                        sheet.applyNoteSearch()
                                    },
                                )
                            },
                        )
                        customItem(
                            buttonGroupContent = {
                                Box {
                                    KaedeTooltip(strings.savedSearches) {
                                        FilledTonalIconButton(
                                            modifier = Modifier.size(56.dp)
                                                .animateWidth(savedSource),
                                            interactionSource = savedSource,
                                            shapes = IconButtonDefaults.shapes(),
                                            onClick = { sheet.savedSearchMenuExpanded = true },
                                        ) {
                                            Icon(Icons.Filled.Bookmark, strings.savedSearches, Modifier.size(24.dp))
                                        }
                                    }
                                    val savedSearchMenuItemCount =
                                        1 + maxOf(1, savedSearches.size) +
                                            if (sheet.savedSearchError != null) 1 else 0
                                    KaedeMenu(
                                        expanded = sheet.savedSearchMenuExpanded,
                                        onDismissRequest = { sheet.savedSearchMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    sheet.editingSavedSearchName?.let {
                                                        "${strings.updateSavedSearch}: $it"
                                                    } ?: strings.saveSearch,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            shape = MenuDefaults.itemShape(
                                                0,
                                                savedSearchMenuItemCount,
                                            ).shape,
                                            leadingIcon = {
                                                Icon(
                                                    if (sheet.editingSavedSearchName == null) {
                                                        Icons.Filled.Add
                                                    } else {
                                                        Icons.Filled.Bookmark
                                                    },
                                                    contentDescription = null,
                                                )
                                            },
                                            enabled = onSaveSearch != null && !sheet.saving,
                                            onClick = { sheet.saveCurrentSearch(onSaveSearch) },
                                        )
                                        if (savedSearches.isEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text(strings.noSavedSearches) },
                                                shape = MenuDefaults.itemShape(
                                                    1,
                                                    savedSearchMenuItemCount,
                                                ).shape,
                                                enabled = false,
                                                onClick = {},
                                            )
                                        } else {
                                            savedSearches.forEachIndexed { index, savedSearch ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            savedSearch.name,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                    shape = MenuDefaults.itemShape(
                                                        index + 1,
                                                        savedSearchMenuItemCount,
                                                    ).shape,
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Filled.Bookmark,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                    trailingContent = {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            IconButton(
                                                                shapes = IconButtonDefaults.shapes(),
                                                                onClick = { sheet.showDetails(savedSearch) },
                                                            ) {
                                                                Icon(
                                                                    Icons.Filled.Info,
                                                                    "${strings.viewSavedSearch}: ${savedSearch.name}",
                                                                )
                                                            }
                                                            IconButton(
                                                                shapes = IconButtonDefaults.shapes(),
                                                                enabled = onDeleteSavedSearch != null,
                                                                onClick = {
                                                                    sheet.deleteSavedSearch(savedSearch.name, onDeleteSavedSearch)
                                                                },
                                                            ) {
                                                                Icon(
                                                                    Icons.Filled.Delete,
                                                                    "${strings.deleteSavedSearch}: ${savedSearch.name}",
                                                                )
                                                            }
                                                        }
                                                    },
                                                    onClick = { sheet.applySavedSearch(savedSearch) },
                                                )
                                            }
                                        }
                                        sheet.savedSearchError?.let { error ->
                                            DropdownMenuItem(
                                                shape = MenuDefaults.itemShape(
                                                    savedSearchMenuItemCount - 1,
                                                    savedSearchMenuItemCount,
                                                ).shape,
                                                text = {
                                                    Text(
                                                        strings.error(error),
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                },
                                                enabled = false,
                                                onClick = {},
                                            )
                                        }
                                    }
                                }
                            },
                            menuContent = { menuState ->
                                DropdownMenuItem(
                                    text = { Text(strings.savedSearches) },
                                    leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                                    onClick = {
                                        menuState.dismiss()
                                        sheet.savedSearchMenuExpanded = true
                                    },
                                )
                            },
                        )
                        customItem(
                            buttonGroupContent = {
                                KaedeTooltip(strings.clearAllSearchAndFilters) {
                                    FilledTonalIconButton(
                                        modifier = Modifier.size(56.dp).animateWidth(clearSource),
                                        interactionSource = clearSource,
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                        ),
                                        onClick = { sheet.clearAll() },
                                    ) {
                                        Icon(
                                            Icons.Filled.Clear,
                                            strings.clearAllSearchAndFilters,
                                            Modifier.size(28.dp),
                                        )
                                    }
                                }
                            },
                            menuContent = { menuState ->
                                DropdownMenuItem(
                                    text = { Text(strings.clearAllSearchAndFilters) },
                                    leadingIcon = { Icon(Icons.Filled.Clear, contentDescription = null) },
                                    onClick = {
                                        menuState.dismiss()
                                        sheet.clearAll()
                                    },
                                )
                            },
                        )
                    }
                }
                TextField(
                    value = sheet.tagSearch,
                    onValueChange = sheet::updateTagSearch,
                    placeholder = { Text(strings.filterSearch) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null)
                    },
                    // The search-term legend is the field's supporting text.
                    supportingText = {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().testTag("GalleryFilterLegend"),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf(
                                Icons.Filled.Add to "${strings.includeAny} (#tag)",
                                Icons.Filled.DoneAll to "${strings.includeAll} (+#tag)",
                                Icons.Filled.Remove to "${strings.exclude} (-#tag)",
                                Icons.Filled.Search to strings.fuzzySearchTerm,
                                Icons.Filled.Check to strings.exactWordTerm,
                            ).forEach { (icon, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(label)
                                }
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                state.categoriesError?.let {
                    Text(
                        strings.error(it),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (state.categoriesLoading && state.categories.isEmpty()) {
                    LoadingIndicator(
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp),
                    )
                } else if (state.categories.isEmpty()) {
                    Text(strings.noTags, modifier = Modifier.padding(16.dp))
                } else {
                    val visibleCategories = state.categories.mapNotNull { category ->
                            val selectedFilterCount = category.options.count { option ->
                                option.virtualFilter?.let { it in state.query.virtualFilters }
                                    ?: (
                                        option.fullTag in state.query.includeTags ||
                                            option.fullTag in state.query.andTags ||
                                            option.fullTag in state.query.excludedTags
                                        )
                            }
                            val options = category.options.filter { option ->
                                val visible = option.virtualFilter != null ||
                                    isGalleryTagDisplayed(
                                        option.fullTag,
                                        includedTagPrefixes,
                                        hiddenTagPrefixes,
                                    )
                                val label = option.virtualFilter?.let { strings.virtualLabel(it) }
                                    ?: option.name
                                visible && (
                                    sheet.tagSearch.isBlank() ||
                                        tagOptionMatches(
                                            category = category.displayName,
                                            name = label,
                                            fullTag = option.fullTag,
                                            query = sheet.tagSearch,
                                            fuzzySearchEnabled = state.query.fuzzySearchEnabled,
                                        )
                                    )
                            }
                            if (options.isEmpty()) null else Triple(category, options, selectedFilterCount)
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        visibleCategories.forEachIndexed { categoryIndex, (category, options, selectedFilterCount) ->
                                val expanded = sheet.isExpanded(category.path)
                                item(key = "category:${category.path}") {
                                    // One connected Expressive list: the group's ends are rounded and
                                    // the categories between them are separated by the segmented gap.
                                    val shapes = ListItemDefaults.segmentedShapes(
                                        categoryIndex,
                                        visibleCategories.size,
                                    )
                                    val chevronRotation by animateFloatAsState(
                                        targetValue = if (expanded) 180f else 0f,
                                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    )
                                    Surface(
                                        modifier = Modifier.fillMaxWidth()
                                            .testTag("GalleryFilterCategorySurface"),
                                        shape = shapes.shape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Column {
                                            SegmentedListItem(
                                                onClick = { sheet.toggleCategory(category.path) },
                                                modifier = Modifier.fillMaxWidth(),
                                                shapes = shapes,
                                                colors = ListItemDefaults.segmentedColors(
                                                    containerColor = Color.Transparent,
                                                ),
                                                contentPadding = PaddingValues(0.dp),
                                                trailingContent = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        FilterCountBadge(strings.optionCount(category.count))
                                                        Icon(
                                                            imageVector = Icons.Filled.ExpandMore,
                                                            contentDescription = null,
                                                            modifier = Modifier.rotate(chevronRotation),
                                                        )
                                                    }
                                                },
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(start = 16.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    if (selectedFilterCount > 0) {
                                                        FilterCountBadge(
                                                            strings.optionCount(selectedFilterCount.toLong()),
                                                        )
                                                    }
                                                    Text(category.displayName)
                                                }
                                            }
                                            AnimatedVisibility(
                                                visible = expanded,
                                                enter = expandVertically(
                                                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                                                ) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                                                exit = shrinkVertically(
                                                    MaterialTheme.motionScheme.fastSpatialSpec(),
                                                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                                            ) {
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth()
                                                        .padding(horizontal = 16.dp)
                                                        .padding(top = 8.dp, bottom = 12.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    options.forEach { option ->
                                                        val virtual = option.virtualFilter
                                                        val selectedMode = when {
                                                            virtual != null &&
                                                                virtual in state.query.virtualFilters ->
                                                                strings.includeAny
                                                            virtual != null -> strings.inactive
                                                            option.fullTag in state.query.includeTags ->
                                                                strings.includeAny
                                                            option.fullTag in state.query.andTags ->
                                                                strings.includeAll
                                                            option.fullTag in state.query.excludedTags ->
                                                                strings.exclude
                                                            else -> strings.inactive
                                                        }
                                                        FilterOption(
                                                            option = option,
                                                            label = virtual?.let {
                                                                strings.virtualLabel(it)
                                                            } ?: option.name,
                                                            selectedMode = selectedMode,
                                                            color = Color(
                                                                GalleryTagColorCodec.colorFor(
                                                                    option.fullTag,
                                                                    tagColorRules,
                                                                ),
                                                            ),
                                                            strings = strings,
                                                            onClick = {
                                                                if (virtual == null) {
                                                                    stateHolder.cycleTagSelection(
                                                                        option.fullTag,
                                                                    )
                                                                } else {
                                                                    stateHolder.setVirtualFilter(
                                                                        virtual,
                                                                        virtual !in state.query.virtualFilters,
                                                                    )
                                                                }
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
}

/** Saved-search details and naming dialogs opened from the filter sheet. */
@Composable
internal fun GallerySavedSearchDialogs(
    sheet: GalleryFilterSheetState,
    state: GalleryUiState,
    strings: GalleryStrings,
    onSaveSearch: (suspend (SavedGallerySearch) -> RepositoryResult<Unit>)?,
) {
    sheet.savedSearchDetails?.let { savedSearch ->
        AlertDialog(
            modifier = Modifier.testTag("saved-search-details"),
            onDismissRequest = { sheet.savedSearchDetails = null },
            title = {
                Text("${strings.savedSearchDetails}: ${savedSearch.name}")
            },
            text = {
                val emptyValue = "—"
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SavedSearchDetailRow(
                        strings.savedSearchContentMode,
                        if (savedSearch.content == GalleryContent.NOTES) {
                            strings.notes
                        } else {
                            strings.media
                        },
                    )
                    SavedSearchDetailRow(
                        strings.searchNotes,
                        savedSearch.searchText.ifBlank { emptyValue },
                    )
                    SavedSearchDetailRow(
                        strings.fuzzySearch,
                        if (savedSearch.fuzzySearchEnabled) strings.enabled else strings.disabled,
                    )
                    SavedSearchDetailRow(
                        strings.includeAny,
                        savedSearch.includeTags.sorted().joinToString(", ").ifEmpty { emptyValue },
                    )
                    SavedSearchDetailRow(
                        strings.includeAll,
                        savedSearch.andTags.sorted().joinToString(", ").ifEmpty { emptyValue },
                    )
                    SavedSearchDetailRow(
                        strings.exclude,
                        savedSearch.excludedTags.sorted().joinToString(", ").ifEmpty {
                            emptyValue
                        },
                    )
                    SavedSearchDetailRow(
                        strings.savedSearchVirtualFilters,
                        savedSearch.virtualFilters.sortedBy { it.ordinal }
                            .joinToString(", ") { strings.virtualLabel(it) }
                            .ifEmpty { emptyValue },
                    )
                    SavedSearchDetailRow(
                        strings.savedSearchSort,
                        "${if (savedSearch.sortField == GallerySortField.CREATED) {
                            strings.created
                        } else {
                            strings.published
                        }} · ${if (savedSearch.sortDirection == SortDirection.DESCENDING) {
                            strings.descending
                        } else {
                            strings.ascending
                        }}",
                    )
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    enabled = onSaveSearch != null && !sheet.saving,
                    onClick = { sheet.editSavedSearch(savedSearch) },
                ) { Text(strings.editSavedSearch) }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { sheet.savedSearchDetails = null },
                ) { Text(strings.cancel) }
            },
        )
    }
    if (sheet.saveDialogVisible) {
        AlertDialog(
            onDismissRequest = { sheet.cancelSaveDialog() },
            title = { Text(strings.saveSearchTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = sheet.savedSearchNameDraft,
                        onValueChange = sheet::updateSavedSearchName,
                        label = { Text(strings.searchName) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("saved-search-name"),
                    )
                    sheet.savedSearchError?.let { error ->
                        Text(
                            strings.error(error),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    enabled = onSaveSearch != null &&
                        sheet.savedSearchNameDraft.isNotBlank() &&
                        !sheet.saving,
                    onClick = { sheet.confirmSaveDialog(onSaveSearch) },
                ) { Text(strings.saveSearch) }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { sheet.cancelSaveDialog() },
                ) { Text(strings.cancel) }
            },
        )
    }
}
