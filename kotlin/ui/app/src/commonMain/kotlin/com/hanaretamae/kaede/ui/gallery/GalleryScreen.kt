@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AppBarRow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.model.GalleryContent
import com.hanaretamae.kaede.core.model.GalleryEntry
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.GalleryTagDisplayPrefixesCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule
import com.hanaretamae.kaede.core.settings.SavedGallerySearch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GalleryScreen(
    stateHolder: GalleryStateHolder,
    onEntrySelected: (GalleryEntry) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    strings: GalleryStrings = EnglishGalleryStrings,
    showTilePosition: Boolean = false,
    showLoadedRange: Boolean = true,
    showCounts: Boolean = true,
    showMissingMediaIcon: Boolean = false,
    fixedColumnCount: Int = 0,
    minimumAdaptiveCellWidthDp: Float = GALLERY_GRID_MIN_CELL_WIDTH_DP,
    enableDirectDragScrolling: Boolean = false,
    gridState: LazyGridState = rememberLazyGridState(),
    vaultName: String? = null,
    includedTagPrefixes: List<String> = GalleryTagDisplayPrefixesCodec.DEFAULT_INCLUDED,
    hiddenTagPrefixes: List<String> = GalleryTagDisplayPrefixesCodec.DEFAULT_HIDDEN,
    tagColorRules: List<GalleryTagColorRule> = GalleryTagColorCodec.DEFAULT_RULES,
    galleryThumbnail: @Composable (MediaId, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onRescan: (suspend () -> RepositoryResult<*>)? = null,
    rescanOnStart: Boolean = false,
    savedSearches: List<SavedGallerySearch> = emptyList(),
    onSaveSearch: (suspend (SavedGallerySearch) -> RepositoryResult<Unit>)? = null,
    onDeleteSavedSearch: (suspend (String) -> RepositoryResult<Unit>)? = null,
) {
    val state by stateHolder.state.collectAsState()
    val visibleGridIndices by remember(gridState) {
        derivedStateOf {
            gridState.layoutInfo.visibleItemsInfo.mapTo(mutableSetOf()) { it.index }
        }
    }
    val galleryCoroutineScope = rememberCoroutineScope()
    val galleryFlingBehavior = ScrollableDefaults.flingBehavior()
    val filterSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(
            SheetValue.Hidden,
            SheetValue.PartiallyExpanded,
            SheetValue.Expanded,
        ),
    )
    val filterSheet = remember(stateHolder, filterSheetState) {
        GalleryFilterSheetState(stateHolder, galleryCoroutineScope, filterSheetState::hide)
    }
    var contentMenuExpanded by remember(stateHolder) { mutableStateOf(false) }
    var showJumpDialog by remember(stateHolder) { mutableStateOf(false) }
    var positionDraft by remember(stateHolder) { mutableStateOf("") }
    var positionError by remember(stateHolder) { mutableStateOf(false) }
    var pendingJumpOffset by remember(stateHolder) { mutableStateOf<Long?>(null) }
    var jumpProgressVisible by remember(stateHolder) { mutableStateOf(false) }
    var highlightedJumpOffset by remember(stateHolder) { mutableStateOf<Long?>(null) }
    var jumpHighlightRevision by remember(stateHolder) { mutableIntStateOf(0) }
    var showScrollbar by remember(gridState) { mutableStateOf(false) }
    var draggingScrollbar by remember(gridState) { mutableStateOf(false) }
    val scrollbarInteractionSource = remember(gridState) { MutableInteractionSource() }
    val hoveringScrollbar by scrollbarInteractionSource.collectIsHoveredAsState()
    var scrollbarDragFraction by remember(gridState) { mutableStateOf<Float?>(null) }
    val scrollbarAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showScrollbar) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "galleryScrollbarAlpha",
    )
    var visibleItemIndex by remember(stateHolder) { mutableStateOf(0) }
    var previousQuery by remember(stateHolder) { mutableStateOf(state.query) }
    val jumpFocusRequester = remember { FocusRequester() }
    LaunchedEffect(stateHolder) {
        stateHolder.start(if (rescanOnStart) onRescan else null)
    }
    LaunchedEffect(state.query) {
        if (previousQuery != state.query) {
            previousQuery = state.query
            pendingJumpOffset = null
            jumpProgressVisible = false
            highlightedJumpOffset = null
            visibleItemIndex = 0
            gridState.scrollToItem(0)
        }
    }
    LaunchedEffect(showJumpDialog) {
        if (showJumpDialog) jumpFocusRequester.requestFocus()
    }
    LaunchedEffect(gridState, stateHolder) {
        combine(
            stateHolder.state,
            snapshotFlow {
                gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            },
            snapshotFlow { gridState.firstVisibleItemIndex },
        ) { current, lastVisibleIndex, firstVisibleIndex ->
            Triple(current, lastVisibleIndex, firstVisibleIndex)
        }.collect { (current, lastVisibleIndex, firstVisibleIndex) ->
            visibleItemIndex = firstVisibleIndex
            val prefetchFrom = (current.entries.size - PREFETCH_THRESHOLD).coerceAtLeast(0)
            if (
                !current.searching &&
                current.canLoadMore &&
                !current.loading &&
                lastVisibleIndex >= prefetchFrom
            ) {
                stateHolder.loadMore()
            }
            if (
                pendingJumpOffset == null &&
                !jumpProgressVisible &&
                !current.searching &&
                current.pageOffset > 0 &&
                !current.loading &&
                firstVisibleIndex <= PREFETCH_THRESHOLD
            ) {
                stateHolder.loadPrevious()
            }
        }
    }
    LaunchedEffect(gridState, draggingScrollbar, hoveringScrollbar) {
        if (draggingScrollbar || hoveringScrollbar) {
            showScrollbar = true
        } else {
            snapshotFlow { gridState.isScrollInProgress }.collectLatest { scrolling ->
                if (scrolling) {
                    showScrollbar = true
                } else {
                    delay(GALLERY_SCROLLBAR_HIDE_DELAY_MILLIS)
                    showScrollbar = false
                }
            }
        }
    }
    LaunchedEffect(state.pageOffset, state.loading, state.entries.size, pendingJumpOffset) {
        val targetOffset = pendingJumpOffset
        if (targetOffset != null && !state.loading) {
            when {
                state.error != null -> pendingJumpOffset = null
                state.entries.isNotEmpty() &&
                    targetOffset >= state.pageOffset &&
                    targetOffset < state.pageOffset + state.entries.size -> {
                    gridState.animateScrollToItem((targetOffset - state.pageOffset).toInt())
                    pendingJumpOffset = null
                    jumpProgressVisible = false
                    highlightedJumpOffset = targetOffset
                    jumpHighlightRevision++
                    delay(JUMP_HIGHLIGHT_MILLIS)
                    if (highlightedJumpOffset == targetOffset) {
                        highlightedJumpOffset = null
                    }
                }
            }
        }
    }
    val visibleRange = galleryVisibleRange(
        pageOffset = state.pageOffset,
        entryCount = state.entries.size,
        totalCount = state.totalCount ?: 0,
        visibleItemIndex = visibleItemIndex,
        pageSize = state.query.pageSize,
    )

    val galleryScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val galleryTopBarColor = if (
        gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
    ) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        Color.Transparent
    }
    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(galleryScrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    scrollBehavior = galleryScrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = galleryTopBarColor,
                        scrolledContainerColor = galleryTopBarColor,
                    ),
                    title = {
                        Text(
                            text = vaultName ?: strings.title,
                            fontWeight = if (vaultName != null) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    subtitle = {
                        Text(
                            text = state.totalCount?.let { total ->
                                if (showLoadedRange) {
                                    visibleRange?.let { range ->
                                        strings.count(range.first, range.last, total)
                                    } ?: strings.totalCount(total)
                                } else {
                                    strings.totalCount(total)
                                }
                            } ?: strings.loading,
                            maxLines = 1,
                        )
                    },
                    actions = {
                        val activeCount = state.query.includeTags.size +
                            state.query.andTags.size +
                            state.query.excludedTags.size +
                            state.query.virtualFilters.size +
                            (if (state.query.searchText.isBlank()) 0 else 1)
                        val jumpEnabled = !state.loading && !state.searching &&
                            (state.totalCount ?: 0L) > 0
                        val contentLabel = if (state.query.content == GalleryContent.NOTES) {
                            strings.notes
                        } else {
                            strings.media
                        }
                        val contentIcon = if (state.query.content == GalleryContent.NOTES) {
                            Icons.AutoMirrored.Filled.StickyNote2
                        } else {
                            Icons.Filled.Image
                        }
                        val reload = {
                            val rescan = onRescan
                            if (rescan == null) stateHolder.refresh() else stateHolder.rescan(rescan)
                        }
                        val disabledColors = IconButtonDefaults.iconButtonColors(
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        // Material 3 Expressive app bar actions: actions that do not fit move into
                        // the overflow menu instead of being clipped on narrow windows.
                        AppBarRow(
                            overflowIndicator = { menuState ->
                                KaedeIconButton(label = strings.moreActions, onClick = menuState::show) {
                                    Icon(Icons.Filled.MoreVert, strings.moreActions)
                                }
                            },
                        ) {
                            customItem(
                                appbarContent = {
                                    BadgedBox(
                                        badge = {
                                            if (activeCount > 0) {
                                                GalleryNumberBadge { Text(activeCount.toString()) }
                                            }
                                        },
                                    ) {
                                        KaedeIconButton(
                                            label = strings.filters,
                                            onClick = filterSheet::open,
                                            colors = disabledColors,
                                        ) {
                                            Icon(Icons.Filled.FilterList, strings.filters)
                                        }
                                    }
                                },
                                menuContent = { menuState ->
                                    GalleryAppBarMenuItem(strings.filters, Icons.Filled.FilterList) {
                                        menuState.dismiss()
                                        filterSheet.open()
                                    }
                                },
                            )
                            customItem(
                                appbarContent = {
                                    KaedeIconButton(
                                        label = strings.jump,
                                        onClick = {
                                            positionDraft = ""
                                            positionError = false
                                            showJumpDialog = true
                                        },
                                        enabled = jumpEnabled,
                                        colors = disabledColors,
                                    ) {
                                        Icon(Icons.Filled.LocationSearching, strings.jump)
                                    }
                                },
                                menuContent = { menuState ->
                                    GalleryAppBarMenuItem(
                                        strings.jump,
                                        Icons.Filled.LocationSearching,
                                        enabled = jumpEnabled,
                                    ) {
                                        menuState.dismiss()
                                        positionDraft = ""
                                        positionError = false
                                        showJumpDialog = true
                                    }
                                },
                            )
                            customItem(
                                appbarContent = {
                                    Box {
                                        KaedeIconButton(
                                            label = contentLabel,
                                            onClick = { contentMenuExpanded = true },
                                        ) {
                                            Icon(imageVector = contentIcon, contentDescription = contentLabel)
                                        }
                                        GalleryContentMenu(
                                            expanded = contentMenuExpanded,
                                            content = state.query.content,
                                            strings = strings,
                                            onDismissRequest = { contentMenuExpanded = false },
                                            onSelect = { content ->
                                                contentMenuExpanded = false
                                                stateHolder.setQuery(state.query.copy(content = content))
                                            },
                                        )
                                    }
                                },
                                // The switch's own menu is anchored to its button, which is not
                                // laid out while the switch is in the overflow menu, so the
                                // overflow menu lists the choices itself.
                                menuContent = { menuState ->
                                    for (content in GalleryContent.entries) {
                                        GalleryAppBarMenuItem(
                                            text = if (content == GalleryContent.NOTES) strings.notes else strings.media,
                                            icon = if (content == GalleryContent.NOTES) {
                                                Icons.AutoMirrored.Filled.StickyNote2
                                            } else {
                                                Icons.Filled.Image
                                            },
                                            selected = content == state.query.content,
                                        ) {
                                            menuState.dismiss()
                                            stateHolder.setQuery(state.query.copy(content = content))
                                        }
                                    }
                                },
                            )
                            customItem(
                                appbarContent = {
                                    // A Vault rescan can take a while (notably Android SAF
                                    // enumeration), so show progress in place of the button
                                    // instead of a disabled button.
                                    if (state.rescanning) {
                                        Box(
                                            modifier = Modifier.size(48.dp).semantics {
                                                contentDescription = strings.reloading
                                            },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            LoadingIndicator(Modifier.size(40.dp))
                                        }
                                    } else {
                                        KaedeIconButton(
                                            label = strings.reload,
                                            onClick = reload,
                                            enabled = !state.loading,
                                            colors = disabledColors,
                                        ) {
                                            Icon(Icons.Filled.Refresh, strings.reload)
                                        }
                                    }
                                },
                                menuContent = { menuState ->
                                    GalleryAppBarMenuItem(
                                        if (state.rescanning) strings.reloading else strings.reload,
                                        Icons.Filled.Refresh,
                                        enabled = !state.loading && !state.rescanning,
                                    ) {
                                        menuState.dismiss()
                                        reload()
                                    }
                                },
                            )
                            customItem(
                                appbarContent = {
                                    KaedeIconButton(label = strings.settings, onClick = onSettings) {
                                        Icon(Icons.Filled.Settings, strings.settings)
                                    }
                                },
                                menuContent = { menuState ->
                                    GalleryAppBarMenuItem(strings.settings, Icons.Filled.Settings) {
                                        menuState.dismiss()
                                        onSettings()
                                    }
                                },
                            )
                        }
                    },
                )
            }
        },
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets),
        ) {
            if (jumpProgressVisible) {
                val targetOffset = pendingJumpOffset
                AlertDialog(
                    onDismissRequest = {
                        if (!state.loading) jumpProgressVisible = false
                    },
                    title = { Text(strings.jumpTitle) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.loading) {
                                LoadingIndicator(
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                            }
                            Text(
                                if (state.error == null && state.loading) {
                                    strings.jumpLoading((targetOffset ?: 0) + 1)
                                } else {
                                    strings.jumpFailed
                                },
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                if (state.loading) {
                                    stateHolder.cancelJump()
                                    pendingJumpOffset = null
                                } else {
                                    stateHolder.dismissJumpError()
                                }
                                jumpProgressVisible = false
                            },
                        ) {
                            Text(if (state.loading) strings.cancel else strings.close)
                        }
                    },
                )
            }
            val error = state.error
            error?.let {
                Text(
                    text = strings.error(it),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            state.rescanError?.let {
                Text(
                    text = strings.error(it),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            AnimatedVisibility(visible = state.searching || state.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (state.entries.isEmpty() && !state.loading) {
                Column(
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = error?.let(strings.error) ?: strings.noItems)
                    if (error != null) {
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = stateHolder::refresh) {
                            Text(strings.retry)
                        }
                    }

                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    val galleryWidthDp = maxWidth.value
                    val columnCount = if (fixedColumnCount == 0) {
                        galleryAdaptiveColumnCount(galleryWidthDp, minimumAdaptiveCellWidthDp)
                    } else {
                        fixedColumnCount
                    }
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columnCount),
                            modifier = Modifier.fillMaxSize()
                                .testTag("gallery-grid")
                                .then(
                                    if (enableDirectDragScrolling) {
                                        Modifier.directVerticalDragScroll(
                                            gridState,
                                            galleryFlingBehavior,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val indexRevision = state.indexRevision
                            itemsIndexed(
                                items = state.entries,
                                key = { _, entry -> entry.stableKey(indexRevision) },
                            ) { index, entry ->
                                GalleryTile(
                                    entry = entry,
                                    strings = strings,
                                    position = state.pageOffset + index + 1L,
                                    showPosition = showTilePosition,
                                    showCounts = showCounts,
                                    showMissingMediaIcon = showMissingMediaIcon,
                                    galleryThumbnail = galleryThumbnail,
                                    isVisible = index in visibleGridIndices,
                                    highlighted = highlightedJumpOffset == state.pageOffset + index,
                                    highlightRevision = jumpHighlightRevision,
                                    onClick = { onEntrySelected(entry) },
                                )
                            }
                            if (state.error != null && state.entries.isNotEmpty()) {
                                item(key = "load-more") {
                                    TextButton(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = stateHolder::loadMore,
                                        enabled = !state.loading,
                                    ) {
                                        Text(strings.retry)
                                    }
                                }
                            }
                        }
                        val visibleItemsInfo = gridState.layoutInfo.visibleItemsInfo.filter {
                            it.index < state.entries.size
                        }
                        val visibleRows = visibleItemsInfo.map { it.offset.y }.distinct().size
                        val totalItems = state.totalCount ?: 0L
                        val totalRows = if (totalItems == 0L) {
                            0L
                        } else {
                            (totalItems - 1) / columnCount + 1
                        }
                        if (totalRows > visibleRows && visibleRows > 0 && !state.searching) {
                            BoxWithConstraints(
                                modifier = Modifier.align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .width(160.dp)
                                    .zIndex(1f),
                            ) {
                                val trackHeight = (maxHeight - 24.dp).coerceAtLeast(32.dp)
                                val thumbHeight = (trackHeight *
                                    (visibleRows.toDouble() / totalRows.toDouble()).toFloat())
                                    .coerceIn(32.dp, trackHeight)
                                val lastPosition = (totalRows - visibleRows).coerceAtLeast(1L) *
                                    columnCount
                                val currentPosition = (state.pageOffset +
                                    gridState.firstVisibleItemIndex).coerceAtLeast(0L)
                                val firstVisibleItem = visibleItemsInfo.firstOrNull()
                                val withinRowFraction = firstVisibleItem?.size?.height
                                    ?.takeIf { it > 0 }
                                    ?.let {
                                        gridState.firstVisibleItemScrollOffset.toFloat() / it
                                    } ?: 0f
                                val targetFraction = galleryScrollbarFraction(
                                    currentPosition = currentPosition,
                                    lastPosition = lastPosition,
                                    scrollOffsetFraction = withinRowFraction,
                                    itemsPerRow = columnCount,
                                )
                                val animatedFraction by animateFloatAsState(
                                    targetValue = targetFraction,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "galleryScrollbarPosition",
                                )
                                val fraction = scrollbarDragFraction ?: animatedFraction
                                val thumbOffset = 12.dp + (trackHeight - thumbHeight) * fraction
                                Box(
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .width(12.dp)
                                        .padding(vertical = 12.dp)
                                        .testTag("gallery-scrollbar-track")
                                        .hoverable(scrollbarInteractionSource)
                                        .pointerInput(
                                            totalItems,
                                            visibleRows,
                                            columnCount,
                                            state.loading,
                                            state.searching,
                                        ) {
                                            if (state.loading || state.searching) {
                                                return@pointerInput
                                            }
                                            fun fractionAt(y: Float): Float =
                                                (y / size.height).coerceIn(0f, 1f)

                                            try {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(
                                                        requireUnconsumed = false,
                                                        pass = PointerEventPass.Initial,
                                                    )
                                                    draggingScrollbar = true
                                                    scrollbarDragFraction =
                                                        fractionAt(down.position.y)
                                                    down.consume()
                                                    var pressed = true
                                                    while (pressed) {
                                                        val event = awaitPointerEvent(
                                                            PointerEventPass.Initial,
                                                        )
                                                        val change = event.changes.firstOrNull {
                                                            it.id == down.id
                                                        } ?: break
                                                        scrollbarDragFraction =
                                                            fractionAt(change.position.y)
                                                        change.consume()
                                                        pressed = change.pressed
                                                    }
                                                    scrollbarDragFraction?.let { dragFraction ->
                                                        val target = galleryScrollbarPosition(
                                                            dragFraction,
                                                            totalItems,
                                                            visibleRows,
                                                            columnCount,
                                                            visibleRows,
                                                        )
                                                        pendingJumpOffset = target
                                                        jumpHighlightRevision++
                                                        stateHolder.jumpTo(target + 1)
                                                    }
                                                    draggingScrollbar = false
                                                    scrollbarDragFraction = null
                                                }
                                            } finally {
                                                draggingScrollbar = false
                                                scrollbarDragFraction = null
                                            }
                                        },
                                )
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .offset(y = thumbOffset)
                                        .width(4.dp)
                                        .height(thumbHeight)
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(
                                                alpha = 0.72f * scrollbarAlpha,
                                            ),
                                            CircleShape,
                                        ),
                                )
                                if (draggingScrollbar || hoveringScrollbar) {
                                    val shownFraction =
                                        scrollbarDragFraction ?: fraction
                                    val targetPosition =
                                        galleryScrollbarPosition(
                                            shownFraction,
                                            totalItems,
                                            visibleRows,
                                            columnCount,
                                            visibleRows,
                                        ) + 1L
                                    Surface(
                                        modifier = Modifier
                                            .zIndex(2f)
                                            .align(Alignment.TopEnd)
                                            .offset(
                                                x = (-20).dp,
                                                y = thumbOffset + thumbHeight / 2 - 20.dp,
                                            )
                                            .testTag("gallery-scrollbar-position"),
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        tonalElevation = 3.dp,
                                    ) {
                                        Text(
                                            strings.scrollbarPosition(
                                                targetPosition.coerceAtMost(
                                                    state.totalCount ?: targetPosition,
                                                ),
                                                totalItems,
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 8.dp,
                                            ),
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
    GalleryFilterSheet(
        sheet = filterSheet,
        sheetState = filterSheetState,
        state = state,
        stateHolder = stateHolder,
        strings = strings,
        savedSearches = savedSearches,
        onSaveSearch = onSaveSearch,
        onDeleteSavedSearch = onDeleteSavedSearch,
        includedTagPrefixes = includedTagPrefixes,
        hiddenTagPrefixes = hiddenTagPrefixes,
        tagColorRules = tagColorRules,
    )
    GallerySavedSearchDialogs(
        sheet = filterSheet,
        state = state,
        strings = strings,
        onSaveSearch = onSaveSearch,
    )
    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text(strings.jumpTitle) },
            text = {
                Column {
                    TextField(
                        value = positionDraft,
                        onValueChange = {
                            positionDraft = it.filter { char -> char in '0'..'9' }
                            positionError = false
                        },
                        label = { Text(strings.positionInput) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        isError = positionError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.focusRequester(jumpFocusRequester),
                    )
                    if (positionError) {
                        Text(
                            strings.invalidPosition,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        val position = positionDraft.toLongOrNull()
                        val total = state.totalCount
                        if (
                            position == null ||
                            position < 1 ||
                            (total != null && position > total)
                        ) {
                            positionError = true
                        } else {
                            pendingJumpOffset = position - 1
                            jumpHighlightRevision++
                            jumpProgressVisible = true
                            showJumpDialog = false
                            stateHolder.jumpTo(position)
                        }
                    },
                    enabled = !state.loading && !state.searching,
                ) { Text(strings.jump) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showJumpDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun GalleryLoadingScreen(
    vaultName: String? = null,
    strings: GalleryStrings = EnglishGalleryStrings,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(vaultName ?: strings.title) }) },
    ) { insets ->
        Box(
            Modifier.fillMaxSize().padding(insets),
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator()
        }
    }
}

private const val PREFETCH_THRESHOLD = 4
private const val JUMP_HIGHLIGHT_MILLIS = 900L

/** An overflow-menu entry for a gallery app bar action that did not fit in the bar. */
@Composable
private fun GalleryAppBarMenuItem(
    text: String,
    icon: ImageVector,
    enabled: Boolean = true,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null) }
        } else {
            null
        },
        enabled = enabled,
        onClick = onClick,
        modifier = if (selected) Modifier.semantics { this.selected = true } else Modifier,
    )
}

/** The notes/media switch opened from the gallery app bar. */
@Composable
private fun GalleryContentMenu(
    expanded: Boolean,
    content: GalleryContent,
    strings: GalleryStrings,
    onDismissRequest: () -> Unit,
    onSelect: (GalleryContent) -> Unit,
) {
    KaedeMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        KaedeSelectableMenuItem(
            text = strings.notes,
            selected = content == GalleryContent.NOTES,
            index = 0,
            count = 2,
            leadingIcon = Icons.AutoMirrored.Filled.StickyNote2,
            onClick = { onSelect(GalleryContent.NOTES) },
        )
        KaedeSelectableMenuItem(
            text = strings.media,
            selected = content == GalleryContent.MEDIA,
            index = 1,
            count = 2,
            leadingIcon = Icons.Filled.Image,
            onClick = { onSelect(GalleryContent.MEDIA) },
        )
    }
}
