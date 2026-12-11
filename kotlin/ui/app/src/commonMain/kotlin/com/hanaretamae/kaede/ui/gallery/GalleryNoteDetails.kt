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
                        framedIndentation = true,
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

/** Detail lines grouped by indentation: deeper lines sit in a [Nested] block below their parent. */
internal sealed interface DetailLineBlock {
    data class Line(val line: GalleryDetailLine) : DetailLineBlock
    data class Nested(val blocks: List<DetailLineBlock>) : DetailLineBlock
}

/**
 * Groups [lines] so that each run of lines indented deeper than [baseLevel] becomes one
 * [DetailLineBlock.Nested] block, recursively. A run's shallowest line sets the next level, so
 * skipped indentation levels do not add empty frames.
 */
internal fun groupDetailLines(
    lines: List<GalleryDetailLine>,
    baseLevel: Int = lines.minOfOrNull { it.indentLevel } ?: 0,
): List<DetailLineBlock> {
    val blocks = mutableListOf<DetailLineBlock>()
    var index = 0
    while (index < lines.size) {
        if (lines[index].indentLevel <= baseLevel) {
            blocks += DetailLineBlock.Line(lines[index])
            index++
        } else {
            val end = (index until lines.size)
                .firstOrNull { lines[it].indentLevel <= baseLevel } ?: lines.size
            val run = lines.subList(index, end)
            blocks += DetailLineBlock.Nested(groupDetailLines(run, run.minOf { it.indentLevel }))
            index = end
        }
    }
    return blocks
}

/**
 * Splits grouped [blocks] into independent sections: each first-level line starts a section
 * that also holds the nested blocks below it.
 */
internal fun detailLineSections(blocks: List<DetailLineBlock>): List<List<DetailLineBlock>> {
    val sections = mutableListOf<MutableList<DetailLineBlock>>()
    blocks.forEach { block ->
        if (block is DetailLineBlock.Line || sections.isEmpty()) {
            sections += mutableListOf(block)
        } else {
            sections.last() += block
        }
    }
    return sections
}

@Composable
internal fun DetailLines(
    heading: String,
    lines: List<GalleryDetailLine>,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit = {},
    openLinkLabel: String = "",
    framedIndentation: Boolean = false,
) {
    if (lines.isEmpty()) return
    Text(
        heading,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
    if (framedIndentation) {
        // Each first-level line and the lines nested below it form an independent card.
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            detailLineSections(groupDetailLines(lines)).forEach { section ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                ) {
                    // Nested frames run to the card's end edge, so only the lines keep an end inset.
                    Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp)) {
                        DetailLineBlocks(
                            section,
                            depth = 0,
                            onExternalLink = onExternalLink,
                            onOpenNote = onOpenNote,
                            openLinkLabel = openLinkLabel,
                        )
                    }
                }
            }
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                lines.forEach { line ->
                    DetailLine(
                        line,
                        Modifier.padding(start = (line.indentLevel * 12).dp),
                        onExternalLink,
                        onOpenNote,
                        openLinkLabel,
                    )
                }
            }
        }
    }
}

/**
 * Draws each nested block as a borderless tonal frame inside its parent, one tone higher per
 * level, as the surrounding cards are.
 */
@Composable
private fun DetailLineBlocks(
    blocks: List<DetailLineBlock>,
    depth: Int,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    openLinkLabel: String,
) {
    blocks.forEach { block ->
        when (block) {
            is DetailLineBlock.Line -> DetailLine(
                block.line,
                Modifier.padding(end = if (depth == 0) 16.dp else 12.dp),
                onExternalLink,
                onOpenNote,
                openLinkLabel,
            )
            is DetailLineBlock.Nested -> {
                val colors = MaterialTheme.colorScheme
                // A frame is inset only at its start and joins its parent's end edge, where it
                // takes small corners as connected shapes do, so deep nesting stays compact and
                // every level keeps the same reading edge on the left.
                val corner = MaterialTheme.shapes.medium
                val joined = MaterialTheme.shapes.extraSmall
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = when (depth) {
                        0 -> colors.surfaceContainer
                        1 -> colors.surfaceContainerHigh
                        // Deeper levels alternate so that adjacent frames still differ in tone.
                        else -> if (depth % 2 == 0) colors.surfaceContainerHighest
                        else colors.surfaceContainerHigh
                    },
                    contentColor = colors.onSurface,
                    shape = corner.copy(topEnd = joined.topEnd, bottomEnd = joined.bottomEnd),
                ) {
                    Column(modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
                        DetailLineBlocks(
                            block.blocks,
                            depth + 1,
                            onExternalLink,
                            onOpenNote,
                            openLinkLabel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(
    line: GalleryDetailLine,
    modifier: Modifier,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    openLinkLabel: String,
) {
    val safeUrls = line.urls.filter(::isGalleryViewerWebUrl)
    val actionLabel = galleryViewerDetailLineActionLabel(line, openLinkLabel)
    val linkedNoteId = line.linkedNoteId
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
