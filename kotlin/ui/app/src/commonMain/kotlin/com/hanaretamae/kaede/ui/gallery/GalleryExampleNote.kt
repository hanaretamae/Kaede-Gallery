@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings
import com.hanaretamae.kaede.core.settings.GalleryNoteBlock
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import kotlinx.coroutines.launch

@Composable
internal fun GalleryExampleNotePage(
    structure: GalleryNoteStructureSettings = GalleryNoteStructureSettings(),
    strings: GallerySettingsStrings = if (
        platformSystemLanguagePreference() == LanguagePreference.JAPANESE
    ) JapaneseGallerySettingsStrings else EnglishGallerySettingsStrings,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val markdown = remember(structure, strings.exampleLanguage) {
        galleryExampleMarkdown(structure, strings.exampleLanguage)
    }
    Column(verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceBright,
            border = BorderStroke(
                1.dp,
                exampleNoteFrameBorderColor(MaterialTheme.colorScheme),
            ),
        ) {
            SelectionContainer {
                Text(
                    markdown,
                    modifier = Modifier.padding(16.dp).heightIn(max = 640.dp)
                        .verticalScroll(rememberScrollState()),
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { coroutineScope.launch { clipboard.setClipEntry(plainTextClipEntry(markdown)) } },
            ) { Text(strings.copyExample) }
        }
    }
}
internal fun galleryExampleMarkdown(
    structure: GalleryNoteStructureSettings,
    language: LanguagePreference = LanguagePreference.ENGLISH,
): String = buildString {
    val japanese = language == LanguagePreference.JAPANESE
    val title = if (japanese) "架空のギャラリーノート" else "Fictional gallery note"
    val author = if (japanese) "架空の作者" else "Fictional author"
    val heading = if (japanese) "見出し" else "Heading"
    val postText = if (japanese) "架空の投稿文" else "Fictional post text"
    val quotation = if (japanese) "架空の引用" else "Fictional quotation"
    val relatedNote = if (japanese) "架空の関連ノート" else "fictional-related-note"
    val memo = if (japanese) "架空のメモ" else "Fictional memo"
    val defaultStructure = GalleryNoteStructureSettings()

    fun headingAlias(
        aliases: List<String>,
        defaults: List<String>,
        localizedDefault: String,
    ): String? =
        if (aliases == defaults) localizedDefault else aliases.firstOrNull()

    val postTextEndHeading = headingAlias(
        structure.postTextEndHeadings,
        defaultStructure.postTextEndHeadings,
        if (japanese) "文書" else "Document",
    )
    val relatedHeading = headingAlias(
        structure.relatedHeadings,
        defaultStructure.relatedHeadings,
        if (japanese) "関連" else "Related",
    )
    val memoHeading = headingAlias(
        structure.memoHeadings,
        defaultStructure.memoHeadings,
        if (japanese) "覚書" else "Memo",
    )

    fun yamlScalar(value: String): String {
        val lowercase = value.lowercase()
        val plain = value.isNotEmpty() &&
            value == value.trim() &&
            value.first() !in "-?:,[]{}#&*!|>'\"%@`" &&
            !value.startsWith("---") &&
            !value.startsWith("...") &&
            !value.contains(": ") &&
            !value.contains(" #") &&
            '\n' !in value && '\r' !in value && '\t' !in value &&
            lowercase !in setOf("null", "~", "true", "false", "yes", "no", "on", "off")
        if (plain) return value
        val escaped = value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        return "\"$escaped\""
    }

    fun field(keys: List<String>, value: String) {
        keys.firstOrNull()?.let { key ->
            appendLine("${yamlScalar(key)}: ${yamlScalar(value)}")
        }
    }

    appendLine("---")
    field(structure.frontmatter.titleKeys, title)
    structure.frontmatter.authorKeys.firstOrNull()?.let { key ->
        appendLine("${yamlScalar(key)}:")
        appendLine("  - ${yamlScalar(author)}")
    }
    field(structure.frontmatter.urlKeys, "https://example.invalid/post")
    structure.frontmatter.tagsKeys.firstOrNull()?.let { key ->
        if (structure.galleryTagPrefixes.isEmpty()) {
            appendLine("${yamlScalar(key)}: []")
        } else {
            appendLine("${yamlScalar(key)}:")
            structure.galleryTagPrefixes.forEach { prefix ->
                appendLine("  - ${yamlScalar(prefix)}")
            }
        }
    }
    field(structure.frontmatter.publishedKeys, "2026-01-01T00:00:00")
    field(structure.frontmatter.createdKeys, "2026-01-01T00:00:00")
    field(structure.frontmatter.updatedKeys, "2026-01-02T00:00:00")
    field(structure.frontmatter.coverKeys, "media/fictional-image.png")
    appendLine("---")
    appendLine()
    appendLine("# $heading")
    structure.blockOrder.forEach { block ->
        appendLine()
        when (block) {
            GalleryNoteBlock.AUTHOR ->
                appendLine("[$author](https://example.invalid/author)")
            GalleryNoteBlock.MEDIA -> appendLine("![[media/fictional-image.png]]")
            GalleryNoteBlock.POST_TEXT -> {
                appendLine(postText)
                if (structure.postTextIncludeQuote) appendLine("> $quotation")
            }
            GalleryNoteBlock.POST_TEXT_END ->
                postTextEndHeading?.let { appendLine("# $it") }
            GalleryNoteBlock.RELATED -> relatedHeading?.let {
                appendLine("## $it")
                appendLine()
                appendLine("- [[$relatedNote]]")
            }
            GalleryNoteBlock.MEMO -> memoHeading?.let {
                appendLine("## $it")
                appendLine()
                appendLine("- $memo")
            }
        }
    }
}
