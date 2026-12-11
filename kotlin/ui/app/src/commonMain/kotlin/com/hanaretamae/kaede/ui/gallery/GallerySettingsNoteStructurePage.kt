@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.hanaretamae.kaede.ui.gallery
import androidx.compose.material3.ButtonDefaults
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.SegmentedListItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureCodec
import com.hanaretamae.kaede.core.settings.GalleryNoteBlock
import com.hanaretamae.kaede.core.settings.GalleryLinkResolution
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job

/** Pending save and validation error shared with the page-reset confirmation. */
internal class NoteStructureEdits {
    var noteStructureSaveJob: Job? = null
    var noteStructureError by mutableStateOf(false)

    /** Cancels the debounced save and clears the error before the page settings are reset. */
    fun discard() {
        noteStructureSaveJob?.cancel()
        noteStructureError = false
    }
}

/** Frontmatter aliases, heading aliases, link resolution, and note-detail block layout. */
@Composable
internal fun ColumnScope.NoteStructurePage(
    settings: GallerySettings,
    saving: Boolean,
    stateHolder: SettingsStateHolder,
    strings: GallerySettingsStrings,
    scope: CoroutineScope,
    edits: NoteStructureEdits,
    onReset: () -> Unit,
) {
    val (storedNoteStructure, storedNoteStructureValid) =
        remember(settings.tagSettingsJson, settings.galleryTagPrefixes) {
            try {
                GalleryNoteStructureCodec.decodeSettings(
                    settings.tagSettingsJson,
                    settings.galleryTagPrefixes,
                ).let { it to true }
            } catch (_: IllegalArgumentException) {
                GalleryNoteStructureCodec.decodeSettings(
                    null,
                    settings.galleryTagPrefixes,
                ) to false
            }
        }
    var noteStructureDraft by remember(
        settings.tagSettingsJson,
        settings.galleryTagPrefixes,
    ) {
        mutableStateOf(storedNoteStructure)
    }
    var noteOptionsVisible by remember { mutableStateOf(false) }
    var selectedNoteOptions by remember { mutableStateOf<GalleryNoteBlock?>(null) }
    LaunchedEffect(noteStructureDraft, storedNoteStructure) {
        edits.noteStructureSaveJob?.cancel()
        if (storedNoteStructureValid &&
            GalleryNoteStructureCodec.isValid(noteStructureDraft) &&
            noteStructureDraft != storedNoteStructure
        ) {
            edits.noteStructureSaveJob = scope.launch {
                delay(450)
                stateHolder.saveNoteStructureSettings(noteStructureDraft)
            }
        }
    }
    SettingsPanel(strings.frontmatterAliases) {
        listOf(
            strings.titleKeys to noteStructureDraft.frontmatter.titleKeys,
            strings.authorKeys to noteStructureDraft.frontmatter.authorKeys,
            strings.urlKeys to noteStructureDraft.frontmatter.urlKeys,
            strings.tagsKeys to noteStructureDraft.frontmatter.tagsKeys,
            strings.publishedKeys to noteStructureDraft.frontmatter.publishedKeys,
            strings.createdKeys to noteStructureDraft.frontmatter.createdKeys,
            strings.updatedKeys to noteStructureDraft.frontmatter.updatedKeys,
            strings.coverKeys to noteStructureDraft.frontmatter.coverKeys,
        ).forEachIndexed { index, (label, values) ->
            SettingsPanel(label) {
                SettingsEditableList(
                    title = label,
                    values = values,
                    onChange = { keys ->
                        val current = noteStructureDraft.frontmatter
                        val updated = when (index) {
                            0 -> current.copy(titleKeys = keys)
                            1 -> current.copy(authorKeys = keys)
                            2 -> current.copy(urlKeys = keys)
                            3 -> current.copy(tagsKeys = keys)
                            4 -> current.copy(publishedKeys = keys)
                            5 -> current.copy(createdKeys = keys)
                            6 -> current.copy(updatedKeys = keys)
                            else -> current.copy(coverKeys = keys)
                        }
                        val candidate = noteStructureDraft.copy(frontmatter = updated)
                        if (GalleryNoteStructureCodec.isValid(candidate)) {
                            noteStructureDraft = candidate
                            edits.noteStructureError = false
                        }
                    },
                    strings = strings,
                    isValid = { keys ->
                        val current = noteStructureDraft.frontmatter
                        val updated = when (index) {
                            0 -> current.copy(titleKeys = keys)
                            1 -> current.copy(authorKeys = keys)
                            2 -> current.copy(urlKeys = keys)
                            3 -> current.copy(tagsKeys = keys)
                            4 -> current.copy(publishedKeys = keys)
                            5 -> current.copy(createdKeys = keys)
                            6 -> current.copy(updatedKeys = keys)
                            else -> current.copy(coverKeys = keys)
                        }
                        GalleryNoteStructureCodec.isValid(
                            noteStructureDraft.copy(frontmatter = updated),
                        )
                    },
                    maxItems = 64,
                )
            }
        }
    }
    if (noteOptionsVisible) {
        AlertDialog(
            onDismissRequest = { noteOptionsVisible = false },
            title = {
                Text(selectedNoteOptions?.displayName(strings) ?: strings.frontmatterAliases)
            },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
                ) {
                    if (selectedNoteOptions in listOf(
                            GalleryNoteBlock.MEMO, GalleryNoteBlock.RELATED,
                            GalleryNoteBlock.POST_TEXT_END,
                        )
                    ) {
                        SettingsPanel(strings.detailBlockOrder) {
                            val (label, values) = when (selectedNoteOptions) {
                                GalleryNoteBlock.MEMO -> strings.memoHeadings to noteStructureDraft.memoHeadings
                                GalleryNoteBlock.RELATED -> strings.relatedHeadings to noteStructureDraft.relatedHeadings
                                else -> strings.postTextEndHeadings to noteStructureDraft.postTextEndHeadings
                            }
                            SettingsEditableList(
                                title = label,
                                values = values,
                                onChange = { headings ->
                                    noteStructureDraft = when (selectedNoteOptions) {
                                        GalleryNoteBlock.MEMO -> noteStructureDraft.copy(memoHeadings = headings)
                                        GalleryNoteBlock.RELATED -> noteStructureDraft.copy(relatedHeadings = headings)
                                        else -> noteStructureDraft.copy(postTextEndHeadings = headings)
                                    }
                                    edits.noteStructureError = false
                                },
                                strings = strings,
                                isValid = { headings ->
                                    GalleryNoteStructureCodec.isValid(
                                        when (selectedNoteOptions) {
                                            GalleryNoteBlock.MEMO -> noteStructureDraft.copy(memoHeadings = headings)
                                            GalleryNoteBlock.RELATED -> noteStructureDraft.copy(relatedHeadings = headings)
                                            else -> noteStructureDraft.copy(postTextEndHeadings = headings)
                                        },
                                    )
                                },
                                maxItems = 64,
                            )
                        }
                    }
                    if (selectedNoteOptions == GalleryNoteBlock.POST_TEXT) {
                        SettingsGroup {
                            SegmentedSettingsSwitch(
                                label = strings.includeQuotedText,
                                checked = noteStructureDraft.postTextIncludeQuote,
                                onCheckedChange = { enabled ->
                                    noteStructureDraft = noteStructureDraft.copy(postTextIncludeQuote = enabled)
                                },
                                index = 0,
                                count = 1,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { noteOptionsVisible = false }) { Text(strings.close) }
            },
        )
    }
    SettingsPanel(strings.detailBlockOrder) {
        SettingsGroup {
            noteStructureDraft.blockOrder.forEachIndexed { index, block ->
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(
                        index,
                        noteStructureDraft.blockOrder.size,
                    ),
                    colors = settingsItemColors(),
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        Icon(noteBlockIcon(block), contentDescription = null)
                    },
                    trailingContent = {
                        Row(
                            modifier = Modifier.widthIn(max = 280.dp),
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (block !in listOf(GalleryNoteBlock.AUTHOR, GalleryNoteBlock.MEDIA)) {
                                KaedeIconButton(label = strings.moveUp, onClick = {
                                    selectedNoteOptions = block
                                    noteOptionsVisible = true
                                }) { Icon(Icons.Filled.Settings, block.displayName(strings)) }
                            }
                            if (block != GalleryNoteBlock.MEDIA && block != GalleryNoteBlock.POST_TEXT_END) {
                                Switch(
                                    checked = block !in noteStructureDraft.hiddenBlocks,
                                    onCheckedChange = { visible ->
                                        noteStructureDraft = noteStructureDraft.copy(
                                            hiddenBlocks = if (visible) {
                                                noteStructureDraft.hiddenBlocks - block
                                            } else {
                                                noteStructureDraft.hiddenBlocks + block
                                            },
                                        )
                                    },
                                    modifier = Modifier.size(48.dp).semantics {
                                        contentDescription = strings.showBlock(block.displayName(strings))
                                    },
                                )
                            }
                            KaedeIconButton(
                                label = strings.moveDown,
                                onClick = {
                                    noteStructureDraft = noteStructureDraft.copy(
                                        blockOrder = noteStructureDraft.blockOrder
                                            .moveNoteBlock(index, index - 1),
                                    )
                                },
                                enabled = index > 0,
                            ) { Icon(Icons.Filled.ArrowUpward, strings.moveUp) }
                            KaedeIconButton(
                                label = strings.moveDown,
                                onClick = {
                                    noteStructureDraft = noteStructureDraft.copy(
                                        blockOrder = noteStructureDraft.blockOrder
                                            .moveNoteBlock(index, index + 1),
                                    )
                                },
                                enabled = index < noteStructureDraft.blockOrder.lastIndex,
                            ) { Icon(Icons.Filled.ArrowDownward, strings.moveDown) }
                        }
                    },
                ) { Text(block.displayName(strings)) }
            }
        }
        val noteStructureValid = GalleryNoteStructureCodec.isValid(noteStructureDraft)
        if (!storedNoteStructureValid || edits.noteStructureError || !noteStructureValid) {
            Text(
                strings.invalidNoteStructure,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        }
        SettingsPanel(strings.linkResolution) {
            SettingsGroup {
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = settingsItemColors(),
                    supportingContent = {
                        ConnectedChoiceGroup(
                            options = GalleryLinkResolution.entries,
                            selected = noteStructureDraft.linkResolution,
                            label = { resolution ->
                                when (resolution) {
                                    GalleryLinkResolution.SHORTEST_PATH -> strings.shortestPath
                                    GalleryLinkResolution.RELATIVE_PATH -> strings.relativePath
                                    GalleryLinkResolution.ABSOLUTE_PATH -> strings.absolutePath
                                }
                            },
                            iconFor = { resolution ->
                                when (resolution) {
                                    GalleryLinkResolution.SHORTEST_PATH -> Icons.Filled.LocationSearching
                                    GalleryLinkResolution.RELATIVE_PATH -> Icons.Filled.Link
                                    GalleryLinkResolution.ABSOLUTE_PATH -> Icons.Filled.FolderOpen
                                }
                            },
                            onSelect = { resolution ->
                                noteStructureDraft =
                                    noteStructureDraft.copy(linkResolution = resolution)
                            },
                        )
                    },
                ) { Text("${strings.markdownLink} / ${strings.wikiLink}") }
            }
        }
        Spacer(Modifier.height(SettingsGroupSpacing))
    SettingsGroup {
        SettingsActionItem(
            label = strings.reset,
            icon = Icons.Filled.RestartAlt,
            index = 0,
            count = 1,
            enabled = !saving,
            destructive = true,
        ) { onReset() }
    }
}

private fun List<GalleryNoteBlock>.moveNoteBlock(from: Int, to: Int): List<GalleryNoteBlock> {
    if (from !in indices || to !in indices) return this
    return toMutableList().also { blocks ->
        val block = blocks.removeAt(from)
        blocks.add(to, block)
    }
}
