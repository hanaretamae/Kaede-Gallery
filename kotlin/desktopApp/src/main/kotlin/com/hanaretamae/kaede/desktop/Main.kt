@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.desktop

import com.hanaretamae.kaede.ui.gallery.galleryPlatformStrings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.LocalAwtWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState

import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.rust.RustGallerySessionRepository
import com.hanaretamae.kaede.core.rust.RustVaultSelectionRepository
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.GalleryTagPrefixesCodec
import com.hanaretamae.kaede.core.settings.GalleryTagCategoryCodec
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryApp
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.GallerySettingsScreen
import com.hanaretamae.kaede.ui.gallery.EnglishGallerySettingsStrings
import com.hanaretamae.kaede.ui.gallery.JapaneseGallerySettingsStrings

import java.awt.Desktop
import java.awt.Dimension
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.InvalidPathException
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.swing.JOptionPane
import javax.swing.Timer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlin.system.exitProcess

internal const val DESKTOP_VIEWER_IMAGE_SIZE = 4_096
internal const val DESKTOP_GALLERY_THUMBNAIL_SIZE = 512
internal const val DESKTOP_GALLERY_MIN_CELL_WIDTH_PX = 180f
internal val DESKTOP_MINIMUM_WINDOW_SIZE = DpSize(400.dp, 500.dp)
internal val DESKTOP_DEFAULT_WINDOW_SIZE = DpSize(1_000.dp, 700.dp)
private const val DESKTOP_LAYOUT_DEBUG_PROPERTY = "kaede.debugLayout"
private const val PORTAL_REFRESH_INTERVAL_MILLIS = 15_000L
private const val DESKTOP_SETTINGS_FILE_NAME = "settings.properties"

/**
 * Set by the Compose Gradle plugin while packaging runs the app once to record its AOT cache.
 * The run uses a throwaway directory and a fictional Vault, so it never reads the user's data.
 */
private val desktopAotTrainingRun = System.getProperty("compose.aot.training-run") == "true"
private val aotTrainingRoot: Path by lazy { Files.createTempDirectory("kaede-aot-training") }

