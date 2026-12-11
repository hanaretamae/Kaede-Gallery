package com.hanaretamae.kaede.core.settings

import android.content.Context
import android.content.SharedPreferences
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidSettingsRepository(context: Context) : SettingsRepository {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override suspend fun load(): RepositoryResult<GallerySettings> = withContext(Dispatchers.IO) {
        try {
            GallerySettingsStorage.read(PreferencesReader(preferences))
                ?.let { RepositoryResult.Success(it) }
                ?: RepositoryResult.Failure(RepositoryError.OPERATION_FAILED)
        } catch (_: ClassCastException) {
            RepositoryResult.Failure(RepositoryError.OPERATION_FAILED)
        } catch (_: SecurityException) {
            RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
        }
    }

    override suspend fun save(settings: GallerySettings): RepositoryResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val editor = preferences.edit()
                GallerySettingsStorage.write(settings, EditorWriter(editor))
                if (editor.commit()) {
                    RepositoryResult.Success(Unit)
                } else {
                    RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
                }
            } catch (_: SecurityException) {
                RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)
            }
        }

    /** A value stored with another type makes the getters throw [ClassCastException]. */
    private class PreferencesReader(
        private val preferences: SharedPreferences,
    ) : GallerySettingsStorage.Reader {
        override fun string(key: String): String? = preferences.getString(key, null)

        override fun boolean(key: String): Boolean? =
            if (preferences.contains(key)) preferences.getBoolean(key, false) else null

        override fun int(key: String): Int? =
            if (preferences.contains(key)) preferences.getInt(key, 0) else null
    }

    private class EditorWriter(
        private val editor: SharedPreferences.Editor,
    ) : GallerySettingsStorage.Writer {
        override fun putString(key: String, value: String) {
            editor.putString(key, value)
        }

        override fun putBoolean(key: String, value: Boolean) {
            editor.putBoolean(key, value)
        }

        override fun putInt(key: String, value: Int) {
            editor.putInt(key, value)
        }

        override fun remove(key: String) {
            editor.remove(key)
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "kaede_gallery_settings"
    }
}
