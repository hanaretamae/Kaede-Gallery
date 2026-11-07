package com.hanaretamae.kaede.ui.gallery

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureCodec
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.GalleryTagCategoryCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GallerySettingsNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun exampleOpensOnItsOwnPageAndCanBeCopiedWithoutAVault() {
        var copied: String? = null
        val clipboard = object : androidx.compose.ui.platform.Clipboard {
            override suspend fun getClipEntry(): androidx.compose.ui.platform.ClipEntry? = null
            override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                copied = (clipEntry?.nativeClipEntry as? java.awt.datatransfer.Transferable)
                    ?.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
            }
        }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalClipboard provides clipboard,
            ) {
                val scope = rememberCoroutineScope()
                val holder = remember {
                    SettingsStateHolder(object : SettingsRepository {
                        override suspend fun load() = RepositoryResult.Success(GallerySettings())
                        override suspend fun save(settings: GallerySettings) = RepositoryResult.Success(Unit)
                    }, scope)
                }
                KaedeGalleryTheme(AppearanceSettings()) {
                    GallerySettingsScreen(
                        holder,
                        onClose = {},
                        strings = EnglishGallerySettingsStrings,
                        modifier = Modifier.width(SinglePaneWidth),
                    )
                }
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(EnglishGallerySettingsStrings.general)
                .fetchSemanticsNodes().isNotEmpty()
        }
        val strings = EnglishGallerySettingsStrings
        compose.onAllNodes(hasText(strings.exampleNote) and hasClickAction())[0]
            .performScrollTo().performClick()
        compose.onNode(hasText("Fictional post text", substring = true)).assertExists()
        compose.onNodeWithText(strings.copyExample).performScrollTo().performClick()
        compose.waitUntil(5_000) { copied != null }
        compose.runOnIdle {
            kotlin.test.assertEquals(
                galleryExampleMarkdown(
                    com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings(),
                    strings.exampleLanguage,
                ),
                copied,
            )
        }
    }

    @Test
    fun welcomeExampleRouteOpensDirectlyOnTheExamplePage() {
        var closed = false
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                SettingsStateHolder(object : SettingsRepository {
                    override suspend fun load() = RepositoryResult.Success(GallerySettings())
                    override suspend fun save(settings: GallerySettings) = RepositoryResult.Success(Unit)
                }, scope)
            }
            KaedeGalleryTheme(AppearanceSettings()) {
                GallerySettingsScreen(
                    holder,
                    onClose = { closed = true },
                    modifier = Modifier.width(SinglePaneWidth),
                    strings = EnglishGallerySettingsStrings,
                    openExampleOnStart = true,
                    exampleOnly = true,
                )
            }
        }
        compose.onNode(hasText("Fictional gallery note", substring = true)).assertExists()
        compose.onNodeWithContentDescription(EnglishGallerySettingsStrings.close).performClick()
        compose.runOnIdle { kotlin.test.assertTrue(closed) }
    }

    @Test
    fun sharedSettingsHolderStaysLoadedWhenSettingsPageIsLeft() {
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                SettingsStateHolder(object : SettingsRepository {
                    override suspend fun load() = RepositoryResult.Success(GallerySettings())
                    override suspend fun save(settings: GallerySettings) = RepositoryResult.Success(Unit)
                }, scope)
            }
            KaedeGalleryTheme(AppearanceSettings()) {
                GallerySettingsScreen(
                    holder,
                    onClose = {},
                    loadOnEnter = true,
                    modifier = Modifier.width(SinglePaneWidth),
                    disposeStateHolderOnExit = false,
                )
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(EnglishGallerySettingsStrings.general)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun showSettings(
        initialSettings: GallerySettings = GallerySettings(),
        onBackHandlerChanged: (((() -> Unit)?) -> Unit)? = null,
        onSaved: (GallerySettings) -> Unit = {},
        width: androidx.compose.ui.unit.Dp = SinglePaneWidth,
        vaultName: String? = null,
        onRescan: (suspend () -> RepositoryResult<*>)? = null,
    ) {
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                SettingsStateHolder(object : SettingsRepository {
                    override suspend fun load() = RepositoryResult.Success(initialSettings)
                    override suspend fun save(settings: GallerySettings): RepositoryResult<Unit> {
                        onSaved(settings)
                        return RepositoryResult.Success(Unit)
                    }
                }, scope)
            }
            KaedeGalleryTheme(AppearanceSettings()) {
                GallerySettingsScreen(
                    holder, onClose = {},
                    modifier = Modifier.width(width),
                    onImportSettings = {},
                    onExportSettings = {},
                    onBackHandlerChanged = onBackHandlerChanged,
                    vaultName = vaultName,
                    onRescan = onRescan,
                )
            }
        }
        val strings = EnglishGallerySettingsStrings
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(strings.general).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun homeOpensAppearanceAboutDataHelpPagesWithVisibleContent() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNodeWithText(strings.theme).assertDoesNotExist()
        listOf(
            strings.appearance to strings.theme,
            strings.about to "Kaede Gallery",
            strings.importExportReset to strings.reset,
            strings.helpAndUse to strings.relatedNotes,
        ).forEach { (page, content) ->
            compose.onNode(hasText(page) and hasClickAction()).performScrollTo().performClick()
            compose.onNodeWithText(content).performScrollTo().assertIsDisplayed()
            if (page == strings.about) {
                val logoFrame = compose.onNodeWithTag("AboutLogoFrame")
                    .fetchSemanticsNode().boundsInRoot
                val logo = compose.onNodeWithTag("AboutLogo")
                    .fetchSemanticsNode().boundsInRoot
                val iconInset = with(compose.density) { 8.dp.toPx() }
                assertTrue(logo.left - logoFrame.left >= iconInset - 1f)
                assertTrue(logo.top - logoFrame.top >= iconInset - 1f)
                assertTrue(logoFrame.right - logo.right >= iconInset - 1f)
                assertTrue(logoFrame.bottom - logo.bottom >= iconInset - 1f)
                val versionBadge = compose.onNodeWithTag("AboutVersionBadge")
                    .fetchSemanticsNode().boundsInRoot
                val version = compose.onNodeWithText(GalleryAppVersion)
                    .fetchSemanticsNode().boundsInRoot
                assertTrue(versionBadge.left < version.left)
                assertTrue(versionBadge.top < version.top)
                assertTrue(versionBadge.right > version.right)
                assertTrue(versionBadge.bottom > version.bottom)
                compose.onNodeWithText(strings.aboutDescription).assertIsDisplayed()
            }
            compose.onNodeWithContentDescription(strings.close).performClick()
        }
        compose.onNodeWithText(strings.general).assertIsDisplayed()
    }

    @Test
    fun backHandlerReturnsToPreviousSettingsPageBeforeLeavingSettings() {
        var backHandler: (() -> Unit)? = null
        showSettings(onBackHandlerChanged = { backHandler = it })
        val strings = EnglishGallerySettingsStrings

        compose.onNode(hasText(strings.about) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText("Kaede Gallery").assertIsDisplayed()
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNodeWithText(strings.general).assertIsDisplayed()
        compose.runOnIdle { assertNull(backHandler) }

        compose.onNode(hasText(strings.about) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNode(hasText(strings.openSourceLicenses) and hasClickAction())
            .performScrollTo().performClick()
        val appLicense = strings.licenseAppEntry
        compose.onNodeWithText(appLicense).performClick()
        compose.onNodeWithText(appLicense).assertIsDisplayed()
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNodeWithText(appLicense).assertIsDisplayed()
        // The license list returns to About, its parent page, rather than to the home page.
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNodeWithText("Kaede Gallery").assertIsDisplayed()

        // Paging and list is a General page on the home list, not an Appearance subpage.
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNode(hasText(strings.listDisplay) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.pageSize).assertIsDisplayed()
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNodeWithText(strings.general).assertIsDisplayed()
        compose.runOnIdle { assertNull(backHandler) }
    }

    @Test
    fun appearancePageNoLongerContainsPagingAndList() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.appearance) and hasClickAction()).performClick()
        compose.onNodeWithText(strings.theme).assertIsDisplayed()
        compose.onNodeWithText(strings.listDisplay).assertDoesNotExist()
    }

    @Test
    fun vaultPageShowsSelectedVaultAndRescan() {
        var rescans = 0
        showSettings(
            vaultName = "Fictional Vault",
            onRescan = {
                rescans++
                RepositoryResult.Success(Unit)
            },
        )
        val strings = EnglishGallerySettingsStrings
        compose.onNodeWithText(strings.selectedVault).assertDoesNotExist()
        // The home row for the Vault page does not repeat the Vault name.
        compose.onNodeWithText("Fictional Vault").assertDoesNotExist()
        compose.onNode(hasText(strings.vault) and hasClickAction()).performClick()
        compose.onNodeWithText(strings.selectedVault).assertIsDisplayed()
        compose.onNodeWithText("Fictional Vault").assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.rescan).performClick()
        compose.waitUntil(5_000) { rescans == 1 }
    }

    @Test
    fun expandedWidthShowsSettingsListBesideTheSelectedPage() {
        var backHandler: (() -> Unit)? = null
        showSettings(width = 1_200.dp, onBackHandlerChanged = { backHandler = it })
        val strings = EnglishGallerySettingsStrings
        val listPane = compose.onNodeWithTag("SettingsListPane").fetchSemanticsNode().boundsInRoot
        val detailPane = compose.onNodeWithTag("SettingsDetailPane").fetchSemanticsNode().boundsInRoot
        assertTrue(listPane.right <= detailPane.left)
        // The first page is shown beside the list instead of an empty detail pane.
        compose.onNodeWithText(strings.theme).assertIsDisplayed()
        assertTrue(
            compose.onNodeWithText(strings.theme).fetchSemanticsNode().boundsInRoot.left >=
                detailPane.left,
        )
        compose.runOnIdle { assertNull(backHandler) }

        compose.onNode(hasText(strings.about) and hasClickAction()).performClick()
        compose.onNodeWithText("Kaede Gallery").assertIsDisplayed()
        compose.onNodeWithText(strings.theme).assertDoesNotExist()
        // The home list stays visible, so back from a top-level page leaves settings.
        compose.runOnIdle { assertNull(backHandler) }

        compose.onNode(hasText(strings.openSourceLicenses) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.licenseAppEntry).assertIsDisplayed()
        compose.runOnIdle { assertNotNull(backHandler).invoke() }
        compose.onNodeWithText("Kaede Gallery").assertIsDisplayed()
        compose.runOnIdle { assertNull(backHandler) }
    }

    @Test
    fun predictiveBackPreviewsTheParentPageBehindTheWholeSinglePaneSubpage() {
        lateinit var progressState: androidx.compose.runtime.MutableState<Float>
        var backHandler: (() -> Unit)? = null
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                SettingsStateHolder(object : SettingsRepository {
                    override suspend fun load() = RepositoryResult.Success(GallerySettings())
                    override suspend fun save(settings: GallerySettings) =
                        RepositoryResult.Success(Unit)
                }, scope)
            }
            progressState = remember { mutableStateOf(0f) }
            KaedeGalleryTheme(AppearanceSettings()) {
                GallerySettingsScreen(
                    holder,
                    onClose = {},
                    modifier = Modifier.width(SinglePaneWidth),
                    backGestureProgress = progressState.value,
                    onBackHandlerChanged = { backHandler = it },
                )
            }
        }
        val strings = EnglishGallerySettingsStrings
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(strings.general).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText(strings.appearance) and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(strings.general).assertDoesNotExist()
        val backButton = hasContentDescription(strings.close) and hasClickAction()
        val initialPageLeft = compose.onNodeWithText(strings.theme)
            .fetchSemanticsNode().boundsInRoot.left
        val initialBackLeft = compose.onNode(backButton).fetchSemanticsNode().boundsInRoot.left

        // The home page is drawn behind while the whole subpage, top bar included, follows the
        // gesture.
        compose.runOnIdle { progressState.value = 0.5f }
        compose.waitForIdle()
        compose.onNodeWithText(strings.general).assertExists()
        assertTrue(
            compose.onNodeWithText(strings.theme).fetchSemanticsNode().boundsInRoot.left >
                initialPageLeft,
        )
        assertTrue(
            compose.onAllNodes(backButton).fetchSemanticsNodes().any {
                it.boundsInRoot.left > initialBackLeft
            },
        )

        // A cancelled gesture returns to the subpage.
        compose.runOnIdle { progressState.value = 0f }
        compose.waitForIdle()
        compose.onNodeWithText(strings.general).assertDoesNotExist()
        assertEquals(
            initialPageLeft,
            compose.onNodeWithText(strings.theme).fetchSemanticsNode().boundsInRoot.left,
        )

        // A committed gesture finishes on the home page.
        compose.runOnIdle { progressState.value = 0.5f }
        compose.waitForIdle()
        compose.runOnIdle {
            assertNotNull(backHandler).invoke()
            progressState.value = 0f
        }
        compose.waitForIdle()
        compose.onNodeWithText(strings.theme).assertDoesNotExist()
        compose.onNodeWithText(strings.general).assertIsDisplayed()
    }

    @Test
    fun noteBlockHeadingAliasesEditAndPersistAsListItems() {
        var savedSettings: GallerySettings? = null
        showSettings(onSaved = { savedSettings = it })
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.frontmatterAliases).assertIsDisplayed()
        compose.onNodeWithText(strings.titleKeys).assertIsDisplayed()
        compose.onNodeWithText("title").assertIsDisplayed()
        compose.onNodeWithText(strings.authorKeys).assertIsDisplayed()
        compose.onNodeWithText("author").assertIsDisplayed()
        compose.onNodeWithText(strings.memoBlock).performScrollTo()
        compose.onNodeWithText("${strings.markdownLink} / ${strings.wikiLink}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(strings.linkResolution).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(strings.markdownLink).assertDoesNotExist()
        compose.onNodeWithText(strings.wikiLink).assertDoesNotExist()
        compose.onNodeWithText(strings.shortestPath).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(strings.relativePath).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(strings.absolutePath).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.memoBlock).performScrollTo().performClick()
        compose.onNode(
            hasText("Memo") and hasClickAction() and hasAnyAncestor(isDialog()),
        ).performClick()
        compose.onNode(
            hasText(strings.memoHeadings) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.SetText),
        ).performTextReplacement("Fictional annotations")
        compose.onAllNodesWithText(strings.close)[0].performClick()
        compose.onAllNodesWithText(strings.close)[0].performClick()
        compose.waitUntil(5_000) {
            val settings = savedSettings ?: return@waitUntil false
            com.hanaretamae.kaede.core.settings.GalleryNoteStructureCodec.decodeSettings(
                settings.tagSettingsJson,
                settings.galleryTagPrefixes,
            ).memoHeadings.contains("Fictional annotations")
        }
    }

    @Test
    fun tappingTagColorRuleOpensItsEditor() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.tagSettings) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithTag("TagColorRule_15").performScrollTo().performClick()
        compose.onNodeWithText(strings.tagName).assertIsDisplayed()
        compose.onNodeWithText(strings.tagColor).assertIsDisplayed()
    }

    @Test
    fun noteStructureVisibilitySwitchPrecedesReorderActions() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()
        val visibility = compose.onNodeWithContentDescription(
            strings.showBlock(strings.memoBlock),
        ).performScrollTo().fetchSemanticsNode().boundsInRoot.center.x
        val moveUp = compose.onAllNodesWithContentDescription(strings.moveUp)[4]
            .fetchSemanticsNode().boundsInRoot.center.x
        compose.runOnIdle {
            kotlin.test.assertTrue(
                visibility < moveUp,
                "visibility switch ($visibility) must precede move up ($moveUp)",
            )
        }
    }

    @Test
    fun noteStructureResetActionIsSeparatedFromLinkResolutionControls() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()

        val reset = compose.onNode(hasText(strings.reset) and hasClickAction())
            .performScrollTo().fetchSemanticsNode().boundsInRoot
        val choices = compose.onNodeWithText(strings.shortestPath)
            .fetchSemanticsNode().boundsInRoot

        val minimumGap = with(compose.density) { 8.dp.toPx() }
        compose.runOnIdle {
            assertTrue(
                reset.top - choices.bottom >= minimumGap,
                "the reset action must have a visible gap below the resolution choices",
            )
        }
    }

    @Test
    fun listDisplayPageDoesNotOfferUnavailableMediaIconToggle() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.listDisplay) and hasClickAction())
            .performScrollTo().performClick()

        compose.onNodeWithText("Show an icon when media is unavailable").assertDoesNotExist()
    }

    @Test
    fun settingsPagesCanScrollToTheirLastSectionsAfterNavigation() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.detailBlockOrder).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.close).performClick()
        compose.onNode(hasText(strings.tagSettings) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.tagCategories).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun noteStructureAndTagSettingsPagesResetOnlyTheirOwnSettings() {
        val initialSettings = GallerySettings(
            appearance = AppearanceSettings(language = LanguagePreference.ENGLISH),
            pageSize = 48,
            galleryTagPrefixes = listOf("portfolio"),
            includedTagPrefixes = listOf("portfolio"),
            hiddenTagPrefixes = listOf("private"),
            tagSettingsJson = """
                {"includedPrefixes":["portfolio"],"hiddenPrefixes":["private"],
                "colors":[{"prefix":"custom","color":"#123456"}],
                "tagCategories":{"categories":[{"name":"Work","path":"work/*"}]},
                "noteStructure":{"memoHeadings":["Journal"]}}
            """.trimIndent(),
        )
        var savedSettings: GallerySettings? = null
        showSettings(initialSettings = initialSettings, onSaved = { savedSettings = it })
        val strings = EnglishGallerySettingsStrings

        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.reset).performScrollTo().performClick()
        compose.onNodeWithText(strings.resetNoteStructureMessage).assertIsDisplayed()
        compose.onNodeWithText(strings.restoreDefaults).performClick()
        compose.waitUntil(5_000) {
            savedSettings?.let {
                GalleryNoteStructureCodec.decodeSettings(
                    it.tagSettingsJson,
                    it.galleryTagPrefixes,
                ) == GalleryNoteStructureSettings(
                    galleryTagPrefixes = initialSettings.galleryTagPrefixes,
                )
            } == true
        }
        compose.runOnIdle {
            val saved = assertNotNull(savedSettings)
            assertEquals(initialSettings.pageSize, saved.pageSize)
            assertEquals(initialSettings.includedTagPrefixes, saved.includedTagPrefixes)
            assertEquals(initialSettings.hiddenTagPrefixes, saved.hiddenTagPrefixes)
            assertEquals(
                listOf("custom"),
                GalleryTagColorCodec.decodeRules(saved.tagSettingsJson)
                    .map { it.prefix },
            )
        }

        compose.onNodeWithContentDescription(strings.close).performClick()
        compose.onNode(hasText(strings.tagSettings) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.reset).performScrollTo().performClick()
        compose.onNodeWithText(strings.resetTagSettingsMessage).assertIsDisplayed()
        compose.onNodeWithText(strings.restoreDefaults).performClick()
        compose.waitUntil(5_000) {
            savedSettings?.let {
                it.galleryTagPrefixes == GallerySettings().galleryTagPrefixes &&
                    GalleryTagColorCodec.decodeRules(it.tagSettingsJson) ==
                    GalleryTagColorCodec.DEFAULT_RULES &&
                    GalleryTagCategoryCodec.decodeSettings(
                        it.tagSettingsJson,
                        japaneseDefaults = false,
                    ) == GalleryTagCategoryCodec.decodeSettings(
                        null,
                        japaneseDefaults = false,
                    )
            } == true
        }
        compose.runOnIdle {
            val saved = assertNotNull(savedSettings)
            assertEquals(initialSettings.pageSize, saved.pageSize)
            assertEquals(
                GalleryNoteStructureSettings().memoHeadings,
                GalleryNoteStructureCodec.decodeSettings(
                    saved.tagSettingsJson,
                    saved.galleryTagPrefixes,
                ).memoHeadings,
            )
        }
    }

    @Test
    fun tagSettingsPanelsAreNotShownOnNoteStructurePage() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.noteStructure) and hasClickAction())
            .performScrollTo().performClick()

        listOf(
            strings.galleryEligibility,
            strings.tagDisplayRules,
            strings.tagColors,
            strings.tagCategories,
        ).forEach { compose.onNodeWithText(it).assertDoesNotExist() }

        compose.onNodeWithText(strings.detailBlockOrder).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.close).performClick()
        compose.onNode(hasText(strings.tagSettings) and hasClickAction())
            .performScrollTo().performClick()
        listOf(
            strings.galleryEligibility,
            strings.tagDisplayRules,
            strings.hiddenTagPrefixes,
            strings.tagColors,
            strings.tagCategories,
            strings.otherCategory,
        ).forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun tagPrefixesCanBeAddedAndRemovedThroughValidatedListEditor() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.tagSettings) and hasClickAction()).performScrollTo().performClick()
        compose.onAllNodesWithText("source/art")[0].assertIsDisplayed()
        compose.onAllNodesWithText(strings.addItem, substring = false)[0]
            .performScrollTo().performClick()
        compose.onNode(
            hasText(strings.galleryTagPrefixes) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetText),
        ).performTextReplacement("source/fictional")
        compose.onNodeWithText(strings.close).performClick()
        compose.onNodeWithText("source/fictional").assertIsDisplayed()
        compose.onNodeWithContentDescription("${strings.removeItem}: source/fictional").performClick()
        compose.onNodeWithText("source/fictional").assertDoesNotExist()
    }

    @Test
    fun tagColorsUseSeparateEditableNameAndColorFields() {
        showSettings()
        val strings = EnglishGallerySettingsStrings
        compose.onNode(hasText(strings.tagSettings) and hasClickAction())
            .performScrollTo().performClick()
        compose.onNodeWithContentDescription("${strings.editItem}: source/gender/female")
            .performScrollTo().performClick()
        compose.onNodeWithText(strings.tagName).assertIsDisplayed()
        compose.onNode(
            hasText(strings.tagColor) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.SetText),
        ).assertIsDisplayed()
        compose.onNodeWithText(strings.chooseTagColor).assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.chooseTagColor).assertIsDisplayed()
        compose.onNodeWithContentDescription("#EF5350").assertDoesNotExist()
        compose.onNodeWithText(strings.close).performClick()
    }
}

/** Narrower than [SettingsTwoPaneMinWidth], so settings use the single-pane layout. */
private val SinglePaneWidth = 480.dp
