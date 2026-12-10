@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonDefaults
import android.content.Intent
import android.content.Context
import android.content.ContextWrapper
import android.provider.DocumentsContract
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.GalleryScanSummary
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.rust.AndroidSafVaultScanner
import com.hanaretamae.kaede.core.rust.RustGallerySessionRepository
import com.hanaretamae.kaede.core.rust.RustVaultSelectionRepository
import com.hanaretamae.kaede.core.settings.AndroidSettingsRepository
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.GalleryTagCategoryCodec
import com.hanaretamae.kaede.core.settings.GalleryTagPrefixesCodec
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.ThemePreference
import com.hanaretamae.kaede.ui.gallery.GalleryViewerMediaState
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryApp
import com.hanaretamae.kaede.ui.gallery.GallerySettingsScreen
import com.hanaretamae.kaede.ui.gallery.EnglishGallerySettingsStrings
import com.hanaretamae.kaede.ui.gallery.JapaneseGallerySettingsStrings
import com.hanaretamae.kaede.ui.gallery.galleryPlatformStrings
import com.hanaretamae.kaede.ui.gallery.androidDynamicColorScheme
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

class MainActivity : ComponentActivity() {
    @Volatile
    private var startupReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        holdFirstFrameUntilReady()
        setContent { AndroidGalleryRoot(onStartupReady = { startupReady = true }) }
    }

    /**
     * Keeps the launch window (system splash on Android 12+) until the saved Vault session and
     * settings are ready, so a restored Vault opens straight into the gallery. A short timeout
     * still reveals the restoring indicator when the first scan is slow.
     */
    private fun holdFirstFrameUntilReady() {
        val content = findViewById<android.view.View>(android.R.id.content)
        val startedAt = android.os.SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(
            object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val timedOut = android.os.SystemClock.uptimeMillis() - startedAt > STARTUP_HOLD_MILLIS
                    if (!startupReady && !timedOut) {
                        content.postDelayed({ content.invalidate() }, 16)
                        return false
                    }
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
    }

    private companion object {
        const val STARTUP_HOLD_MILLIS = 2_500L
    }
}

