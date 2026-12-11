package com.hanaretamae.kaede.core.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class GallerySettingsStorageTest {
    @Test
    fun emptyStoreReadsDefaults() {
        assertEquals(GallerySettings(), GallerySettingsStorage.read(MapStore()))
    }

    @Test
    fun writtenSettingsReadBack() {
        val settings = GallerySettings(
            appearance = AppearanceSettings(
                theme = ThemePreference.DARK,
                language = LanguagePreference.ENGLISH,
                useSystemColor = false,
                pureBlack = true,
                font = FontPreference.GOOGLE_SANS_FLEX,
            ),
            pageSize = GallerySettings.MIN_PAGE_SIZE,
            fixedColumnCount = GallerySettings.MAX_FIXED_COLUMN_COUNT,
            galleryTagPrefixes = listOf("fictional/"),
            includedTagPrefixes = listOf("fictional/shown/"),
            hiddenTagPrefixes = listOf("fictional/hidden/"),
            showMissingMediaIcon = true,
            showLoadedRange = false,
            showTilePosition = true,
            showCounts = false,
            tagSettingsJson = "{}",
        )
        val store = MapStore()

        GallerySettingsStorage.write(settings, store)

        assertEquals(settings, GallerySettingsStorage.read(store))
    }

    @Test
    fun legacyTagSettingsAreReadAndRemovedOnSave() {
        val store = MapStore(mutableMapOf("flutter_tag_settings_json" to "{\"legacy\":true}"))

        assertEquals("{\"legacy\":true}", GallerySettingsStorage.read(store)?.tagSettingsJson)

        GallerySettingsStorage.write(GallerySettings(), store)
        assertFalse("flutter_tag_settings_json" in store.values)
        assertFalse("tag_settings_json" in store.values)
    }

    @Test
    fun invalidValuesAreRejected() {
        listOf(
            "theme" to "PURPLE",
            "language" to "KLINGON",
            "font" to "COMIC",
            "page_size" to (GallerySettings.MAX_PAGE_SIZE + 1),
            "fixed_column_count" to (GallerySettings.MAX_FIXED_COLUMN_COUNT + 1),
            "show_counts" to "yes",
            "tag_settings_json" to "x".repeat(SettingsTransferCodec.MAX_BYTES),
        ).forEach { (key, value) ->
            assertNull(GallerySettingsStorage.read(MapStore(mutableMapOf(key to value))), key)
        }
    }

    /** Stores typed values and rejects a value read with another type, like the platform stores. */
    private class MapStore(
        val values: MutableMap<String, Any> = mutableMapOf(),
    ) : GallerySettingsStorage.Reader, GallerySettingsStorage.Writer {
        override fun string(key: String): String? = typed(key)
        override fun boolean(key: String): Boolean? = typed(key)
        override fun int(key: String): Int? = typed(key)

        private inline fun <reified T> typed(key: String): T? = when (val value = values[key]) {
            null -> null
            is T -> value
            else -> throw IllegalArgumentException("wrong type")
        }

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun putBoolean(key: String, value: Boolean) {
            values[key] = value
        }

        override fun putInt(key: String, value: Int) {
            values[key] = value
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }
}
