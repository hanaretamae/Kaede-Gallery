@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.rust.AndroidSafVaultScanner
import com.hanaretamae.kaede.core.rust.MAX_GALLERY_THUMBNAIL_DIMENSION
import com.hanaretamae.kaede.core.rust.ThumbnailLoadPriority
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackStrings
import com.hanaretamae.kaede.ui.gallery.GalleryMediaLoadingIndicator
import com.hanaretamae.kaede.ui.gallery.GalleryMediaPhase
import com.hanaretamae.kaede.ui.gallery.GalleryMediaPhaseCrossfade
import com.hanaretamae.kaede.ui.gallery.EnglishGalleryPlaybackStrings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException

internal sealed interface AndroidImageLoadState {
    data object Loading : AndroidImageLoadState
    data class Ready(
        val bitmap: android.graphics.Bitmap,
        val preview: Boolean = false,
    ) : AndroidImageLoadState
    data object Unavailable : AndroidImageLoadState
}

internal sealed interface AndroidResolvedMediaState {
    data object Loading : AndroidResolvedMediaState
    data class Ready(val uri: Uri) : AndroidResolvedMediaState
    data object Unavailable : AndroidResolvedMediaState
}

@Composable
internal fun AndroidMediaContent(
    scanner: AndroidSafVaultScanner,
    treeUri: Uri,
    path: String?,
    locationLoading: Boolean,
    isVideo: Boolean,
    unavailableLabel: String = "Media unavailable.",
    fullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    playbackStrings: GalleryPlaybackStrings = EnglishGalleryPlaybackStrings,
    onPlaybackOverlayVisibilityChanged: ((Boolean) -> Unit)? = null,
    prefetchLocations: List<String> = emptyList(),
    openMediaLabel: String = "Open media",
    onOpenMedia: (() -> Unit)? = null,
) {
    if (isVideo) {
        val mediaState by produceState<AndroidResolvedMediaState>(
            initialValue = AndroidResolvedMediaState.Loading,
            scanner,
            treeUri,
            path,
            locationLoading,
        ) {
            value = when {
                locationLoading -> AndroidResolvedMediaState.Loading
                path == null -> AndroidResolvedMediaState.Unavailable
                else -> try {
                    AndroidResolvedMediaState.Ready(scanner.resolveMedia(treeUri, path))
                } catch (_: IOException) {
                    AndroidResolvedMediaState.Unavailable
                } catch (_: SecurityException) {
                    AndroidResolvedMediaState.Unavailable
                }
            }
        }
        when (val loaded = mediaState) {
            AndroidResolvedMediaState.Loading -> GalleryMediaLoadingIndicator()
            is AndroidResolvedMediaState.Ready -> AndroidVideoPlayer(
                loaded.uri,
                fullscreen,
                onToggleFullscreen,
                playbackStrings,
                onPlaybackOverlayVisibilityChanged,
                openMediaLabel,
                onOpenMedia,
            )
            AndroidResolvedMediaState.Unavailable -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(unavailableLabel, color = Color.White)
            }
        }
    } else if (locationLoading) {
        GalleryMediaLoadingIndicator()
    } else if (path != null) {
        val imageState = remember(scanner, treeUri, path) {
            mutableStateOf(
                scanner.peekDecodedImage(treeUri, path, MAX_VIEWER_IMAGE_SIZE)
                    ?.let { AndroidImageLoadState.Ready(it) }
                    ?: scanner.peekDecodedImage(treeUri, path, MAX_GALLERY_THUMBNAIL_SIZE)
                        ?.let { AndroidImageLoadState.Ready(it, preview = true) }
                    ?: AndroidImageLoadState.Loading,
            )
        }
        LaunchedEffect(scanner, treeUri, path, prefetchLocations) {
            suspend fun decode(maxDimension: Int): android.graphics.Bitmap? = try {
                scanner.decodeImage(treeUri, path, maxDimension)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }

            val current = imageState.value
            if (current !is AndroidImageLoadState.Ready || current.preview) {
                val decoded = try {
                    scanner.withThumbnailPermit(ThumbnailLoadPriority.INTERACTIVE) {
                        decode(MAX_VIEWER_IMAGE_SIZE)
                    }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
                imageState.value = when {
                    decoded != null -> AndroidImageLoadState.Ready(decoded)
                    imageState.value is AndroidImageLoadState.Ready -> imageState.value
                    else -> AndroidImageLoadState.Unavailable
                }
            }

            coroutineScope {
                prefetchLocations.asSequence().filter { it != path }.map { location ->
                    async {
                        try {
                            scanner.withThumbnailPermit(ThumbnailLoadPriority.PREFETCH) {
                                scanner.decodeImage(treeUri, location, MAX_VIEWER_IMAGE_SIZE)
                            }
                        } catch (_: IOException) {
                        } catch (_: SecurityException) {
                        }
                    }
                }.toList().awaitAll()
            }
        }
        val loaded = imageState.value
        val phase = when (loaded) {
            AndroidImageLoadState.Loading -> GalleryMediaPhase.Loading
            is AndroidImageLoadState.Ready -> GalleryMediaPhase.Shown
            AndroidImageLoadState.Unavailable -> GalleryMediaPhase.Unavailable
        }
        GalleryMediaPhaseCrossfade(phase) { shownPhase ->
            when (shownPhase) {
                GalleryMediaPhase.Shown -> (loaded as? AndroidImageLoadState.Ready)?.let { ready ->
                    Image(
                        bitmap = ready.bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Inside,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                GalleryMediaPhase.Unavailable -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(unavailableLabel, color = Color.White)
                }
                GalleryMediaPhase.Loading, GalleryMediaPhase.Blank -> GalleryMediaLoadingIndicator()
            }
        }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(unavailableLabel, color = Color.White)
        }
    }
}

@Composable
internal fun AndroidGalleryThumbnail(
    scanner: AndroidSafVaultScanner,
    treeUri: Uri,
    repository: GalleryRepository,
    mediaId: MediaId,
    isVideo: Boolean,
    isVisible: Boolean,
) {
    val bitmapState = remember(scanner, treeUri, repository, mediaId) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    LaunchedEffect(scanner, treeUri, repository, mediaId, isVisible) {
        if (!isVisible || bitmapState.value != null) return@LaunchedEffect
        bitmapState.value = scanner.withThumbnailPermit(ThumbnailLoadPriority.VISIBLE) {
            try {
                when (val location = repository.mediaLocation(mediaId)) {
                    is RepositoryResult.Failure -> null
                    is RepositoryResult.Success -> location.value?.let {
                        if (isVideo) {
                            scanner.decodeVideoFrame(treeUri, it, MAX_GALLERY_THUMBNAIL_SIZE)
                        } else {
                            scanner.decodeImage(treeUri, it, MAX_GALLERY_THUMBNAIL_SIZE)
                        }
                    }
                }
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }
    }
    val bitmap = bitmapState.value
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        LoadingIndicator()
    }
}
internal const val MAX_VIEWER_IMAGE_SIZE = 8_192
internal const val MAX_GALLERY_THUMBNAIL_SIZE =
    MAX_GALLERY_THUMBNAIL_DIMENSION
