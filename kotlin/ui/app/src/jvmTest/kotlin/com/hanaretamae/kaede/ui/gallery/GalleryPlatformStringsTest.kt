package com.hanaretamae.kaede.ui.gallery

import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.settings.LanguagePreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GalleryPlatformStringsTest {
    private fun GalleryPlatformStrings.messages(): Map<String, String> =
        GalleryPlatformStrings::class.java.declaredFields
            .filter { it.type == String::class.java }
            .associate { field ->
                field.isAccessible = true
                field.name to field.get(this) as String
            }

    @Test
    fun everyPlatformMessageIsTranslated() {
        val english = EnglishGalleryPlatformStrings.messages()
        val japanese = JapaneseGalleryPlatformStrings.messages()
        assertEquals(english.keys, japanese.keys)
        assertTrue(english.isNotEmpty())
        english.forEach { (name, text) ->
            val translated = japanese.getValue(name)
            assertTrue(text.isNotBlank(), name)
            assertTrue(translated.isNotBlank(), name)
            assertNotEquals(text, translated, name)
            assertTrue(translated.any { it in '぀'..'ヿ' || it in '一'..'鿿' }, name)
        }
    }

    @Test
    fun repositoryErrorsHaveDistinctMessages() {
        listOf(EnglishGalleryPlatformStrings, JapaneseGalleryPlatformStrings).forEach { strings ->
            val messages = RepositoryError.entries.map(strings::repositoryError)
            assertEquals(messages.size, messages.toSet().size)
        }
    }

    @Test
    fun resolvesTheSystemLanguage() {
        assertSame(
            JapaneseGalleryPlatformStrings,
            galleryPlatformStrings(LanguagePreference.SYSTEM, LanguagePreference.JAPANESE),
        )
        assertSame(
            EnglishGalleryPlatformStrings,
            galleryPlatformStrings(LanguagePreference.SYSTEM, LanguagePreference.ENGLISH),
        )
        assertSame(
            EnglishGalleryPlatformStrings,
            galleryPlatformStrings(LanguagePreference.ENGLISH, LanguagePreference.JAPANESE),
        )
        assertSame(
            JapaneseGalleryPlatformStrings,
            galleryPlatformStrings(LanguagePreference.JAPANESE, LanguagePreference.ENGLISH),
        )
    }
}