fun main() {
    System.setProperty("awtAppClassName", "com.hanaretamae.kaede")
    if (System.getProperty("os.name").startsWith("Linux", ignoreCase = true)) {
        System.setProperty("java.awt.im.style", "on-the-spot")
        installLinuxHorizontalScroll()
    }
    val startupState = readDesktopStartupState(
        DesktopSettingsRepository(privateDataDirectory().resolve(DESKTOP_SETTINGS_FILE_NAME)),
    )
    val startupBackground = desktopStartupBackground(startupState)
    val windowsDesktop = isWindowsDesktop()
    application(exitProcessOnExit = !windowsDesktop) {
        val windowState = rememberWindowState(
            width = DESKTOP_DEFAULT_WINDOW_SIZE.width,
            height = DESKTOP_DEFAULT_WINDOW_SIZE.height,
            position = WindowPosition(Alignment.Center),
            placement = WindowPlacement.Floating,
        )
        Window(
            onCloseRequest = ::exitApplication,
            title = "Kaede Gallery",
            state = windowState,
            resizable = true,
        ) {
            remember(window) {
                window.background = startupBackground
                window.contentPane.background = startupBackground
            }
            var wasFullscreen by remember { mutableStateOf(false) }
            LaunchedEffect(windowState.placement) {
                val fullscreen = windowState.placement == WindowPlacement.Fullscreen
                if (wasFullscreen && !fullscreen && isWindowsDesktop()) {
                    // Windows leaves a stale layout after leaving fullscreen; a 1px resize forces a relayout.
                    kotlinx.coroutines.delay(200)
                    val size = window.size
                    window.setSize(size.width + 1, size.height)
                    kotlinx.coroutines.delay(50)
                    window.setSize(size.width, size.height)
                    window.revalidate()
                    window.repaint()
                }
                wasFullscreen = fullscreen
            }
            val density = LocalDensity.current
            val debugLayout = java.lang.Boolean.getBoolean(DESKTOP_LAYOUT_DEBUG_PROPERTY)
            var composeRootSize by remember { mutableStateOf(IntSize.Zero) }
            LaunchedEffect(composeRootSize, windowState.size, density) {
                if (debugLayout && composeRootSize != IntSize.Zero) {
                    System.err.println(
                        "Kaede Gallery layout: compose=${composeRootSize.width}x${composeRootSize.height}px, " +
                            "density=${density.density}, windowState=${windowState.size}",
                    )
                }

            }
            Box(
                modifier = Modifier.fillMaxSize().onSizeChanged { size ->
                    if (composeRootSize != size) composeRootSize = size
                },
            ) {
                DesktopApplication(windowState, startupState)
            }
        }
    }
    if (windowsDesktop) {
        awaitWindowsVideoDisposals()
        exitProcess(0)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DesktopApplication(
    windowState: WindowState,
    startupState: DesktopStartupState,
) {
    val portalAppearance by produceState(startupState.systemAppearance) {
        value = withContext(Dispatchers.IO) { readDesktopSystemAppearance() }
        if (isLinuxDesktop()) {
            val settingChanges = Channel<Unit>(Channel.CONFLATED)
            val subscription = withContext(Dispatchers.IO) {
                LinuxPortalSettings.subscribe { settingChanges.trySend(Unit) }
            }
            settingChanges.trySend(Unit)
            try {
                while (true) {
                    settingChanges.receive()
                    value = withContext(Dispatchers.IO) { readDesktopSystemAppearance() }
                }
            } finally {
                settingChanges.close()
                withContext(NonCancellable + Dispatchers.IO) {
                    subscription.close()
                }
            }
        } else {
            while (true) {
                delay(PORTAL_REFRESH_INTERVAL_MILLIS)
                value = withContext(Dispatchers.IO) { readDesktopSystemAppearance() }
            }
        }
    }
    val awtWindow = LocalAwtWindow.current
    val density = LocalDensity.current
    val awtFrame = awtWindow as? java.awt.Frame
    if (awtFrame != null) {
        DisposableEffect(awtFrame) {
            val previousIcon = awtFrame.iconImage
            val iconUrl = requireNotNull(
                Thread.currentThread().contextClassLoader
                    .getResource("branding/kaede-gallery-icon.png"),
            ) { "The bundled application icon is missing." }
            val icon = requireNotNull(ImageIO.read(iconUrl)) {
                "The bundled application icon is invalid."
            }
            awtFrame.iconImage = icon
            onDispose { awtFrame.iconImage = previousIcon }
        }
    }
    val minimumWidthPx = with(density) { DESKTOP_MINIMUM_WINDOW_SIZE.width.roundToPx() }
    val minimumHeightPx = with(density) { DESKTOP_MINIMUM_WINDOW_SIZE.height.roundToPx() }
    if (awtWindow != null) {
        DisposableEffect(awtWindow, density, minimumWidthPx, minimumHeightPx) {
            val previousMinimumSize = Dimension(awtWindow.minimumSize)
            awtWindow.minimumSize = Dimension(minimumWidthPx, minimumHeightPx)
            val debugLayout = java.lang.Boolean.getBoolean(DESKTOP_LAYOUT_DEBUG_PROPERTY)
            val nativeGeometry = (awtWindow as? ComposeWindow)?.let { window ->
                LinuxX11Window.open(window.windowHandle)
            }
            var initialBoundsApplied = false
            var lastObservedSize = Dimension(awtWindow.size)
            fun logWindowSize(force: Boolean = false) {
                if (!debugLayout) return
                val currentSize = Dimension(awtWindow.size)
                if (!force && currentSize == lastObservedSize) return
                lastObservedSize = currentSize
                val insets = awtWindow.insets
                val minimumSize = awtWindow.minimumSize
                val maximumSize = awtWindow.maximumSize
                val graphicsConfiguration = awtWindow.graphicsConfiguration
                val transform = graphicsConfiguration.defaultTransform
                val resizable = (awtWindow as? java.awt.Frame)?.isResizable
                val nativeHandle = (awtWindow as? ComposeWindow)?.windowHandle
                    ?.toString(16)
                val contentPane = (awtWindow as? javax.swing.JFrame)?.contentPane
                val children = contentPane?.components?.joinToString { child ->
                    "${child.javaClass.simpleName}=${child.width}x${child.height}"
                }
                System.err.println(
                    "Kaede Gallery layout: awt=${currentSize.width}x${currentSize.height}px, " +
                        "insets=${insets.left},${insets.top},${insets.right},${insets.bottom}, " +
                        "min=${minimumSize.width}x${minimumSize.height}, " +
                        "max=${maximumSize.width}x${maximumSize.height}, " +
                        "resizable=$resizable, " +
                        "scale=${transform.scaleX}x${transform.scaleY}, " +
                        "nativeHandle=0x$nativeHandle, " +
                        "contentPane=${contentPane?.width}x${contentPane?.height}, children=$children",
                )
            }
            fun synchronizeNativeSize() {
                if (!awtWindow.isShowing) return
                if (!initialBoundsApplied) {
                    val requestedSize = with(density) {
                        Dimension(windowState.size.width.roundToPx(), windowState.size.height.roundToPx())
                    }
                    if (awtWindow.size != requestedSize) return
                    initialBoundsApplied = true
                }
                val nativeSize = nativeGeometry?.dimensions() ?: return
                val transform = awtWindow.graphicsConfiguration.defaultTransform
                val targetSize = awtWindowSizeFromX11(
                    dimensions = nativeSize,
                    defaultTransform = transform,
                    insets = awtWindow.insets,
                )
                if (targetSize.width <= 0 || targetSize.height <= 0) return
                if (awtWindow.size != targetSize) {
                    if (debugLayout) {
                        System.err.println(
                            "Kaede Gallery layout: syncing AWT to X11 " +
                                "${targetSize.width}x${targetSize.height}px",
                        )
                    }
                    awtWindow.size = targetSize
                }
                val targetStateSize = with(density) {
                    DpSize(targetSize.width.toDp(), targetSize.height.toDp())
                }
                if (windowState.size != targetStateSize) {
                    windowState.size = targetStateSize
                }
            }
            val resizeListener = object : ComponentAdapter() {
                override fun componentResized(event: ComponentEvent) = logWindowSize()
            }
            val sizeProbe = Timer(250) {
                synchronizeNativeSize()
                logWindowSize()
            }
            if (debugLayout) {
                awtWindow.addComponentListener(resizeListener)
                logWindowSize(force = true)
            }
            if (nativeGeometry != null || debugLayout) sizeProbe.start()
            onDispose {
                sizeProbe.stop()
                if (debugLayout) awtWindow.removeComponentListener(resizeListener)
                nativeGeometry?.close()
                awtWindow.minimumSize = previousMinimumSize
            }
        }
    }

    val scope = rememberCoroutineScope()
    val sessionRepository = remember { RustGallerySessionRepository() }
    val vaultRepository = remember { RustVaultSelectionRepository() }
    val privateData = remember { privateDataDirectory().toString() }
    val settingsRepository: SettingsRepository = remember(privateData) {
        DesktopSettingsRepository(Path.of(privateData, DESKTOP_SETTINGS_FILE_NAME))
    }
    val rootSettingsStateHolder = remember(settingsRepository, scope) {
        SettingsStateHolder(settingsRepository, scope)
    }
    val rootSettingsState by rootSettingsStateHolder.state.collectAsState()
    LaunchedEffect(rootSettingsStateHolder) { rootSettingsStateHolder.load() }
    DisposableEffect(rootSettingsStateHolder) {
        onDispose(rootSettingsStateHolder::dispose)
    }
    var session by remember { mutableStateOf<GallerySessionHandle?>(null) }
    var vaultPath by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var vaultSelectionResolved by remember { mutableStateOf(false) }
    var initialScanRequired by remember { mutableStateOf(false) }
    var openingVaultName by remember { mutableStateOf<String?>(null) }
    var startupAppearance by remember { mutableStateOf(startupState.appearance) }
    val appearance = rootSettingsState.settings?.appearance ?: startupAppearance
    val systemDarkTheme = portalAppearance.darkTheme ?: isSystemInDarkTheme()
    if (awtWindow is ComposeWindow) {
        DesktopTitleBarTheme(awtWindow, desktopDarkTheme(appearance.theme, systemDarkTheme))
    }
    val platformStrings = galleryPlatformStrings(appearance.language)
    var showWelcomeExample by remember { mutableStateOf(false) }

    suspend fun openVault(path: String, performScan: Boolean = true, force: Boolean = false) {
        if (!force && path == vaultPath && session != null) return
        loading = true
        openingVaultName = try {
            desktopVaultName(path)
        } catch (_: InvalidPathException) {
            loading = false
            error = platformStrings.repositoryError(RepositoryError.INVALID_VAULT)
            vaultSelectionResolved = true
            return
        }
        error = null
        val previousPath = when (val previous = vaultRepository.loadSelected(privateData)) {
            is RepositoryResult.Failure -> {
                loading = false
                error = platformStrings.repositoryError(previous.error)
                return
            }
            is RepositoryResult.Success -> previous.value
        }
        if (previousPath != null && previousPath != path) {
            session?.close()
            session = null
            vaultPath = null
            when (val forgotten = vaultRepository.clearSelectedData(privateData, previousPath)) {
                is RepositoryResult.Failure -> {
                    loading = false
                    error = platformStrings.repositoryError(forgotten.error)
                    return
                }
                is RepositoryResult.Success -> Unit
            }
        }
        val gallerySettings = when (val loaded = settingsRepository.load()) {
            is RepositoryResult.Failure -> {
                loading = false
                error = platformStrings.repositoryError(loaded.error)
                return
            }
            is RepositoryResult.Success -> loaded.value
        }
        startupAppearance = gallerySettings.appearance
        val galleryTagSettingsFile = Path.of(privateData, "gallery-tag-settings.json")
        if (
            gallerySettings.galleryTagPrefixes != GalleryTagPrefixesCodec.DEFAULT_PREFIXES ||
            gallerySettings.tagSettingsJson != null ||
            Files.exists(galleryTagSettingsFile, LinkOption.NOFOLLOW_LINKS)
        ) {
            when (
                val written = persistRustTagSettings(
                    Path.of(privateData),
                    gallerySettings.galleryTagPrefixes,
                    gallerySettings.tagSettingsJson,
                )
            ) {
                is RepositoryResult.Failure -> {
                    loading = false
                    error = platformStrings.repositoryError(written.error)
                    return
                }
                is RepositoryResult.Success -> Unit
            }
        }
        when (
            val opened = sessionRepository.openFilesystem(
                privateDataDirectory = privateData,
                vaultPath = path,
                indexPath = Path.of(privateData, "gallery.sqlite").toString(),
                thumbnailCachePath = Path.of(privateData, "thumbnails").toString(),
                performScan = false,
            )
        ) {
            is RepositoryResult.Failure -> {
                loading = false
                error = platformStrings.repositoryError(opened.error)
            }
            is RepositoryResult.Success -> when (
                val saved = vaultRepository.saveSelected(privateData, path)
            ) {
                is RepositoryResult.Failure -> {
                    opened.value.close()
                    loading = false
                    error = platformStrings.repositoryError(saved.error)
                }
                is RepositoryResult.Success -> {
                    session = DesktopSessionHandle(opened.value)
                    vaultPath = path
                    initialScanRequired = performScan
                    loading = false
                }
            }
        }
    }

    LaunchedEffect(vaultRepository, privateData) {
        when (val selected = vaultRepository.loadSelected(privateData)) {
            is RepositoryResult.Failure -> {
                error = platformStrings.repositoryError(selected.error)
                loading = false
                vaultSelectionResolved = true
            }
            is RepositoryResult.Success -> {
                val selectedPath = selected.value
                if (selectedPath == null) {
                    loading = false
                    vaultSelectionResolved = true
                } else {
                    val indexExists = Path.of(privateData, "gallery.sqlite").toFile().isFile
                    openVault(selectedPath, performScan = !indexExists)
                    vaultSelectionResolved = true
                }
            }
        }
    }

    if (desktopAotTrainingRun) {
        LaunchedEffect(Unit) {
            // Walk through the screens a session loads first, then exit so the JVM writes the cache.
            delay(AOT_TRAINING_STEP_MILLIS)
            showWelcomeExample = true
            delay(AOT_TRAINING_STEP_MILLIS)
            showWelcomeExample = false
            openVault(writeAotTrainingVault(aotTrainingRoot.resolve("vault")).toString())
            delay(AOT_TRAINING_STEP_MILLIS * 2)
            aotTrainingRoot.toFile().deleteRecursively()
            exitProcess(0)
        }
    }

    val activeSession = session
    DisposableEffect(activeSession) {
        onDispose { activeSession?.close() }
    }

    if (activeSession == null || vaultPath == null) {
        if (!vaultSelectionResolved || loading ||
            (rootSettingsState.loading && rootSettingsState.settings == null)
        ) {
            DesktopStartupLoading(
                openingVaultName,
                appearance,
                portalAppearance,
            )
        } else if (showWelcomeExample) {
            val activeSettingsLanguage = (
                rootSettingsState.settings?.appearance?.language ?: LanguagePreference.SYSTEM
                )
                .resolve(platformSystemLanguagePreference())
            KaedeGalleryTheme(
                appearance = appearance,
                dynamicColorScheme = desktopSystemColorScheme(
                    portalAppearance.accentColor,
                    desktopDarkTheme(appearance.theme, systemDarkTheme),
                ),
                systemDarkTheme = portalAppearance.darkTheme,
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
                    loadLicenseText = ::loadDesktopLicenseText,
                    openExampleOnStart = true,
                    exampleOnly = true,
                )
            }
        } else {
            DesktopWelcome(
                loading = loading,
                error = error,
                systemAppearance = portalAppearance,
                appearance = appearance,
                onOpenExample = { showWelcomeExample = true },
                onChooseVault = {
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            val selectedPath = chooseVaultDirectory(platformStrings)
                            if (selectedPath == null) {
                                loading = false
                                error = platformStrings.noFolderSelected
                            } else {
                                openVault(selectedPath)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            loading = false
                            error = (failure as? PortalSelectionException)
                                ?.failure?.message(platformStrings)
                                ?: platformStrings.folderNotOpened
                        }
                    }
                },
            )
        }
    } else {
        val selectedVaultPath = requireNotNull(vaultPath)
        KaedeGalleryApp(
            repository = activeSession.gallery,
            settingsRepository = settingsRepository,
            settingsStateHolder = rootSettingsStateHolder,
            minimumAdaptiveCellWidthDp = DESKTOP_GALLERY_MIN_CELL_WIDTH_PX / density.density,
            enableDirectDragScrolling = true,
            dynamicColorSchemeProvider = { themePreference ->
                desktopSystemColorScheme(
                    portalAppearance.accentColor,
                    desktopDarkTheme(themePreference, systemDarkTheme),
                )
            },
            systemDarkTheme = portalAppearance.darkTheme,
            vaultName = desktopVaultName(selectedVaultPath),
            scanWarningCount = activeSession.initialScan.warnings.coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt(),
            rescanOnStart = initialScanRequired,
            galleryThumbnail = { mediaId, isVideo, isVisible ->
                DesktopGalleryThumbnail(activeSession.gallery, mediaId, isVideo, isVisible)
            },
            mediaContent = { mediaState ->
                DesktopMediaContent(
                    repository = activeSession.gallery,
                    mediaState = mediaState,
                )
            },
            onViewerFullscreenChanged = {},
            viewerWindowFullscreen = windowState.placement == WindowPlacement.Fullscreen,
            onViewerWindowFullscreenChanged = { fullscreen ->
                windowState.placement = if (fullscreen) {
                    WindowPlacement.Fullscreen
                } else {
                    WindowPlacement.Floating
                }
            },
            onOpenMedia = { media ->
                scope.launch {
                    val opened = withContext(Dispatchers.IO) {
                        launchDesktopMedia(media.location, selectedVaultPath, reveal = false)
                    }
                    if (!opened) showDesktopMediaError(reveal = false, platformStrings)
                }
            },
            onRevealMedia = { media ->
                scope.launch {
                    val opened = withContext(Dispatchers.IO) {
                        launchDesktopMedia(media.location, selectedVaultPath, reveal = true)
                    }
                    if (!opened) showDesktopMediaError(reveal = true, platformStrings)
                }
            },
            onSetWallpaperMedia = if (isGnomeDesktop()) {
                { media ->
                    scope.launch {
                        val succeeded = withContext(Dispatchers.IO) {
                            setLinuxWallpaper(media.location, selectedVaultPath)
                        }
                        if (!succeeded) {
                            JOptionPane.showMessageDialog(
                                null,
                                platformStrings.wallpaperNotSet,
                                "Kaede Gallery",
                                JOptionPane.ERROR_MESSAGE,
                            )
                        }
                    }
                }
            } else {
                null
            },
            onOpenVaultNote = { notePath ->
                scope.launch {
                    val opened = withContext(Dispatchers.IO) {
                        launchObsidianNote(notePath, selectedVaultPath)
                    }
                    if (!opened) {
                        JOptionPane.showMessageDialog(
                            null,
                            platformStrings.noteNotOpenedInObsidian,
                            "Kaede Gallery",
                            JOptionPane.ERROR_MESSAGE,
                        )
                    }
                }
            },
            loadLicenseText = ::loadDesktopLicenseText,
            onExternalLink = { target ->
                val uri = try {
                    URI(target)
                } catch (_: URISyntaxException) {
                    null
                }
                val webUri = uri?.takeIf {
                    it.scheme?.lowercase(java.util.Locale.ROOT) in setOf("http", "https")
                }
                if (webUri != null && isLinuxDesktop()) {
                    scope.launch {
                        val launched = withContext(Dispatchers.IO) {
                            launchLinuxOpener(webUri.toASCIIString())
                        }
                        if (!launched) {
                            JOptionPane.showMessageDialog(
                                null,
                                platformStrings.linkNotOpened,
                                "Kaede Gallery",
                                JOptionPane.ERROR_MESSAGE,
                            )
                        }
                    }
                    return@KaedeGalleryApp
                }
                val opened = uri != null &&
                    uri.scheme?.lowercase(java.util.Locale.ROOT) in setOf("http", "https") &&
                    Desktop.isDesktopSupported() &&
                    Desktop.getDesktop().isSupported(Desktop.Action.BROWSE) &&
                    try {
                        Desktop.getDesktop().browse(uri)
                        true
                    } catch (_: IOException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    } catch (_: UnsupportedOperationException) {
                        false
                    }
                if (!opened) {
                    JOptionPane.showMessageDialog(
                        null,
                        platformStrings.linkNotOpened,
                        "Kaede Gallery",
                        JOptionPane.ERROR_MESSAGE,
                    )
                }
            },
            onImportSettings = { onImported ->
                scope.launch { importSettingsFile(platformStrings, onImported) }
            },
            onExportSettings = { content ->
                scope.launch { exportSettingsFile(platformStrings, content, vaultPath) }
            },
            onRescan = {
                activeSession.rescan().also { initialScanRequired = false }
            },
            onRustTagSettingsChanged = { settings ->
                when (
                    val written = persistRustTagSettings(
                        Path.of(privateData),
                        settings.galleryTagPrefixes,
                        settings.tagSettingsJson,
                    )
                ) {
                    is RepositoryResult.Failure -> written
                    is RepositoryResult.Success -> activeSession.rescan()
                }
            },
            onChangeVault = {
                scope.launch {
                    try {
                        chooseVaultDirectory(platformStrings)?.let { openVault(it) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        showVaultDirectoryPickerError(platformStrings)
                    }
                }
            },
            onForgetVault = {
                val selectedPath = vaultPath
                session?.close()
                // Clearing the session here would cancel the settings coroutine during cleanup.
                if (selectedPath == null) {
                    RepositoryResult.Failure(RepositoryError.VAULT_UNAVAILABLE)
                } else {
                    when (
                        val forgotten = vaultRepository.clearSelectedData(
                            privateData,
                            selectedPath,
                        )
                    ) {
                        is RepositoryResult.Failure -> {
                            openVault(
                                selectedPath,
                                performScan = !Path.of(privateData, "gallery.sqlite").toFile().isFile,
                                force = true,
                            )
                            RepositoryResult.Failure(forgotten.error)
                        }
                        is RepositoryResult.Success -> {
                            session = null
                            vaultPath = null
                            error = null
                            loading = false
                            vaultSelectionResolved = true
                            initialScanRequired = false
                            RepositoryResult.Success(Unit)
                        }
                    }
                }
            },
            systemLanguage = platformSystemLanguagePreference(),
        )
    }
}

private fun privateDataDirectory(): Path {
    if (desktopAotTrainingRun) return aotTrainingRoot.resolve("data")
    val os = System.getProperty("os.name").lowercase()
    val base = if (os.contains("win")) {
        System.getenv("LOCALAPPDATA")
            ?.takeIf(String::isNotBlank)
            ?.let(Path::of)
            ?.takeIf(Path::isAbsolute)
            ?: Path.of(System.getProperty("user.home"), "AppData", "Local")
    } else {
        System.getenv("XDG_DATA_HOME")
            ?.takeIf(String::isNotBlank)
            ?.let(Path::of)
            ?.takeIf(Path::isAbsolute)
            ?: Path.of(System.getProperty("user.home"), ".local", "share")
    }
    return base.resolve("KaedeGallery").toAbsolutePath().normalize()
}

private suspend fun persistRustTagSettings(
    privateDataDirectory: Path,
    prefixes: List<String>,
    tagSettingsJson: String?,
): RepositoryResult<Unit> = withContext(Dispatchers.IO) {
    var temporary: Path? = null
    try {
        val directory = privateDataDirectory.toAbsolutePath().normalize()
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            if (
                Files.isSymbolicLink(directory) ||
                !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
            ) {
                return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            }
        } else {
            Files.createDirectories(directory)
        }
        if (
            Files.isSymbolicLink(directory) ||
            !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
        ) {
            return@withContext RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
        val target = directory.resolve("gallery-tag-settings.json")
        if (
            Files.exists(target, LinkOption.NOFOLLOW_LINKS) &&
            (Files.isSymbolicLink(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))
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
        val temp = Files.createTempFile(directory, ".tag-settings-", ".tmp")
        temporary = temp
        try {
            Files.setPosixFilePermissions(
                temp,
                PosixFilePermissions.fromString("rw-------"),
            )
            Files.setPosixFilePermissions(
                directory,
                PosixFilePermissions.fromString("rwx------"),
            )
        } catch (_: UnsupportedOperationException) {
        }
        Files.write(temp, content, StandardOpenOption.WRITE)
        Files.move(
            temp,
            target,
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
        temporary = null
        RepositoryResult.Success(Unit)
    } catch (_: IOException) {
        temporary?.let(Files::deleteIfExists)
        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
    } catch (_: SecurityException) {
        temporary?.let(Files::deleteIfExists)
        RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
    }
}

private const val AOT_TRAINING_STEP_MILLIS = 2_500L

/** Writes a small fictional Vault for the AOT training run. */
private fun writeAotTrainingVault(root: Path): Path {
    Files.createDirectories(root.resolve("media"))
    Files.write(root.resolve("media/pixel.png"), AOT_TRAINING_PNG)
    for (index in 1..12) {
        Files.writeString(
            root.resolve("note-$index.md"),
            "---\ntags:\n  - source/art/fictional\ncreated: 2026-01-${"%02d".format(index)}\n" +
                "cover: media/pixel.png\n---\n# Fictional note $index\n\nSynthetic training content.\n",
        )
    }
    return root
}

/** A 1x1 PNG. */
private val AOT_TRAINING_PNG = java.util.Base64.getDecoder().decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
)
