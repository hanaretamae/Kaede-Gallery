package com.hanaretamae.kaede.desktop

import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.ThemePreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopStartupStateTest {
    @Test
    fun systemThemeFollowsTheHostAndDefaultsToLight() {
        assertEquals(true, desktopDarkTheme(ThemePreference.SYSTEM, systemDarkTheme = true))
        assertEquals(false, desktopDarkTheme(ThemePreference.SYSTEM, systemDarkTheme = false))
        assertEquals(false, desktopDarkTheme(ThemePreference.SYSTEM, systemDarkTheme = null))
        assertEquals(true, desktopDarkTheme(ThemePreference.DARK, systemDarkTheme = false))
        assertEquals(false, desktopDarkTheme(ThemePreference.LIGHT, systemDarkTheme = true))
    }

    @Test
    fun startupBackgroundIsDarkForADarkSystemTheme() {
        val background = desktopStartupBackground(
            DesktopStartupState(systemAppearance = DesktopSystemAppearance(darkTheme = true)),
        )

        assertTrue(background.luminance() < 0.2, "background $background is not dark")
    }

    @Test
    fun startupBackgroundIsLightForASavedLightTheme() {
        val background = desktopStartupBackground(
            DesktopStartupState(
                systemAppearance = DesktopSystemAppearance(darkTheme = true),
                appearance = AppearanceSettings(theme = ThemePreference.LIGHT),
            ),
        )

        assertTrue(background.luminance() > 0.8, "background $background is not light")
    }

    @Test
    fun startupBackgroundIsBlackForPureBlackDarkTheme() {
        val background = desktopStartupBackground(
            DesktopStartupState(
                appearance = AppearanceSettings(theme = ThemePreference.DARK, pureBlack = true),
            ),
        )

        assertEquals(java.awt.Color.BLACK, background)
    }

    @Test
    fun startupStateUsesSavedAppearanceAndFallsBackToDefaults() {
        val saved = AppearanceSettings(theme = ThemePreference.DARK)
        val loaded = readDesktopStartupState(
            FixedSettingsRepository(RepositoryResult.Success(GallerySettings(appearance = saved))),
        )
        val failed = readDesktopStartupState(
            FixedSettingsRepository(RepositoryResult.Failure(RepositoryError.STORAGE_UNAVAILABLE)),
        )

        assertEquals(saved, loaded.appearance)
        assertEquals(AppearanceSettings(), failed.appearance)
    }

    private fun java.awt.Color.luminance(): Double =
        (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0

    private class FixedSettingsRepository(
        private val result: RepositoryResult<GallerySettings>,
    ) : SettingsRepository {
        override suspend fun load(): RepositoryResult<GallerySettings> = result

        override suspend fun save(settings: GallerySettings): RepositoryResult<Unit> =
            RepositoryResult.Success(Unit)
    }
}
