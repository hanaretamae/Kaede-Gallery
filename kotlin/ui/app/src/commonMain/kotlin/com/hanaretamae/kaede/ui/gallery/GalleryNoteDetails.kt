@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.hanaretamae.kaede.core.model.GalleryDetailLine
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule
import com.hanaretamae.kaede.core.settings.GalleryNoteBlock
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteDetails(
    note: GalleryNoteDetail,
    strings: GalleryViewerStrings,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    onCopyPageUrl: (String) -> Unit,
    tagColorRules: List<GalleryTagColorRule>,
    hiddenTagPrefixes: List<String>,
    noteStructure: GalleryNoteStructureSettings,
    onTagClick: (String) -> Unit,
) {
    Text(note.title, style = MaterialTheme.typography.titleLarge)
    val profileUrl = galleryViewerAuthorProfileUrl(note.authorUrl, note.url)
    val author = galleryViewerAuthor(note.path, note.author, profileUrl)
    val showAuthor = GalleryNoteBlock.AUTHOR !in noteStructure.hiddenBlocks
    val pageUrl = note.url?.takeIf(::isGalleryViewerWebUrl)
    if ((showAuthor && (author != null || profileUrl != null)) || pageUrl != null) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showAuthor && author != null) {
                Text(
                    author,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            profileUrl?.takeIf { showAuthor }?.let { url ->
                KaedeIconButton(label = strings.link, onClick = { onExternalLink(url) }) {
                    Icon(Icons.Filled.Person, strings.openAuthorProfile)
                }
            }
            pageUrl?.let { url ->
                KaedeIconButton(label = strings.link, onClick = { onExternalLink(url) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        strings.openOriginalPage,
                    )
                }
                KaedeIconButton(label = strings.copyPageUrl, onClick = { onCopyPageUrl(url) }) {
                    Icon(Icons.Filled.ContentCopy, strings.copyPageUrl)
                }
            }
        }
    }
    if (note.published != null || note.created != null || note.updated != null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                note.published?.let {
                    Text(
                        "${strings.published}: ${it.replace('T', ' ')}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                note.created?.let {
                    Text(
                        "${strings.created}: ${it.replace('T', ' ')}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                note.updated?.let {
                    Text(
                        "${strings.updated}: ${it.replace('T', ' ')}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    val visibleTags = galleryViewerVisibleTags(note.tags, hiddenTagPrefixes)
    if (visibleTags.isNotEmpty()) {
        Text(
            strings.tags,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            visibleTags.forEach { tag ->
                Surface(
                    onClick = { onTagClick(tag) },
                    modifier = Modifier.testTag("viewer-tag:$tag"),
                    shape = MaterialTheme.shapes.small,
                    color = Color(
                        GalleryTagColorCodec.colorFor(tag, tagColorRules),
                    ).copy(alpha = 0.22f),
                ) {
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
    noteDetailContentBlocks(noteStructure)
        .forEach { block ->
            when (block) {
                GalleryNoteBlock.AUTHOR -> {}
                GalleryNoteBlock.POST_TEXT -> {
                    note.bodyText.takeIf(String::isNotBlank)?.let { text ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(text, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
                GalleryNoteBlock.MEMO -> {
                    DetailLines(
                        heading = strings.memo,
                        lines = note.memoLines,
                        onExternalLink = onExternalLink,
                        openLinkLabel = strings.link,
                    )
                }
                GalleryNoteBlock.RELATED -> {
                    DetailLines(
                        heading = strings.related,
                        lines = note.relatedLines,
                        onExternalLink = onExternalLink,
                        onOpenNote = onOpenNote,
                        openLinkLabel = strings.link,
                    )
                }
                GalleryNoteBlock.POST_TEXT_END -> {
                    DetailLines(
                        heading = strings.postTextEnd,
                        lines = note.postTextEndLines,
                        onExternalLink = onExternalLink,
                        onOpenNote = onOpenNote,
                        openLinkLabel = strings.link,
                    )
                }
                GalleryNoteBlock.MEDIA -> Unit
            }
        }
}

internal fun galleryViewerDetailLineActionLabel(
    line: GalleryDetailLine,
    openLinkLabel: String,
): String? {
    val safeUrls = line.urls.filter(::isGalleryViewerWebUrl)
    return when {
        line.linkedNoteId != null -> line.text
        line.urls.size == 1 && safeUrls.size == 1 -> line.text
        safeUrls.isNotEmpty() -> openLinkLabel
        else -> null
    }
}

internal fun noteDetailContentBlocks(
    noteStructure: GalleryNoteStructureSettings,
): List<GalleryNoteBlock> {
    return noteStructure.blockOrder.filter {
        it in RENDERED_NOTE_DETAIL_BLOCKS && it !in noteStructure.hiddenBlocks
    }
}

internal val RENDERED_NOTE_DETAIL_BLOCKS = setOf(
    GalleryNoteBlock.AUTHOR,
    GalleryNoteBlock.POST_TEXT,
    GalleryNoteBlock.MEMO,
    GalleryNoteBlock.RELATED,
    GalleryNoteBlock.POST_TEXT_END,
)

@Composable
internal fun DetailLines(
    heading: String,
    lines: List<GalleryDetailLine>,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit = {},
    openLinkLabel: String = "",
) {
    if (lines.isEmpty()) return
    Text(
        heading,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            lines.forEach { line ->
                val safeUrls = line.urls.filter(::isGalleryViewerWebUrl)
                val actionLabel = galleryViewerDetailLineActionLabel(line, openLinkLabel)
                val linkedNoteId = line.linkedNoteId
                val modifier = Modifier.padding(start = (line.indentLevel * 12).dp)
                when {
                    linkedNoteId != null -> TextButton(
                        shapes = ButtonDefaults.shapes(),
                        modifier = modifier,
                        onClick = { onOpenNote(linkedNoteId) },
                    ) {
                        Text(actionLabel ?: line.text)
                    }
                    line.urls.size == 1 && safeUrls.size == 1 -> TextButton(
                        shapes = ButtonDefaults.shapes(),
                        modifier = modifier,
                        onClick = { onExternalLink(safeUrls.single()) },
                    ) {
                        Text(actionLabel ?: line.text)
                    }
                    else -> {
                        Text(line.text, modifier = modifier)
                        safeUrls.forEach { url ->
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { onExternalLink(url) }) {
                                Text(actionLabel ?: openLinkLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
