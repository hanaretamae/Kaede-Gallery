package com.hanaretamae.kaede.android

import android.content.res.AssetManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.NoteSummary
import com.hanaretamae.kaede.core.repository.GallerySessionHandle
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.rust.RustGallerySessionRepository
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the packaged Android Rust library against a disposable copy of the
 * fictional `testdata/dummy-vault` fixture. SAF enumeration is not covered.
 */
@RunWith(AndroidJUnit4::class)
class RustFixtureVaultTest {
    private lateinit var workDirectory: File

    @Before
    fun copyFixture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        workDirectory = File(instrumentation.targetContext.cacheDir, "rust-fixture-test")
        workDirectory.deleteRecursively()
        copyAssetTree(instrumentation.context.assets, FIXTURE, File(workDirectory, "vault"))
    }

    @After
    fun deleteFixture() {
        workDirectory.deleteRecursively()
    }

    @Test
    fun scansFixtureAndReadsNoteDetail() = runBlocking {
        val vault = File(workDirectory, "vault")
        val privateData = File(workDirectory, "private").apply { mkdirs() }
        File(privateData, "tag-settings.json").writeText(
            """{"noteStructure":{"galleryTagPrefixes":["source/"]}}""",
        )

        val opened = RustGallerySessionRepository().openFilesystem(
            privateDataDirectory = privateData.path,
            vaultPath = vault.path,
            indexPath = File(privateData, "index.sqlite").path,
            thumbnailCachePath = File(privateData, "thumbnails").path,
            performScan = true,
        )
        val handle = (opened as? RepositoryResult.Success<GallerySessionHandle>)?.value
        assertNotNull("Opening the fixture failed: $opened", handle)
        try {
            assertEquals(12L, handle!!.initialScan.notesIndexed)
            assertEquals(1L, handle.initialScan.warnings)

            val page = (handle.gallery.queryPage(GalleryQuery(pageSize = 100))
                as RepositoryResult.Success<GalleryPage>).value
            assertEquals(12L, page.totalCount)
            val note = page.entries.filterIsInstance<NoteSummary>()
                .single { it.path == "note-000000.md" }

            val detail = (handle.gallery.noteDetail(note.id)
                as RepositoryResult.Success<GalleryNoteDetail?>).value
            assertNotNull(detail)
            assertEquals("Fictional note 000000", detail!!.title)
            assertEquals("Synthetic test content only.", detail.bodyText)
            assertTrue(detail.media.single().exists)
        } finally {
            handle!!.close()
        }
    }

    private fun copyAssetTree(assets: AssetManager, assetPath: String, target: File) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        target.mkdirs()
        children.forEach { child -> copyAssetTree(assets, "$assetPath/$child", File(target, child)) }
    }

    private companion object {
        const val FIXTURE = "dummy-vault"
    }
}