@Composable
private fun AndroidGalleryRoot(onStartupReady: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context.findActivity()
        ?: error("The Compose host must be an Activity.")
    val scope = rememberCoroutineScope()
    val scanner = remember(context) { AndroidSafVaultScanner(context) }
    val sessionRepository = remember { RustGallerySessionRepository() }
    val vaultRepository = remember { RustVaultSelectionRepository() }
    val settingsRepository: SettingsRepository = remember(context) {
        AndroidSettingsRepository(context)
    }
    val rootSettingsStateHolder = remember(settingsRepository, scope) {
        SettingsStateHolder(settingsRepository, scope)
    }
    val rootSettingsState by rootSettingsStateHolder.state.collectAsState()
    LaunchedEffect(rootSettingsStateHolder) { rootSettingsStateHolder.load() }
    DisposableEffect(rootSettingsStateHolder) {
        onDispose(rootSettingsStateHolder::dispose)
    }
    val privateDataDirectory = remember(context) {
        context.filesDir.resolve("kaede-gallery").absolutePath
    }
    var selectedVault by remember { mutableStateOf<String?>(null) }
    var session by remember { mutableStateOf<GallerySessionHandle?>(null) }
    var loading by remember { mutableStateOf(true) }
    var startupAppearance by remember { mutableStateOf(AppearanceSettings()) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingVaultUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSettingsImport by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var pendingSettingsExport by remember { mutableStateOf<String?>(null) }
    var pendingSettingsExportVault by remember { mutableStateOf<Uri?>(null) }
    var showWelcomeExample by remember { mutableStateOf(false) }
    var systemBackHandler by remember { mutableStateOf<(() -> Unit)?>(null) }
    var backGestureProgress by remember { mutableStateOf(0f) }
    val viewerFullscreen = remember { mutableStateOf(false) }
    val viewerWindowFullscreen = remember { mutableStateOf(false) }
    val viewerMediaOnly = remember { mutableStateOf(false) }

    fun updateViewerSystemBars() {
        val insetsController = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView,
        )
        if (viewerWindowFullscreen.value || viewerFullscreen.value || viewerMediaOnly.value) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val appearance = rootSettingsState.settings?.appearance ?: startupAppearance
    val platformStrings = galleryPlatformStrings(appearance.language)
    val useDarkSystemBars = when (appearance.theme) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    SideEffect {
        WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView,
        ).isAppearanceLightStatusBars = !useDarkSystemBars
    }

    PredictiveBackHandler(enabled = systemBackHandler != null) { progress ->
        try {
            progress.collect { event ->
                backGestureProgress = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) {
                    -event.progress
                } else {
                    event.progress
                }
            }
            systemBackHandler?.invoke()
        } finally {
            backGestureProgress = 0f
        }
    }

    val settingsImporter = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val accept = pendingSettingsImport
        pendingSettingsImport = null
        if (uri != null && accept != null) {
            scope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        activity.contentResolver.openInputStream(uri)?.use { input ->
                            val bytes = ByteArrayOutputStream().use { output ->
                                val buffer = ByteArray(1024)
                                var total = 0
                                while (true) {
                                    val count = input.read(
                                        buffer,
                                        0,
                                        minOf(buffer.size, 16 * 1024 + 1 - total),
                                    )
                                    if (count < 0) break
                                    if (count == 0) {
                                        throw IOException("Settings file could not be read.")
                                    }
                                    total += count
                                    if (total > 16 * 1024) {
                                        throw IOException("Settings file exceeds size limit.")
                                    }
                                    output.write(buffer, 0, count)
                                }
                                output.toByteArray()
                            }
                            Charsets.UTF_8.newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(bytes))
                                .toString()
                        } ?: throw IOException("Settings file could not be opened.")
                    }
                    accept(content)
                } catch (_: IOException) {
                    Toast.makeText(context, platformStrings.settingsFileUnreadable, Toast.LENGTH_LONG)
                        .show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, platformStrings.settingsFileUnreadable, Toast.LENGTH_LONG)
                        .show()
                }
            }
        }
    }

    val settingsExportFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folderUri ->
        if (folderUri != null) {
            val activeVaultUri = pendingSettingsExportVault
            val content = pendingSettingsExport
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val vaultTree = activeVaultUri
                            ?: throw IOException("No Vault is selected.")
                        val settingsContent = content
                            ?: throw IOException("Settings export is no longer available.")
                        val vaultRoot = DocumentsContract.buildDocumentUriUsingTree(
                            vaultTree,
                            DocumentsContract.getTreeDocumentId(vaultTree),
                        )
                        val folderRoot = DocumentsContract.buildDocumentUriUsingTree(
                            folderUri,
                            DocumentsContract.getTreeDocumentId(folderUri),
                        )
                        val sameVaultRoot = vaultRoot.authority == folderRoot.authority &&
                            DocumentsContract.getDocumentId(vaultRoot) ==
                            DocumentsContract.getDocumentId(folderRoot)
                        if (
                            sameVaultRoot ||
                            DocumentsContract.isChildDocument(
                                activity.contentResolver,
                                vaultRoot,
                                folderRoot,
                            )
                        ) {
                            throw IllegalArgumentException("Cannot export settings inside the Vault.")
                        }
                        val target = DocumentsContract.createDocument(
                            activity.contentResolver,
                            folderRoot,
                            "text/plain",
                            "kaede-gallery-settings.kgsettings",
                        ) ?: throw IOException("Settings file could not be created.")
                        activity.contentResolver.openOutputStream(target, "wt")?.use { output ->
                            output.write(settingsContent.toByteArray(Charsets.UTF_8))
                        } ?: throw IOException("Settings file could not be opened.")
                    }
                    pendingSettingsExport = null
                    pendingSettingsExportVault = null
                } catch (_: IllegalArgumentException) {
                    pendingSettingsExport = null
                    pendingSettingsExportVault = null
                    Toast.makeText(
                        context,
                        platformStrings.settingsExportInsideVault,
                        Toast.LENGTH_LONG,
                    ).show()
                } catch (_: IOException) {
                    pendingSettingsExport = null
                    pendingSettingsExportVault = null
                    Toast.makeText(context, platformStrings.settingsFileUnwritable, Toast.LENGTH_LONG)
                        .show()
                } catch (_: SecurityException) {
                    pendingSettingsExport = null
                    pendingSettingsExportVault = null
                    Toast.makeText(context, platformStrings.settingsFileUnwritable, Toast.LENGTH_LONG)
                        .show()
                }
            }
        } else {
            pendingSettingsExport = null
            pendingSettingsExportVault = null
        }
    }

    suspend fun openVault(
        uri: Uri,
        performScan: Boolean = true,
        allowReplacingSelection: Boolean = false,
    ) {
        val vaultUri = uri.toString()
        if (vaultUri == selectedVault && session != null) {
            loading = false
            return
        }
        loading = true
        error = null
        val previous = when (val selected = vaultRepository.loadSelected(privateDataDirectory)) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(selected.error)
                loading = false
                return
            }
            is RepositoryResult.Success -> selected.value
        }
        if (previous != null && previous != vaultUri && !allowReplacingSelection) {
            pendingVaultUri = uri
            loading = false
            return
        }
        val snapshot = if (performScan) {
            try {
                scanner.snapshot(uri)
            } catch (_: AndroidSafVaultScanner.SafAccessException) {
                if (previous != vaultUri) {
                    try {
                        activity.contentResolver.releasePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    } catch (_: SecurityException) {
                        error = platformStrings.folderUnreadableAndGrantKept
                        loading = false
                        return
                    }
                }
                error = platformStrings.folderUnreadable
                loading = false
                return
            } catch (_: SecurityException) {
                if (previous != vaultUri) {
                    try {
                        activity.contentResolver.releasePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    } catch (_: SecurityException) {
                        error = platformStrings.folderPermissionUnavailableAndGrantKept
                        loading = false
                        return
                    }
                }
                error = platformStrings.folderPermissionUnavailable
                loading = false
                return
            }
        } else {
            null
        }
        if (previous != null && previous != vaultUri) {
            session?.close()
            session = null
            try {
                scanner.clearMediaUriCache(Uri.parse(previous))
            } catch (_: AndroidSafVaultScanner.SafAccessException) {
                error = platformStrings.previousMediaIndexNotCleared
                loading = false
                return
            }
            when (
                val forgotten = vaultRepository.clearSelectedData(
                    privateDataDirectory,
                    previous,
                )
            ) {
                is RepositoryResult.Failure -> {
                    error = platformStrings.repositoryError(forgotten.error)
                    loading = false
                    return
                }
                is RepositoryResult.Success -> Unit
            }
            try {
                activity.contentResolver.releasePersistableUriPermission(
                    Uri.parse(previous),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
                error = platformStrings.previousFolderAccessNotReleased
                loading = false
                return
            }
        }
        val gallerySettings = when (val loaded = settingsRepository.load()) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(loaded.error)
                loading = false
                return
            }
            is RepositoryResult.Success -> loaded.value
        }
        startupAppearance = gallerySettings.appearance
        val galleryTagSettingsFile = File(privateDataDirectory, "gallery-tag-settings.json")
        if (
            gallerySettings.galleryTagPrefixes != GalleryTagPrefixesCodec.DEFAULT_PREFIXES ||
            gallerySettings.tagSettingsJson != null ||
            galleryTagSettingsFile.exists()
        ) {
            when (
                val written = persistRustTagSettings(
                    context,
                    privateDataDirectory,
                    gallerySettings.galleryTagPrefixes,
                    gallerySettings.tagSettingsJson,
                )
            ) {
                is RepositoryResult.Failure -> {
                    error = platformStrings.repositoryError(written.error)
                    loading = false
                    return
                }
                is RepositoryResult.Success -> Unit
            }
        }
        val opened = sessionRepository.openSaf(
            privateDataDirectory = privateDataDirectory,
            vaultUri = vaultUri,
            indexPath = "$privateDataDirectory/gallery.sqlite",
            thumbnailCachePath = "$privateDataDirectory/thumbnails",
            filePaths = snapshot?.filePaths.orEmpty(),
            batches = snapshot?.batches ?: emptyFlow(),
            performScan = performScan,
        )
        when (opened) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(opened.error)
                loading = false
            }
            is RepositoryResult.Success -> {
                when (val saved = vaultRepository.saveSelected(privateDataDirectory, vaultUri)) {
                    is RepositoryResult.Failure -> {
                        opened.value.close()
                        error = platformStrings.repositoryError(saved.error)
                        loading = false
                    }
                    is RepositoryResult.Success -> {
                        session?.close()
                        session = AndroidSessionHandle(opened.value, scanner, Uri.parse(vaultUri))
                        selectedVault = vaultUri
                        loading = false
                    }
                }
            }
        }
    }

    suspend fun cancelVaultSwitch(uri: Uri) {
        pendingVaultUri = null
        val selected = vaultRepository.loadSelected(privateDataDirectory)
        if (selected is RepositoryResult.Success && selected.value != uri.toString()) {
            try {
                activity.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
                Toast.makeText(
                    context,
                    platformStrings.temporaryFolderAccessNotReleased,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val vaultPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                activity.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                scope.launch {
                    val previous = vaultRepository.loadSelected(privateDataDirectory)
                    if (previous is RepositoryResult.Failure) {
                        error = platformStrings.repositoryError(previous.error)
                    } else {
                        val isSameVault =
                            (previous as RepositoryResult.Success).value == uri.toString()
                        val indexExists =
                            context.filesDir.resolve("kaede-gallery/gallery.sqlite").isFile
                        openVault(uri, performScan = !isSameVault || !indexExists)
                    }
                }
            } catch (_: SecurityException) {
                error = platformStrings.folderAccessNotRetained
            }
        }
    }

    LaunchedEffect(vaultRepository, privateDataDirectory) {
        when (val loaded = settingsRepository.load()) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(loaded.error)
                loading = false
                return@LaunchedEffect
            }
            is RepositoryResult.Success -> startupAppearance = loaded.value.appearance
        }
        when (val selected = vaultRepository.loadSelected(privateDataDirectory)) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(selected.error)
                loading = false
            }
            is RepositoryResult.Success -> {
                selectedVault = selected.value
                if (selected.value == null) {
                    loading = false
                } else if (!scanner.hasPersistedReadPermission(Uri.parse(selected.value))) {
                    error = platformStrings.folderPermissionUnavailable
                    loading = false
                } else {
                    val indexExists =
                        context.filesDir.resolve("kaede-gallery/gallery.sqlite").isFile
                    openVault(Uri.parse(selected.value), performScan = !indexExists)
                }
            }
        }
    }

    pendingVaultUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { scope.launch { cancelVaultSwitch(uri) } },
            title = { Text(platformStrings.replaceVaultTitle) },
            text = {
                Text(platformStrings.replaceVaultMessage)
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        pendingVaultUri = null
                        scope.launch {
                            openVault(uri, allowReplacingSelection = true)
                        }
                    },
                ) {
                    Text(platformStrings.replace)
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { scope.launch { cancelVaultSwitch(uri) } }) {
                    Text(platformStrings.cancel)
                }
            },
        )
    }

    DisposableEffect(session) {
        val activeSession = session
        onDispose { activeSession?.close() }
    }

    val activeSession = session
    val activeVault = selectedVault
    if ((loading && error == null) ||
        (rootSettingsState.loading && rootSettingsState.settings == null)
    ) {
        VaultRestoringScreen(startupAppearance)
    } else if (activeSession == null || activeVault == null) {
        SideEffect(onStartupReady)
        SideEffect {
            systemBackHandler = if (showWelcomeExample) {
                { showWelcomeExample = false }
            } else {
                null
            }
        }
        if (showWelcomeExample) {
            val appearance = rootSettingsState.settings?.appearance ?: startupAppearance
            val activeSettingsLanguage = (
                rootSettingsState.settings?.appearance?.language ?: LanguagePreference.SYSTEM
                )
                .resolve(platformSystemLanguagePreference())
            KaedeGalleryTheme(
                appearance = appearance,
                dynamicColorScheme = androidDynamicColorScheme(context, appearance.theme),
            ) {
                GallerySettingsScreen(
                    stateHolder = rootSettingsStateHolder,
                    onClose = { showWelcomeExample = false },
                    strings = if (activeSettingsLanguage == LanguagePreference.JAPANESE) {
                        JapaneseGallerySettingsStrings
                    } else {
                        EnglishGallerySettingsStrings
                    },
                    loadOnEnter = false,
                    disposeStateHolderOnExit = false,
                    openExampleOnStart = showWelcomeExample,
                    exampleOnly = showWelcomeExample,
                    loadLicenseText = { assetPath ->
                        try {
                            context.assets.open(assetPath).bufferedReader().use { it.readText() }
                        } catch (_: IOException) {
                            null
                        }
                    },
                )
            }
        } else {
            WelcomeScreen(
                loading = loading,
                error = error,
                appearance = rootSettingsState.settings?.appearance ?: startupAppearance,
                onChooseVault = { vaultPicker.launch(null) },
                onOpenExample = { showWelcomeExample = true },
            )
        }
    } else {
        val vaultUri = Uri.parse(activeVault)
        suspend fun launchMediaAction(
            media: GalleryViewerMediaState,
            reveal: Boolean = false,
            wallpaper: Boolean = false,
        ) {
            val relativePath = media.location ?: return
            try {
                val uri = scanner.resolveMedia(vaultUri, relativePath)
                val intent = createAndroidMediaIntent(
                    context = context,
                    uri = uri,
                    relativePath = relativePath,
                    reveal = reveal,
                    wallpaper = wallpaper,
                )
                if (reveal) {
                    // A folder view has no meaningful default app, so always offer the choice.
                    activity.startActivity(
                        Intent.createChooser(intent, platformStrings.showSelectedMedia),
                    )
                } else {
                    // Opening uses the default app when one is set; otherwise the system asks
                    // and can remember the choice.
                    activity.startActivity(intent)
                }
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(
                    context,
                    platformStrings.noAppForMediaAction,
                    Toast.LENGTH_LONG,
                ).show()
            } catch (_: IllegalArgumentException) {
                Toast.makeText(
                    context,
                    platformStrings.mediaActionUnsupported,
                    Toast.LENGTH_LONG,
                ).show()
            } catch (_: IOException) {
                Toast.makeText(
                    context,
                    platformStrings.mediaNotOpened,
                    Toast.LENGTH_LONG,
                ).show()
            } catch (_: SecurityException) {
                Toast.makeText(
                    context,
                    platformStrings.mediaNotOpened,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        KaedeGalleryApp(
            repository = activeSession.gallery,
            onReady = onStartupReady,
            settingsRepository = settingsRepository,
            settingsStateHolder = rootSettingsStateHolder,
            backGestureProgress = backGestureProgress,
            vaultName = DocumentsContract.getTreeDocumentId(vaultUri)
                .substringAfter(':', vaultUri.toString())
                .substringAfterLast('/'),
            scanWarningCount = activeSession.initialScan.warnings.coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt(),
            galleryThumbnail = { mediaId, isVideo, isVisible ->
                AndroidGalleryThumbnail(
                    scanner = scanner,
                    treeUri = vaultUri,
                    repository = activeSession.gallery,
                    mediaId = mediaId,
                    isVideo = isVideo,
                    isVisible = isVisible,
                )
            },
            mediaContent = { state ->
                AndroidMediaContent(
                    scanner = scanner,
                    treeUri = vaultUri,
                    path = state.location,
                    locationLoading = state.locationLoading,
                    isVideo = state.media.isVideo,
                    unavailableLabel = state.unavailableLabel,
                    fullscreen = state.fullscreen,
                    onToggleFullscreen = state.onToggleFullscreen,
                    playbackStrings = state.playbackStrings,
                    onPlaybackOverlayVisibilityChanged =
                        state.onPlaybackOverlayVisibilityChanged,
                    prefetchLocations = state.prefetchLocations,
                )
            },
            onViewerFullscreenChanged = { fullscreen ->
                viewerFullscreen.value = fullscreen
                updateViewerSystemBars()
            },
            viewerWindowFullscreen = viewerWindowFullscreen.value,
            onViewerWindowFullscreenChanged = { fullscreen ->
                viewerWindowFullscreen.value = fullscreen
                updateViewerSystemBars()
            },
            onViewerMediaOnlyChanged = { mediaOnly ->
                viewerMediaOnly.value = mediaOnly
                updateViewerSystemBars()
            },
            onOpenMedia = { media -> scope.launch { launchMediaAction(media) } },
            onRevealMedia = { media ->
                scope.launch { launchMediaAction(media, reveal = true) }
            },
            onSetWallpaperMedia = { media ->
                scope.launch { launchMediaAction(media, wallpaper = true) }
            },
            onOpenVaultNote = { notePath ->
                val uri = androidObsidianOpenUri(vaultUri, notePath)
                if (uri == null) {
                    Toast.makeText(
                        context,
                        platformStrings.noteNotOpened,
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(
                            context,
                            platformStrings.noAppForNote,
                            Toast.LENGTH_LONG,
                        ).show()
                    } catch (_: SecurityException) {
                        Toast.makeText(
                            context,
                            platformStrings.noteNotOpened,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            loadLicenseText = { assetPath ->
                try {
                    context.assets.open(assetPath).bufferedReader().use { it.readText() }
                } catch (_: IOException) {
                    null
                }
            },
            onExternalLink = { target ->
                val uri = Uri.parse(target)
                if (uri.scheme in setOf("http", "https", "obsidian")) {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(
                            context,
                            platformStrings.noAppForLink,
                            Toast.LENGTH_LONG,
                        ).show()
                    } catch (_: SecurityException) {
                        Toast.makeText(
                            context,
                            platformStrings.linkNotOpened,
                            Toast.LENGTH_LONG,
                        ).show()
                    }

                }
            },
            onImportSettings = { accept ->
                pendingSettingsImport = accept
                settingsImporter.launch(arrayOf("text/plain", "application/octet-stream"))
            },
            onExportSettings = { content ->
                pendingSettingsExport = content
                pendingSettingsExportVault = vaultUri
                settingsExportFolderPicker.launch(null)
            },
            onBackHandlerChanged = { systemBackHandler = it },
            dynamicColorSchemeProvider = { theme ->
                androidDynamicColorScheme(context, theme)
            },
            onRustTagSettingsChanged = { settings ->
                when (
                    val written = persistRustTagSettings(
                        context,
                        privateDataDirectory,
                        settings.galleryTagPrefixes,
                        settings.tagSettingsJson,
                    )
                ) {
                    is RepositoryResult.Failure -> written
                    is RepositoryResult.Success -> rescanSafVault(scanner, activeSession, vaultUri)
                }
            },
            onRescan = {
                val startedAt = SystemClock.elapsedRealtime()
                try {
                    rescanSafVault(scanner, activeSession, vaultUri)
                } finally {
                    Log.d(
                        "KaedeGallerySAF",
                        "SAF rescan completed: " +
                            "durationMs=${SystemClock.elapsedRealtime() - startedAt}",
                    )
                }
            },
            onChangeVault = { vaultPicker.launch(null) },
            onForgetVault = {
                val selectedUri = activeVault
                session?.close()
                session = null
                when (
                    val forgotten = vaultRepository.clearSelectedData(
                        privateDataDirectory,
                        selectedUri,
                    )
                ) {
                    is RepositoryResult.Failure -> {
                        openVault(
                            vaultUri,
                            performScan = !context.filesDir
                                .resolve("kaede-gallery/gallery.sqlite").isFile,
                        )
                        RepositoryResult.Failure(forgotten.error)
                    }
                    is RepositoryResult.Success -> {
                        var cleanupError: String? = null
                        try {
                            scanner.clearMediaUriCache(vaultUri)
                        } catch (_: AndroidSafVaultScanner.SafAccessException) {
                            cleanupError = platformStrings.localMediaIndexNotCleared
                        }
                        try {
                            activity.contentResolver.releasePersistableUriPermission(
                                vaultUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        } catch (_: SecurityException) {
                            cleanupError = platformStrings.folderAccessNotReleased
                        }
                        selectedVault = null
                        error = cleanupError
                        if (cleanupError == null) {
                            RepositoryResult.Success(Unit)
                        } else {
                            RepositoryResult.Failure(RepositoryError.VAULT_UNAVAILABLE)
                        }
                    }
                }
            },
            systemLanguage = if (
                java.util.Locale.getDefault().language.equals("ja", ignoreCase = true)
            ) {
                LanguagePreference.JAPANESE
            } else {
                LanguagePreference.ENGLISH
            },
        )
    }
}


private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Re-enumerates the SAF Vault and rebuilds the session index; access failures are sanitized. */
private suspend fun rescanSafVault(
    scanner: AndroidSafVaultScanner,
    session: GallerySessionHandle,
    vaultUri: Uri,
): RepositoryResult<GalleryScanSummary> = try {
    val snapshot = scanner.snapshot(vaultUri)
    session.rescanSaf(snapshot.filePaths, snapshot.batches)
} catch (_: IOException) {
    RepositoryResult.Failure(RepositoryError.VAULT_UNAVAILABLE)
} catch (_: SecurityException) {
    RepositoryResult.Failure(RepositoryError.VAULT_UNAVAILABLE)
}

private suspend fun persistRustTagSettings(
    context: Context,
    privateDataDirectory: String,
    prefixes: List<String>,
    tagSettingsJson: String?,
): RepositoryResult<Unit> = withContext(Dispatchers.IO) {
    var temporary: File? = null
    try {
        val filesRoot = context.filesDir.canonicalFile
        val expectedDirectory = File(filesRoot, "kaede-gallery")
        val directory = File(privateDataDirectory).canonicalFile
        if (directory != expectedDirectory) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        if (!directory.exists() && !directory.mkdir()) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        if (
            !directory.isDirectory ||
            directory.canonicalFile != expectedDirectory ||
            directory.canonicalFile.parentFile != filesRoot
        ) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        val target = File(directory, "gallery-tag-settings.json")
        if (
            target.exists() &&
            (!target.isFile || target.canonicalFile != target.absoluteFile)
        ) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        val content = try {
            GalleryTagCategoryCodec.encodeRustSettings(prefixes, tagSettingsJson)
                .toByteArray(Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return@withContext RepositoryResult.Failure(RepositoryError.INVALID_REQUEST)
        }
        if (content.size > GalleryTagPrefixesCodec.MAX_ENCODED_LENGTH) {
            return@withContext RepositoryResult.Failure(RepositoryError.INVALID_REQUEST)
        }
        temporary = File(directory, ".tag-settings-${UUID.randomUUID()}.tmp")
        if (!temporary.createNewFile()) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        FileOutputStream(temporary).use { output ->
            output.write(content)
            output.fd.sync()
        }
        Os.rename(temporary.absolutePath, target.absolutePath)
        temporary = null
        RepositoryResult.Success(Unit)
    } catch (_: IOException) {
        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
    } catch (_: SecurityException) {
        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
    } catch (_: android.system.ErrnoException) {
        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
    } finally {
        temporary?.delete()
    }
}
