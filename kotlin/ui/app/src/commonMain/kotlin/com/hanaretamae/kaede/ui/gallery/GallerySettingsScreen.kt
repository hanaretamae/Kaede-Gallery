@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.material.icons.filled.Palette
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureCodec
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings
import com.hanaretamae.kaede.core.settings.GalleryNoteBlock
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import org.jetbrains.compose.resources.painterResource
import com.hanaretamae.kaede.ui.gallery.resources.Res
import com.hanaretamae.kaede.ui.gallery.resources.kaede_gallery_icon

internal enum class GallerySettingsPage {
    HOME,
    APPEARANCE,
    VAULT,
    LIST_DISPLAY,
    LICENSES,
    NOTE_STRUCTURE,
    TAG_SETTINGS,
    ABOUT,
    DATA,
    HELP,
    NOTE_EXAMPLE,
}

/** The page that back navigation returns to, or null for the settings home page. */
private val GallerySettingsPage.parent: GallerySettingsPage?
    get() = when (this) {
        GallerySettingsPage.HOME -> null
        GallerySettingsPage.LIST_DISPLAY -> GallerySettingsPage.APPEARANCE
        GallerySettingsPage.LICENSES -> GallerySettingsPage.ABOUT
        else -> GallerySettingsPage.HOME
    }

/** The home-page entry that contains this page; used to mark the selected row in two panes. */
private val GallerySettingsPage.topLevel: GallerySettingsPage
    get() {
        var page = this
        while (true) {
            val parent = page.parent
            if (parent == null || parent == GallerySettingsPage.HOME) return page
            page = parent
        }
    }

/** A settings destination: a page and, on the licenses page, the open license document. */
private data class SettingsRoute(
    val page: GallerySettingsPage,
    val license: GalleryLicenseDocument? = null,
) {
    fun title(strings: GallerySettingsStrings): String = license?.title ?: page.displayName(strings)
}

@Composable
private fun SettingsTopBar(
    title: String,
    scrolled: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    navigationIcon: @Composable () -> Unit,
) {
    val color = if (scrolled) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
    TopAppBar(
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = color,
            scrolledContainerColor = color,
        ),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
        navigationIcon = navigationIcon,
    )
}

