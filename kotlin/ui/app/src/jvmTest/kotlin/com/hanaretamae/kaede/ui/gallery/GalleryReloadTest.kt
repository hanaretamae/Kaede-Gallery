package com.hanaretamae.kaede.ui.gallery

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.hanaretamae.kaede.core.model.GalleryCategory
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class GalleryReloadTest {
    @get:Rule
    val compose = createComposeRule()

    private val repository = object : GalleryRepository {
        override suspend fun queryPage(query: GalleryQuery) =
            RepositoryResult.Success(GalleryPage(emptyList(), 0, 0))
        override suspend fun categories(query: GalleryQuery) =
            RepositoryResult.Success(emptyList<GalleryCategory>())
        override suspend fun noteDetail(noteId: NoteId, safContent: ByteArray?) =
            RepositoryResult.Success<GalleryNoteDetail?>(null)
        override suspend fun notePath(noteId: NoteId) = RepositoryResult.Success<String?>(null)
        override suspend fun mediaLocation(mediaId: MediaId) = RepositoryResult.Success<String?>(null)
        override suspend fun thumbnail(mediaId: MediaId, size: Int) =
            RepositoryResult.Success<ByteArray?>(null)
    }

    @Test
    fun reloadShowsProgressUntilTheVaultRescanFinishes() {
        var rescans = 0
        val finish = CompletableDeferred<Unit>()
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember { GalleryStateHolder(repository, scope) }
            KaedeGalleryTheme(AppearanceSettings()) {
                GalleryScreen(
                    holder,
                    onEntrySelected = {},
                    onSettings = {},
                    onRescan = {
                        rescans++
                        finish.await()
                        RepositoryResult.Success(Unit)
                    },
                )
            }
        }
        val strings = EnglishGalleryStrings
        compose.onNodeWithContentDescription(strings.reload).performClick()
        compose.waitUntil(5_000) { rescans == 1 }
        compose.onNodeWithContentDescription(strings.reloading).assertExists()
        compose.onNodeWithContentDescription(strings.reload).assertDoesNotExist()

        finish.complete(Unit)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(strings.reload).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(strings.reloading).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, rescans) }
    }
}
