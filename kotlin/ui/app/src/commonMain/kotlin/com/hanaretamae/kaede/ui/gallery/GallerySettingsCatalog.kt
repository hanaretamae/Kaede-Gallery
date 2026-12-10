@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Label
import androidx.compose.ui.semantics.heading
import com.hanaretamae.kaede.core.settings.GalleryNoteBlock

internal data class GalleryLicenseDocument(
    val title: String,
    val assetPath: String,
)

internal fun galleryLicenseDocuments(strings: GallerySettingsStrings): List<GalleryLicenseDocument> =
    listOf(
        GalleryLicenseDocument(
            title = strings.licenseAppEntry,
            assetPath = "licenses/Kaede-Gallery-MIT.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseNoticesEntry,
            assetPath = "licenses/THIRD_PARTY_NOTICES.md",
        ),
        GalleryLicenseDocument(
            title = strings.licenseRuntimeEntry,
            assetPath = "licenses/Runtime-LICENSES.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseApacheEntry,
            assetPath = "licenses/Apache-2.0.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseMaterialKolorEntry,
            assetPath = "licenses/MaterialKolor-MIT.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseComposeMediaPlayerEntry,
            assetPath = "licenses/ComposeMediaPlayer-MIT.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseFileKitEntry,
            assetPath = "licenses/FileKit-MIT.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseOxiktEntry,
            assetPath = "licenses/MPL-2.0.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseGoogleSansFlexEntry,
            assetPath = "licenses/GoogleSansFlex-OFL.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseJnaEntry,
            assetPath = "licenses/LGPL-2.1.txt",
        ),
        GalleryLicenseDocument(
            title = strings.licenseRustEntry,
            assetPath = "licenses/RUST-DEPENDENCY-LICENSES.txt",
        ),
    )
internal data class GalleryHelpEntry(
    val title: String,
    val body: String,
    val icon: ImageVector,
)

internal data class GalleryHelpSection(
    val heading: String,
    val entries: List<GalleryHelpEntry>,
)

internal fun galleryHelpSections(strings: GallerySettingsStrings): List<GalleryHelpSection> =
    listOf(
        GalleryHelpSection(
            strings.helpSearchSection,
            listOf(
                GalleryHelpEntry(
                    strings.searchAndFiltering,
                    strings.searchAndFilteringHelp,
                    Icons.Filled.Search,
                ),
            ),
        ),
        GalleryHelpSection(
            strings.helpGallerySection,
            listOf(
                GalleryHelpEntry(
                    strings.galleryEligibility,
                    strings.galleryTagPrefixesHelp,
                    Icons.Filled.Search,
                ),
            ),
        ),
        GalleryHelpSection(
            strings.helpTagsSection,
            listOf(
                GalleryHelpEntry(
                    strings.tagDisplayRules,
                    strings.tagDisplayRulesHelp,
                    Icons.AutoMirrored.Filled.Label,
                ),
                GalleryHelpEntry(
                    strings.tagColors,
                    strings.tagColorsHelp,
                    Icons.AutoMirrored.Filled.Label,
                ),
                GalleryHelpEntry(
                    strings.tagCategories,
                    strings.tagCategoriesHelp,
                    Icons.AutoMirrored.Filled.Label,
                ),
            ),
        ),
        GalleryHelpSection(
            strings.helpNotesSection,
            listOf(
                GalleryHelpEntry(
                    strings.relatedNotes,
                    strings.relatedNotesHelp,
                    Icons.AutoMirrored.Filled.Label,
                ),
                GalleryHelpEntry(
                    strings.noteStructure,
                    strings.noteStructureUsageHelp,
                    Icons.Filled.AccountTree,
                ),
            ),
        ),
        GalleryHelpSection(
            strings.helpNoteSectionsSection,
            GalleryNoteBlock.entries.map { block ->
                GalleryHelpEntry(
                    block.displayName(strings),
                    strings.noteBlockHelp(block),
                    noteBlockIcon(block),
                )
            },
        ),
    )
