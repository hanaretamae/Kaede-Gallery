@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule

/** An action offered for the selected media: label, icon, and what it does. */
internal typealias GalleryViewerMediaAction = Triple<String, ImageVector, () -> Unit>

/**
 * The viewer top bar shown with note details. Optional actions are hidden when their callback
 * is null.
 */
@Composable
internal fun GalleryViewerToolbar(
    title: String?,
    containerColor: Color,
    contentColor: Color,
    strings: GalleryViewerStrings,
    onClose: () -> Unit,
    windowFullscreen: Boolean,
    onToggleWindowFullscreen: (() -> Unit)?,
    onToggleMediaActions: (() -> Unit)?,
    onOpenInObsidian: (() -> Unit)?,
    popupMediaActions: List<GalleryViewerMediaAction>? = null,
    mediaActionsExpanded: Boolean = false,
    onDismissMediaActions: () -> Unit = {},
    onMediaActionSelected: (GalleryViewerMediaAction) -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(containerColor)
            .windowInsetsPadding(WindowInsets.statusBars)
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp)
            .testTag("viewer-details-toolbar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            KaedeIconButton(label = strings.close, onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.close)
            }
            Spacer(Modifier.width(4.dp))
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onToggleWindowFullscreen != null) {
                val label = if (windowFullscreen) strings.exitFullscreen else strings.fullscreen
                KaedeIconButton(label = label, onClick = onToggleWindowFullscreen) {
                    Icon(
                        if (windowFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        label,
                    )
                }
            }
            if (onToggleMediaActions != null) {
                Box {
                    KaedeIconButton(label = strings.openMedia, onClick = onToggleMediaActions) {
                        Icon(Icons.Filled.MoreVert, strings.openMedia)
                    }
                    if (popupMediaActions != null) {
                        KaedeMenu(
                            expanded = mediaActionsExpanded,
                            onDismissRequest = onDismissMediaActions,
                        ) {
                            popupMediaActions.forEachIndexed { index, action ->
                                val (label, icon) = action
                                KaedeMenuItem(
                                    text = label,
                                    index = index,
                                    count = popupMediaActions.size,
                                    leadingIcon = icon,
                                    onClick = { onMediaActionSelected(action) },
                                )
                            }
                        }
                    }
                }
            }
            if (onOpenInObsidian != null) {
                KaedeIconButton(label = strings.openNoteInObsidian, onClick = onOpenInObsidian) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, strings.openNoteInObsidian)
                }
            }
        }
    }
}

/**
 * The media action menu expanded in the layout below the viewer top bar, used where a native
 * video surface would draw over a popup menu.
 */
@Composable
internal fun ColumnScope.GalleryViewerMediaActionsMenu(
    visible: Boolean,
    actions: List<GalleryViewerMediaAction>,
    onActionSelected: (GalleryViewerMediaAction) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                modifier = Modifier.widthIn(min = 200.dp, max = 320.dp).padding(bottom = 8.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column {
                    actions.forEachIndexed { index, action ->
                        val (label, icon) = action
                        KaedeMenuItem(
                            text = label,
                            index = index,
                            count = actions.size,
                            leadingIcon = icon,
                            onClick = { onActionSelected(action) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The expandable note-details panel below the media. Its height grows as the panel is dragged
 * or scrolled up, up to [expandDistancePx].
 */
@Composable
internal fun ColumnScope.GalleryViewerDetailsPanel(
    visible: Boolean,
    note: GalleryNoteDetail?,
    height: Dp,
    motionScheme: MotionScheme,
    scrollState: ScrollState,
    panelExpansion: MutableFloatState,
    expandDistancePx: Float,
    strings: GalleryViewerStrings,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    onCopyPageUrl: (String) -> Unit,
    tagColorRules: List<GalleryTagColorRule>,
    hiddenTagPrefixes: List<String>,
    noteStructure: GalleryNoteStructureSettings,
    onTagClick: (String) -> Unit,
) {
    AnimatedVisibility(
        visible = note != null && visible,
        enter = expandVertically(
            animationSpec = motionScheme.defaultSpatialSpec(),
        ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
        exit = shrinkVertically(
            animationSpec = motionScheme.defaultSpatialSpec(),
        ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()),
    ) {
        note?.let { note ->
            Column(
                modifier = Modifier.fillMaxWidth()
                    .height(height)
                    .zIndex(1f)
                    .viewerDetailsPanelExpansion(
                        enabled = visible,
                        scrollState = scrollState,
                        panelExpansion = panelExpansion,
                        expandDistancePx = expandDistancePx,
                    )
                    .verticalScroll(
                        scrollState,
                        enabled = scrollState.maxValue > 0 || panelExpansion.floatValue > 0f,
                    )
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .testTag("viewer-note-details")
                    .padding(16.dp),
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                ) {
                    NoteDetails(
                        note,
                        strings,
                        onExternalLink,
                        onOpenNote,
                        onCopyPageUrl,
                        tagColorRules,
                        hiddenTagPrefixes,
                        noteStructure,
                        onTagClick,
                    )
                }
            }
        }
    }
}
