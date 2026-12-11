package com.hanaretamae.kaede.android

import com.hanaretamae.kaede.ui.gallery.KaedeWelcome
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.androidDynamicColorScheme
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve

@Composable
internal fun WelcomeScreen(
    loading: Boolean,
    error: String?,
    appearance: AppearanceSettings,
    onChooseVault: () -> Unit,
    onOpenExample: () -> Unit,
) {
    val context = LocalContext.current
    val japanese = appearance.language.resolve(platformSystemLanguagePreference()) ==
        LanguagePreference.JAPANESE
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = androidDynamicColorScheme(context, appearance.theme),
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
internal fun VaultRestoringScreen(appearance: AppearanceSettings) {
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = androidDynamicColorScheme(
            LocalContext.current,
            appearance.theme,
        ),
    ) {
        com.hanaretamae.kaede.ui.gallery.GalleryLoadingScreen()
    }
}