/** Window widths at or above this use a list-detail settings layout (Material expanded width). */
internal val SettingsTwoPaneMinWidth = 840.dp
private val SettingsListPaneWidth = 360.dp

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun GallerySettingsScreen(
    stateHolder: SettingsStateHolder,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    strings: GallerySettingsStrings = EnglishGallerySettingsStrings,
    loadOnEnter: Boolean = true,
    disposeStateHolderOnExit: Boolean = true,
    onExternalLink: (String) -> Unit = {},
    loadLicenseText: (String) -> String? = { null },
    onImportSettings: (((String) -> Unit) -> Unit)? = null,
    onExportSettings: ((String) -> Unit)? = null,
    vaultName: String? = null,
    scanWarningCount: Int? = null,
    onRescan: (suspend () -> RepositoryResult<*>)? = null,
    onChangeVault: (() -> Unit)? = null,
    onForgetVault: (suspend () -> RepositoryResult<*>)? = null,
    openExampleOnStart: Boolean = false,
    exampleOnly: Boolean = false,
    backGestureProgress: Float = 0f,
    onBackHandlerChanged: (((() -> Unit)?) -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        GallerySettingsContent(
            stateHolder = stateHolder,
            onClose = onClose,
            strings = strings,
            loadOnEnter = loadOnEnter,
            disposeStateHolderOnExit = disposeStateHolderOnExit,
            onExternalLink = onExternalLink,
            loadLicenseText = loadLicenseText,
            onImportSettings = onImportSettings,
            onExportSettings = onExportSettings,
            vaultName = vaultName,
            scanWarningCount = scanWarningCount,
            onRescan = onRescan,
            onChangeVault = onChangeVault,
            onForgetVault = onForgetVault,
            openExampleOnStart = openExampleOnStart,
            exampleOnly = exampleOnly,
            backGestureProgress = backGestureProgress,
            onBackHandlerChanged = onBackHandlerChanged,
            twoPane = !exampleOnly && maxWidth >= SettingsTwoPaneMinWidth,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun GallerySettingsContent(
    stateHolder: SettingsStateHolder,
    onClose: () -> Unit,
    strings: GallerySettingsStrings,
    loadOnEnter: Boolean,
    disposeStateHolderOnExit: Boolean,
    onExternalLink: (String) -> Unit,
    loadLicenseText: (String) -> String?,
    onImportSettings: (((String) -> Unit) -> Unit)?,
    onExportSettings: ((String) -> Unit)?,
    vaultName: String?,
    scanWarningCount: Int?,
    onRescan: (suspend () -> RepositoryResult<*>)?,
    onChangeVault: (() -> Unit)?,
    onForgetVault: (suspend () -> RepositoryResult<*>)?,
    openExampleOnStart: Boolean,
    exampleOnly: Boolean,
    backGestureProgress: Float,
    onBackHandlerChanged: (((() -> Unit)?) -> Unit)?,
    twoPane: Boolean,
) {
    val state by stateHolder.state.collectAsState()
    val scope = rememberCoroutineScope()
    var activePage by remember(stateHolder, openExampleOnStart) {
        mutableStateOf(
            if (openExampleOnStart) GallerySettingsPage.NOTE_EXAMPLE else GallerySettingsPage.HOME,
        )
    }
    // In two panes the home list is always visible, so the detail pane shows the first page
    // instead of an empty pane, and back from a top-level page leaves settings.
    val detailPage = if (twoPane && activePage == GallerySettingsPage.HOME) {
        GallerySettingsPage.APPEARANCE
    } else {
        activePage
    }
    var selectedLicense by remember(stateHolder) { mutableStateOf<GalleryLicenseDocument?>(null) }
    val latestDetailPage = rememberUpdatedState(detailPage)
    val latestSelectedLicense = rememberUpdatedState(selectedLicense)
    val latestTwoPane = rememberUpdatedState(twoPane)
    val settingsBackHandler = remember {
        {
            if (latestSelectedLicense.value != null) {
                selectedLicense = null
            } else {
                val parent = latestDetailPage.value.parent
                if (parent != null && !(latestTwoPane.value && parent == GallerySettingsPage.HOME)) {
                    activePage = parent
                }
            }
        }
    }
    val detailParent = detailPage.parent
    val canHandleSettingsBack = selectedLicense != null ||
        (
            !exampleOnly && detailParent != null &&
                !(twoPane && detailParent == GallerySettingsPage.HOME)
            )
    SideEffect {
        onBackHandlerChanged?.invoke(settingsBackHandler.takeIf { canHandleSettingsBack })
    }
    var confirmForgetVault by remember { mutableStateOf(false) }
    var showScanWarningDetails by remember { mutableStateOf(false) }
    var rescanInProgress by remember(stateHolder) { mutableStateOf(false) }
    val tagSettingsEdits = remember(stateHolder) { TagSettingsEdits() }
    val noteStructureEdits = remember(stateHolder) { NoteStructureEdits() }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmPageReset by remember { mutableStateOf<GallerySettingsPage?>(null) }
    if (loadOnEnter) {
        LaunchedEffect(stateHolder) { stateHolder.load() }
    }
    if (disposeStateHolderOnExit) {
        DisposableEffect(stateHolder) {
            onDispose(stateHolder::dispose)
        }
    }

    var pageCanScrollBackward by remember { mutableStateOf(false) }
    val settingsScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val route = SettingsRoute(
        detailPage,
        selectedLicense?.takeIf { detailPage == GallerySettingsPage.LICENSES },
    )
    val latestRoute = rememberUpdatedState(route)
    val backRoute = when {
        route.license != null -> SettingsRoute(GallerySettingsPage.LICENSES)
        canHandleSettingsBack -> detailParent?.let(::SettingsRoute)
        else -> null
    }
    val pages = rememberPredictiveBackTransition(
        current = route,
        backTarget = backRoute,
        progress = backGestureProgress,
        label = "settings-page",
    )
    val navigateTo: (GallerySettingsPage) -> Unit = { page ->
        if (page == GallerySettingsPage.LICENSES) selectedLicense = null
        activePage = page
    }
    // Only the home list marks a selected row, and only while both panes are visible.
    val selectedHomeEntry = if (twoPane) detailPage.topLevel else null
    val pageBody: @Composable ColumnScope.(GallerySettingsPage, GalleryLicenseDocument?) -> Unit =
        { page, openLicense ->
            if (state.loading && state.settings == null) {
                LoadingIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(strings.loading, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            state.error?.let { error ->
                Text(strings.error(error), color = MaterialTheme.colorScheme.error)
                if (state.settings == null) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = stateHolder::load) { Text(strings.retry) }
                } else if (state.hasUnsavedChanges) {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = stateHolder::retrySave,
                        enabled = !state.saving,
                    ) { Text(strings.retry) }
                }
            }
            state.settings?.let { settings ->
                val hasVaultSettings = vaultName != null || scanWarningCount != null ||
                    onChangeVault != null || onRescan != null || onForgetVault != null
                if (page == GallerySettingsPage.HOME) {
                SettingsHeading(strings.general)
                SettingsNavigationGroup(
                    entries = listOfNotNull(
                        SettingsNavigationEntry(
                            strings.appearance,
                            Icons.Filled.Palette,
                            GallerySettingsPage.APPEARANCE,
                        ),
                        SettingsNavigationEntry(
                            strings.vault,
                            Icons.Filled.Folder,
                            GallerySettingsPage.VAULT,
                        ).takeIf { hasVaultSettings },
                    ),
                    selectedPage = selectedHomeEntry,
                    onNavigate = navigateTo,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )

                SettingsHeading(strings.notes)
                SettingsNavigationGroup(
                    entries = listOf(
                        SettingsNavigationEntry(
                            strings.noteStructure,
                            Icons.Filled.AccountTree,
                            GallerySettingsPage.NOTE_STRUCTURE,
                        ),
                        SettingsNavigationEntry(
                            strings.tagSettings,
                            Icons.AutoMirrored.Filled.Label,
                            GallerySettingsPage.TAG_SETTINGS,
                        ),
                        SettingsNavigationEntry(
                            strings.exampleNote,
                            Icons.Filled.Description,
                            GallerySettingsPage.NOTE_EXAMPLE,
                        ),
                    ),
                    selectedPage = selectedHomeEntry,
                    onNavigate = navigateTo,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )

                SettingsHeading(strings.about)
                SettingsNavigationGroup(
                    entries = listOf(
                        SettingsNavigationEntry(
                            strings.about,
                            Icons.Filled.Info,
                            GallerySettingsPage.ABOUT,
                        ),
                        SettingsNavigationEntry(
                            strings.importExportReset,
                            Icons.Filled.SettingsBackupRestore,
                            GallerySettingsPage.DATA,
                        ),
                        SettingsNavigationEntry(
                            strings.helpAndUse,
                            Icons.AutoMirrored.Filled.Help,
                            GallerySettingsPage.HELP,
                        ),
                    ),
                    selectedPage = selectedHomeEntry,
                    onNavigate = navigateTo,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                }

                if (page == GallerySettingsPage.APPEARANCE) {
                AppearanceSettingsList(settings, stateHolder, strings)
                SettingsNavigationGroup(
                    entries = listOf(
                        SettingsNavigationEntry(
                            strings.listDisplay,
                            Icons.AutoMirrored.Filled.ViewList,
                            GallerySettingsPage.LIST_DISPLAY,
                        ),
                    ),
                    selectedPage = null,
                    onNavigate = navigateTo,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                }

                if (page == GallerySettingsPage.VAULT && hasVaultSettings) {
                    val vaultRows = listOfNotNull(
                        (vaultName != null || onChangeVault != null).takeIf { it },
                        (scanWarningCount != null || onRescan != null).takeIf { it },
                        (onForgetVault != null).takeIf { it },
                    ).size
                    var vaultIndex = 0
                    SettingsGroup {
                        if (vaultName != null || onChangeVault != null) {
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(vaultIndex++, vaultRows),
                                colors = settingsItemColors(),
                                leadingContent = { Icon(Icons.Filled.Folder, null) },
                                supportingContent = vaultName?.let { name -> { Text(name) } },
                                trailingContent = onChangeVault?.let { change ->
                                    {
                                        KaedeIconButton(
                                            label = strings.changeVault,
                                            onClick = change,
                                            enabled = !state.saving && !rescanInProgress,
                                        ) { Icon(Icons.Filled.FolderOpen, strings.changeVault) }
                                    }
                                },
                            ) { Text(strings.selectedVault) }
                        }
                        if (scanWarningCount != null || onRescan != null) {
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(vaultIndex++, vaultRows),
                                colors = settingsItemColors(),
                                leadingContent = {
                                    Icon(Icons.Filled.Info, null)
                                },
                                supportingContent = scanWarningCount?.let { count ->
                                    { Text(strings.scanWarningsSummary(count)) }
                                },
                                trailingContent = {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (scanWarningCount != null) {
                                            KaedeIconButton(
                                                label = strings.scanWarningDetails,
                                                onClick = { showScanWarningDetails = true },
                                            ) { Icon(Icons.Filled.Info, strings.scanWarningDetails) }
                                        }
                                        onRescan?.let { rescan ->
                                            if (rescanInProgress) {
                                                LoadingIndicator(Modifier.size(40.dp))
                                            } else {
                                                KaedeIconButton(
                                                    label = strings.rescan,
                                                    onClick = {
                                                        rescanInProgress = true
                                                        scope.launch {
                                                            try {
                                                                when (val result = rescan()) {
                                                                    is RepositoryResult.Failure ->
                                                                        stateHolder.reportError(result.error)
                                                                    is RepositoryResult.Success<*> -> Unit
                                                                }
                                                            } finally {
                                                                rescanInProgress = false
                                                            }
                                                        }
                                                    },
                                                    enabled = !state.saving,
                                                ) { Icon(Icons.Filled.Refresh, strings.rescan) }
                                            }
                                        }
                                    }
                                },
                            ) { Text(strings.scanWarningsTitle) }
                        }
                        if (onForgetVault != null) {
                            SegmentedListItem(
                                onClick = { confirmForgetVault = true },
                                enabled = !state.saving && !rescanInProgress,
                                shapes = ListItemDefaults.segmentedShapes(vaultIndex++, vaultRows),
                                colors = settingsItemColors(),
                                leadingContent = {
                                    Icon(Icons.Filled.LinkOff, null, tint = MaterialTheme.colorScheme.error)
                                },
                            ) { Text(strings.forgetVault, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }

                if (page == GallerySettingsPage.LIST_DISPLAY) {
                    val pageSizeValid = { value: Int ->
                        value in GallerySettings.MIN_PAGE_SIZE..GallerySettings.MAX_PAGE_SIZE
                    }
                    val fixedColumnsValid = { value: Int ->
                        value == 0 ||
                            value in GallerySettings.MIN_FIXED_COLUMN_COUNT..GallerySettings.MAX_FIXED_COLUMN_COUNT
                    }
                    SettingsPanel(strings.listDisplay) {
                    SettingsGroup {
                        SettingsNumberItem(
                            label = strings.pageSize,
                            value = settings.pageSize,
                            isValid = pageSizeValid,
                            onSave = stateHolder::setPageSize,
                            saveScope = scope,
                            enabled = !state.saving,
                            index = 0,
                            count = 5,
                        )
                        SettingsNumberItem(
                            label = strings.fixedColumns,
                            value = settings.fixedColumnCount,
                            isValid = fixedColumnsValid,
                            onSave = stateHolder::setFixedColumnCount,
                            saveScope = scope,
                            enabled = !state.saving,
                            index = 1,
                            count = 5,
                        )
                        listOf(
                            Triple(strings.showLoadedRange, settings.showLoadedRange, stateHolder::setShowLoadedRange),
                            Triple(strings.showTilePosition, settings.showTilePosition, stateHolder::setShowTilePosition),
                            Triple(strings.showCounts, settings.showCounts, stateHolder::setShowCounts),
                        ).forEachIndexed { offset, (label, checked, onChange) ->
                            SegmentedSettingsSwitch(
                                label = label,
                                checked = checked,
                                onCheckedChange = onChange,
                                index = offset + 2,
                                count = 5,
                            )
                        }
                    }
                    }
                }

                if (page == GallerySettingsPage.TAG_SETTINGS || page == GallerySettingsPage.NOTE_STRUCTURE) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
                    ) {
                if (page == GallerySettingsPage.TAG_SETTINGS) {
                    TagSettingsPage(
                        settings = settings,
                        saving = state.saving,
                        stateHolder = stateHolder,
                        strings = strings,
                        scope = scope,
                        edits = tagSettingsEdits,
                        onReset = { confirmPageReset = GallerySettingsPage.TAG_SETTINGS },
                    )
                }

                }

                if (page == GallerySettingsPage.NOTE_STRUCTURE) {
                    NoteStructurePage(
                        settings = settings,
                        saving = state.saving,
                        stateHolder = stateHolder,
                        strings = strings,
                        scope = scope,
                        edits = noteStructureEdits,
                        onReset = { confirmPageReset = GallerySettingsPage.NOTE_STRUCTURE },
                    )
                }
                }

                state.settings?.takeIf { page == GallerySettingsPage.NOTE_EXAMPLE }?.let { settings ->
                    val exampleStructure = remember(
                        settings.flutterTagSettingsJson,
                        settings.galleryTagPrefixes,
                    ) {
                        try {
                            GalleryNoteStructureCodec.decodeSettings(
                                settings.flutterTagSettingsJson,
                                settings.galleryTagPrefixes,
                            )
                        } catch (_: IllegalArgumentException) {
                            GalleryNoteStructureSettings(
                                galleryTagPrefixes = settings.galleryTagPrefixes,
                            )
                        }
                    }
                    GalleryExampleNotePage(
                        structure = exampleStructure,
                        strings = strings,
                    )
                }

                if (page == GallerySettingsPage.DATA) {
                    val dataRows = listOfNotNull(onImportSettings, onExportSettings).size + 1
                    var dataIndex = 0
                    SettingsGroup {
                        onImportSettings?.let { import ->
                            SettingsActionItem(
                                label = strings.importSettings,
                                icon = Icons.Filled.FileDownload,
                                index = dataIndex++,
                                count = dataRows,
                                enabled = !state.saving,
                            ) { import(stateHolder::importSerialized) }
                        }
                        onExportSettings?.let { export ->
                            SettingsActionItem(
                                label = strings.exportSettings,
                                icon = Icons.Filled.FileUpload,
                                index = dataIndex++,
                                count = dataRows,
                                enabled = !state.saving,
                            ) { stateHolder.exportSerialized()?.let(export) }
                        }
                        SettingsActionItem(
                            label = strings.reset,
                            icon = Icons.Filled.RestartAlt,
                            index = dataIndex++,
                            count = dataRows,
                            enabled = !state.saving,
                            destructive = true,
                        ) { confirmReset = true }
                    }
                    if (state.saving) {
                        LoadingIndicator(
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                .padding(top = SettingsGroupSpacing),
                        )
                    }
                }

                if (page == GallerySettingsPage.ABOUT) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ) {
                        Column(
                            Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier.size(136.dp).testTag("AboutLogoFrame"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painterResource(Res.drawable.kaede_gallery_icon),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize().padding(8.dp)
                                        .testTag("AboutLogo"),
                                )
                            }
                            Text("Kaede Gallery", style = MaterialTheme.typography.headlineLarge)
                            Surface(
                                modifier = Modifier.testTag("AboutVersionBadge"),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryFixed,
                                contentColor = MaterialTheme.colorScheme.onPrimaryFixed,
                            ) {
                                Text(
                                    GalleryAppVersion,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            Text(
                                strings.aboutDescription,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(SettingsGroupSpacing))
                    SettingsGroup {
                        SettingsActionItem(
                            label = strings.repository,
                            icon = Icons.Filled.Public,
                            index = 0,
                            count = 3,
                            trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        ) { onExternalLink("https://github.com/hanaretamae/Kaede-Gallery") }
                        SettingsActionItem(
                            label = strings.license,
                            icon = Icons.Filled.Gavel,
                            index = 1,
                            count = 3,
                            trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        ) {
                            onExternalLink(
                                "https://github.com/hanaretamae/Kaede-Gallery/blob/main/LICENSE",
                            )
                        }
                        SettingsActionItem(
                            label = strings.openSourceLicenses,
                            icon = Icons.AutoMirrored.Filled.LibraryBooks,
                            index = 2,
                            count = 3,
                            trailingIcon = Icons.Filled.ChevronRight,
                        ) {
                            selectedLicense = null
                            activePage = GallerySettingsPage.LICENSES
                        }
                    }
                }

                if (page == GallerySettingsPage.LICENSES) {
                    openLicense?.let { license ->
                        val licenseText = remember(license.assetPath, loadLicenseText) {
                            loadLicenseText(license.assetPath)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceBright,
                        ) {
                            if (licenseText == null) {
                                Text(strings.licenseTextUnavailable, Modifier.padding(16.dp))
                            } else {
                                val lines = remember(licenseText) { licenseText.lineSequence().toList() }
                                SelectionContainer {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxWidth().heightIn(
                                            min = 240.dp,
                                            max = 560.dp,
                                        ).padding(16.dp),
                                    ) {
                                        items(lines) { line ->
                                            Text(
                                                text = line.ifEmpty { " " },
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } ?: run {
                        Text(
                            strings.licenseOfflineDescription,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        val licenses = galleryLicenseDocuments(strings)
                        SettingsGroup {
                            licenses.forEachIndexed { index, license ->
                                SettingsActionItem(
                                    label = license.title,
                                    icon = Icons.Filled.Description,
                                    index = index,
                                    count = licenses.size,
                                    trailingIcon = Icons.Filled.ChevronRight,
                                ) { selectedLicense = license }
                            }
                        }
                    }
                }

                if (page == GallerySettingsPage.HELP) {
                    galleryHelpSections(strings).forEach { section ->
                        SettingsHeading(section.heading)
                        SettingsGroup {
                            section.entries.forEachIndexed { index, entry ->
                                SegmentedListItem(
                                    shapes = ListItemDefaults.segmentedShapes(index, section.entries.size),
                                    colors = settingsItemColors(),
                                    leadingContent = {
                                        Icon(entry.icon, null)
                                    },
                                    supportingContent = { Text(entry.body) },
                                ) { Text(entry.title) }
                            }
                        }
                    }
                }
            }
    }

    val navigationIcon: @Composable () -> Unit = {
        KaedeIconButton(
            label = strings.close,
            onClick = {
                when {
                    selectedLicense != null -> selectedLicense = null
                    exampleOnly -> onClose()
                    canHandleSettingsBack -> settingsBackHandler()
                    else -> onClose()
                }
            },
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.close)
        }
    }
    val pageTransition: AnimatedContentTransitionScope<SettingsRoute>.() -> ContentTransform = {
        if (pages.preview.active) {
            predictiveBackContentTransform()
        } else {
            (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 12 }) togetherWith
                (fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { -it / 12 })
        }
    }
    if (twoPane) {
        Scaffold(
            modifier = Modifier.fillMaxSize()
                .nestedScroll(settingsScrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                SettingsTopBar(
                    title = strings.title,
                    scrolled = pageCanScrollBackward,
                    scrollBehavior = settingsScrollBehavior,
                    navigationIcon = navigationIcon,
                )
            },
        ) { insets ->
            Row(Modifier.fillMaxSize().padding(insets)) {
                SettingsPageColumn(
                    scrollState = rememberScrollState(),
                    modifier = Modifier.width(SettingsListPaneWidth).fillMaxHeight()
                        .testTag("SettingsListPane"),
                ) { pageBody(GallerySettingsPage.HOME, null) }
                pages.transition.AnimatedContent(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = pageTransition,
                ) { route ->
                    val pageScrollState = rememberScrollState()
                    LaunchedEffect(route, pageScrollState) {
                        snapshotFlow {
                            route == latestRoute.value && pageScrollState.canScrollBackward
                        }.collect { pageCanScrollBackward = it }
                    }
                    SettingsPageColumn(
                        scrollState = pageScrollState,
                        modifier = Modifier.fillMaxSize().then(predictiveBackExit(pages.preview))
                            .testTag("SettingsDetailPane"),
                    ) {
                        Text(
                            route.title(strings),
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.semantics { heading() }
                                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                        )
                        pageBody(route.page, route.license)
                    }
                }
            }
        }
    } else {
        // Each page carries its own top bar so a predictive back gesture previews the whole
        // screen with the previous page behind it.
        pages.transition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = pageTransition,
        ) { route ->
            val pageScrollState = rememberScrollState()
            val pageScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
            Scaffold(
                modifier = Modifier.fillMaxSize().then(predictiveBackExit(pages.preview))
                    .nestedScroll(pageScrollBehavior.nestedScrollConnection),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    SettingsTopBar(
                        title = route.title(strings),
                        scrolled = pageScrollState.canScrollBackward,
                        scrollBehavior = pageScrollBehavior,
                        navigationIcon = navigationIcon,
                    )
                },
            ) { insets ->
                SettingsPageColumn(
                    scrollState = pageScrollState,
                    modifier = Modifier.fillMaxSize().padding(insets),
                ) { pageBody(route.page, route.license) }
            }
        }
    }

    if (showScanWarningDetails) {
        AlertDialog(
            onDismissRequest = { showScanWarningDetails = false },
            title = { Text(strings.scanWarningDetails) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val warningCount = scanWarningCount ?: 0
                    Text(
                        if (warningCount == 0) {
                            strings.scanWarningNone
                        } else {
                            strings.scanWarningExplanation(warningCount)
                        },
                    )
                    Text(strings.scanWarningCauses)
                    Text(strings.scanWarningEligibility)
                    Text(strings.scanWarningPrivacy)
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showScanWarningDetails = false }) {
                    Text(strings.close)
                }
            },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(strings.resetTitle) },
            text = { Text(strings.resetMessage) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        confirmReset = false
                        stateHolder.reset()
                    },
                    enabled = !state.saving,
                ) { Text(strings.restoreDefaults) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmReset = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
    confirmPageReset?.let { pageToReset ->
        val message = when (pageToReset) {
            GallerySettingsPage.TAG_SETTINGS -> strings.resetTagSettingsMessage
            GallerySettingsPage.NOTE_STRUCTURE -> strings.resetNoteStructureMessage
            else -> strings.resetMessage
        }
        AlertDialog(
            onDismissRequest = { confirmPageReset = null },
            title = { Text(strings.resetTitle) },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        confirmPageReset = null
                        when (pageToReset) {
                            GallerySettingsPage.TAG_SETTINGS -> {
                                tagSettingsEdits.discard()
                                val japaneseDefaults =
                                    state.settings?.appearance?.language
                                        ?.resolve(platformSystemLanguagePreference()) ==
                                        LanguagePreference.JAPANESE
                                scope.launch {
                                    stateHolder.resetTagSettings(japaneseDefaults)
                                }
                            }
                            GallerySettingsPage.NOTE_STRUCTURE -> {
                                noteStructureEdits.discard()
                                scope.launch {
                                    stateHolder.resetNoteStructureSettings()
                                }
                            }
                            else -> Unit
                        }
                    },
                    enabled = !state.saving,
                ) { Text(strings.restoreDefaults) }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { confirmPageReset = null },
                ) { Text(strings.cancel) }
            },
        )
    }
    if (confirmForgetVault) {
        AlertDialog(
            onDismissRequest = { confirmForgetVault = false },
            title = { Text(strings.forgetVaultTitle) },
            text = { Text(strings.forgetVaultMessage) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        confirmForgetVault = false
                        val forgetVault = onForgetVault ?: return@TextButton
                        scope.launch {
                            when (val result = forgetVault()) {
                                is RepositoryResult.Failure ->
                                    stateHolder.reportError(result.error)
                                is RepositoryResult.Success<*> -> onClose()
                            }
                        }
                    },
                ) { Text(strings.forgetVaultConfirm) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmForgetVault = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

internal fun GalleryNoteBlock.displayName(strings: GallerySettingsStrings): String =
    when (this) {
        GalleryNoteBlock.AUTHOR -> strings.authorBlock
        GalleryNoteBlock.MEDIA -> strings.mediaBlock
        GalleryNoteBlock.POST_TEXT -> strings.postTextBlock
        GalleryNoteBlock.POST_TEXT_END -> strings.postTextEndBlock
        GalleryNoteBlock.RELATED -> strings.relatedBlock
        GalleryNoteBlock.MEMO -> strings.memoBlock
    }

private fun GallerySettingsPage.displayName(strings: GallerySettingsStrings): String =
    when (this) {
        GallerySettingsPage.HOME -> strings.title
        GallerySettingsPage.APPEARANCE -> strings.appearance
        GallerySettingsPage.VAULT -> strings.vault
        GallerySettingsPage.LIST_DISPLAY -> strings.listDisplay
        GallerySettingsPage.LICENSES -> strings.openSourceLicenses
        GallerySettingsPage.NOTE_STRUCTURE -> strings.noteStructure
        GallerySettingsPage.TAG_SETTINGS -> strings.tagSettings
        GallerySettingsPage.ABOUT -> strings.about
        GallerySettingsPage.DATA -> strings.importExportReset
        GallerySettingsPage.HELP -> strings.helpAndUse
        GallerySettingsPage.NOTE_EXAMPLE -> strings.exampleNote
    }

internal fun noteBlockIcon(block: GalleryNoteBlock) = when (block) {
    GalleryNoteBlock.AUTHOR -> Icons.Filled.Person
    GalleryNoteBlock.MEDIA -> Icons.Filled.Image
    GalleryNoteBlock.POST_TEXT -> Icons.Filled.Description
    GalleryNoteBlock.POST_TEXT_END -> Icons.Filled.SwapVert
    GalleryNoteBlock.MEMO -> Icons.AutoMirrored.Filled.LibraryBooks
    GalleryNoteBlock.RELATED -> Icons.Filled.Link
}
