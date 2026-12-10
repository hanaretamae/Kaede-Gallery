package com.hanaretamae.kaede.desktop

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/**
 * Appearance known before the window opens, so the first frame already uses the saved
 * theme and the system dark mode instead of starting light and animating to dark.
 */
internal data class DesktopStartupState(
    val systemAppearance: DesktopSystemAppearance = DesktopSystemAppearance(),
    val appearance: AppearanceSettings = AppearanceSettings(),
)

internal fun readDesktopStartupState(settingsRepository: SettingsRepository): DesktopStartupState =
    runBlocking(Dispatchers.IO) {
        val systemAppearance = async { readDesktopSystemAppearance() }
        val appearance = async {
            when (val loaded = settingsRepository.load()) {
                is RepositoryResult.Success -> loaded.value.appearance
                is RepositoryResult.Failure -> AppearanceSettings()
            }
        }
        DesktopStartupState(systemAppearance.await(), appearance.await())
    }

/** Resolves the theme outside composition, where the system theme is only known from the host. */
internal fun desktopDarkTheme(theme: ThemePreference, systemDarkTheme: Boolean?): Boolean =
    when (theme) {
        ThemePreference.SYSTEM -> systemDarkTheme ?: false
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

/** Window background shown before Compose draws its first frame. */
internal fun desktopStartupBackground(state: DesktopStartupState): java.awt.Color {
    val appearance = state.appearance
    val darkTheme = desktopDarkTheme(appearance.theme, state.systemAppearance.darkTheme)
    if (darkTheme && appearance.pureBlack) return java.awt.Color.BLACK
    val systemScheme = if (appearance.useSystemColor) {
        desktopSystemColorScheme(state.systemAppearance.accentColor, darkTheme)
    } else {
        null
    }
    val scheme = systemScheme ?: if (darkTheme) darkColorScheme() else lightColorScheme()
    return java.awt.Color(scheme.background.toArgb(), true)
}
