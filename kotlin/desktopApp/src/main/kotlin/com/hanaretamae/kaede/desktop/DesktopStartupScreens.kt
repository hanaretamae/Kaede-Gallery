package com.hanaretamae.kaede.desktop

import com.hanaretamae.kaede.ui.gallery.KaedeWelcome
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.GalleryLoadingScreen
import com.hanaretamae.kaede.core.settings.ThemePreference

@Composable
internal fun DesktopWelcome(
    loading: Boolean,
    error: String?,
    systemAppearance: DesktopSystemAppearance,
    appearance: AppearanceSettings,
    onChooseVault: () -> Unit,
    onOpenExample: () -> Unit,
) {
    val japanese = appearance.language.resolve(platformSystemLanguagePreference()) ==
        LanguagePreference.JAPANESE
    val darkTheme = desktopDarkTheme(appearance, systemAppearance)
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = desktopSystemColorScheme(
            systemAppearance.accentColor,
            darkTheme,
        ),
        systemDarkTheme = systemAppearance.darkTheme,
    ) {
        KaedeWelcome(
            loading = loading,
            error = error,
            japanese = japanese,
            onChooseVault = onChooseVault,
            onOpenExample = onOpenExample,
        )
    }
}

@Composable
internal fun DesktopStartupLoading(
    vaultName: String?,
    appearance: AppearanceSettings,
    systemAppearance: DesktopSystemAppearance,
) {
    val darkTheme = desktopDarkTheme(appearance, systemAppearance)
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = desktopSystemColorScheme(systemAppearance.accentColor, darkTheme),
        systemDarkTheme = systemAppearance.darkTheme,
    ) {
        GalleryLoadingScreen(vaultName)
    }
}

@Composable
private fun desktopDarkTheme(
    appearance: AppearanceSettings,
    systemAppearance: DesktopSystemAppearance,
): Boolean = when (appearance.theme) {
    ThemePreference.SYSTEM -> systemAppearance.darkTheme ?: isSystemInDarkTheme()
    ThemePreference.LIGHT -> false
    ThemePreference.DARK -> true
}
