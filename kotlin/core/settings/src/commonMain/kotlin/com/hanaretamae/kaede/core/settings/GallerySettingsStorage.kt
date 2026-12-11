package com.hanaretamae.kaede.core.settings

/**
 * The key-value layout of persisted [GallerySettings], shared by the platform stores (Android
 * shared preferences and the desktop properties file) so that both use the same keys, defaults,
 * and validation.
 */
object GallerySettingsStorage {
    /**
     * Reads stored values. Each function returns null when [key] is absent and throws
     * [IllegalArgumentException] when the stored value has the wrong form.
     */
    interface Reader {
        fun string(key: String): String?
        fun boolean(key: String): Boolean?
        fun int(key: String): Int?
    }

    /** Writes values into a platform store. */
    interface Writer {
        fun putString(key: String, value: String)
        fun putBoolean(key: String, value: Boolean)
        fun putInt(key: String, value: Int)
        fun remove(key: String)
    }

    /**
     * Returns the stored settings, using the defaults for absent keys, or null when a stored
     * value is malformed or out of range.
     */
    fun read(reader: Reader): GallerySettings? = try {
        decode(reader)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun write(settings: GallerySettings, writer: Writer) {
        writer.putString(KEY_THEME, settings.appearance.theme.name)
        writer.putString(KEY_LANGUAGE, settings.appearance.language.name)
        writer.putBoolean(KEY_SYSTEM_COLOR, settings.appearance.useSystemColor)
        writer.putBoolean(KEY_PURE_BLACK, settings.appearance.pureBlack)
        writer.putString(KEY_FONT, settings.appearance.font.name)
        writer.putInt(KEY_PAGE_SIZE, settings.pageSize)
        writer.putInt(KEY_FIXED_COLUMN_COUNT, settings.fixedColumnCount)
        writer.putString(
            KEY_GALLERY_TAG_PREFIXES,
            GalleryTagPrefixesCodec.encodeStorage(settings.galleryTagPrefixes),
        )
        writer.putString(
            KEY_INCLUDED_TAG_PREFIXES,
            GalleryTagDisplayPrefixesCodec.encodeStorage(settings.includedTagPrefixes),
        )
        writer.putString(
            KEY_HIDDEN_TAG_PREFIXES,
            GalleryTagDisplayPrefixesCodec.encodeStorage(settings.hiddenTagPrefixes),
        )
        writer.putBoolean(KEY_MISSING_MEDIA_ICON, settings.showMissingMediaIcon)
        writer.putBoolean(KEY_SHOW_RANGE, settings.showLoadedRange)
        writer.putBoolean(KEY_TILE_POSITION, settings.showTilePosition)
        writer.putBoolean(KEY_SHOW_COUNTS, settings.showCounts)
        writer.putString(
            KEY_SAVED_SEARCHES,
            SavedGallerySearchCodec.encodeStorage(settings.savedSearches),
        )
        writer.remove(KEY_LEGACY_TAG_SETTINGS)
        val tagSettings = settings.tagSettingsJson
        if (tagSettings == null) {
            writer.remove(KEY_TAG_SETTINGS)
        } else {
            writer.putString(KEY_TAG_SETTINGS, tagSettings)
        }
    }

    private fun decode(reader: Reader): GallerySettings? {
        val defaults = GallerySettings()
        val theme = reader.enumValue(KEY_THEME, defaults.appearance.theme, ThemePreference.entries)
            ?: return null
        val language = reader.enumValue(
            KEY_LANGUAGE,
            defaults.appearance.language,
            LanguagePreference.entries,
        ) ?: return null
        val font = reader.enumValue(KEY_FONT, defaults.appearance.font, FontPreference.entries)
            ?: return null
        val pageSize = reader.int(KEY_PAGE_SIZE) ?: defaults.pageSize
        if (pageSize !in GallerySettings.MIN_PAGE_SIZE..GallerySettings.MAX_PAGE_SIZE) {
            return null
        }
        val fixedColumnCount = reader.int(KEY_FIXED_COLUMN_COUNT) ?: defaults.fixedColumnCount
        if (
            fixedColumnCount != 0 &&
            fixedColumnCount !in
            GallerySettings.MIN_FIXED_COLUMN_COUNT..GallerySettings.MAX_FIXED_COLUMN_COUNT
        ) {
            return null
        }
        val galleryTagPrefixes = reader.string(KEY_GALLERY_TAG_PREFIXES)
            ?.let { GalleryTagPrefixesCodec.decodeStorage(it) ?: return null }
            ?: defaults.galleryTagPrefixes
        val includedTagPrefixes = reader.string(KEY_INCLUDED_TAG_PREFIXES)
            ?.let { GalleryTagDisplayPrefixesCodec.decodeStorage(it) ?: return null }
            ?: defaults.includedTagPrefixes
        val hiddenTagPrefixes = reader.string(KEY_HIDDEN_TAG_PREFIXES)
            ?.let { GalleryTagDisplayPrefixesCodec.decodeStorage(it) ?: return null }
            ?: defaults.hiddenTagPrefixes
        // Settings saved before 2.4.0 use the legacy key; saving rewrites the new one.
        val tagSettingsJson = reader.string(KEY_TAG_SETTINGS)
            ?: reader.string(KEY_LEGACY_TAG_SETTINGS)
        if (
            tagSettingsJson != null &&
            tagSettingsJson.encodeToByteArray().size > SettingsTransferCodec.MAX_BYTES - 1024
        ) {
            return null
        }
        val savedSearches = reader.string(KEY_SAVED_SEARCHES)
            ?.let { SavedGallerySearchCodec.decodeStorage(it) ?: return null }
            ?: defaults.savedSearches
        return GallerySettings(
            appearance = AppearanceSettings(
                theme = theme,
                language = language,
                useSystemColor = reader.boolean(KEY_SYSTEM_COLOR)
                    ?: defaults.appearance.useSystemColor,
                pureBlack = reader.boolean(KEY_PURE_BLACK) ?: defaults.appearance.pureBlack,
                font = font,
            ),
            pageSize = pageSize,
            fixedColumnCount = fixedColumnCount,
            galleryTagPrefixes = galleryTagPrefixes,
            includedTagPrefixes = includedTagPrefixes,
            hiddenTagPrefixes = hiddenTagPrefixes,
            showMissingMediaIcon = reader.boolean(KEY_MISSING_MEDIA_ICON)
                ?: defaults.showMissingMediaIcon,
            showLoadedRange = reader.boolean(KEY_SHOW_RANGE) ?: defaults.showLoadedRange,
            showTilePosition = reader.boolean(KEY_TILE_POSITION) ?: defaults.showTilePosition,
            showCounts = reader.boolean(KEY_SHOW_COUNTS) ?: defaults.showCounts,
            tagSettingsJson = tagSettingsJson,
            savedSearches = savedSearches,
        )
    }

    /** Returns [default] when [key] is absent, or null when the stored name is unknown. */
    private fun <T : Enum<T>> Reader.enumValue(key: String, default: T, entries: List<T>): T? {
        val stored = string(key) ?: return default
        return entries.firstOrNull { it.name == stored }
    }

    private const val KEY_THEME = "theme"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_SYSTEM_COLOR = "use_system_color"
    private const val KEY_PURE_BLACK = "pure_black"
    private const val KEY_FONT = "font"
    private const val KEY_PAGE_SIZE = "page_size"
    private const val KEY_FIXED_COLUMN_COUNT = "fixed_column_count"
    private const val KEY_GALLERY_TAG_PREFIXES = "gallery_tag_prefixes"
    private const val KEY_INCLUDED_TAG_PREFIXES = "included_tag_prefixes"
    private const val KEY_HIDDEN_TAG_PREFIXES = "hidden_tag_prefixes"
    private const val KEY_MISSING_MEDIA_ICON = "show_missing_media_icon"
    private const val KEY_SHOW_RANGE = "show_loaded_range"
    private const val KEY_TILE_POSITION = "show_tile_position"
    private const val KEY_SHOW_COUNTS = "show_counts"
    private const val KEY_TAG_SETTINGS = "tag_settings_json"
    private const val KEY_LEGACY_TAG_SETTINGS = "flutter_tag_settings_json"
    private const val KEY_SAVED_SEARCHES = "saved_searches"
}
