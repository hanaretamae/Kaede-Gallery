package com.hanaretamae.kaede.android

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AndroidSettingsRepository
import com.hanaretamae.kaede.core.settings.GallerySettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Settings saved before 2.4.0 store tag settings under a legacy preference key. */
@RunWith(AndroidJUnit4::class)
class SettingsMigrationTest {
    private lateinit var context: Context
    private lateinit var preferences: SharedPreferences

    @Before
    fun clearPreferences() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        assertTrue(preferences.edit().clear().commit())
    }

    @After
    fun removePreferences() {
        preferences.edit().clear().commit()
    }

    @Test
    fun readsLegacyTagSettingsKeyAndRewritesItUnderTheCurrentKey() = runBlocking {
        assertTrue(preferences.edit().putString(LEGACY_KEY, TAG_SETTINGS).commit())
        val repository = AndroidSettingsRepository(context)

        val loaded = (repository.load() as RepositoryResult.Success<GallerySettings>).value
        assertEquals(TAG_SETTINGS, loaded.tagSettingsJson)

        assertTrue(repository.save(loaded) is RepositoryResult.Success<*>)
        assertEquals(TAG_SETTINGS, preferences.getString(CURRENT_KEY, null))
        assertFalse(preferences.contains(LEGACY_KEY))
        val reloaded = (repository.load() as RepositoryResult.Success<GallerySettings>).value
        assertEquals(TAG_SETTINGS, reloaded.tagSettingsJson)
    }

    private companion object {
        const val PREFERENCES_NAME = "kaede_gallery_settings"
        const val LEGACY_KEY = "flutter_tag_settings_json"
        const val CURRENT_KEY = "tag_settings_json"
        const val TAG_SETTINGS = """{"includedPrefixes":["source"],"hiddenPrefixes":[],"colors":[]}"""
    }
}
