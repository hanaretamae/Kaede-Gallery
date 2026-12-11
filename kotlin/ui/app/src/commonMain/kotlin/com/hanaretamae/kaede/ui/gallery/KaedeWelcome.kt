package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.SettingsRepository
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve

/**
 * The start screen shown before a Vault is selected, shared by Android and Desktop. Call it
 * inside the platform's [KaedeGalleryTheme]. [error] is an already localized message.
 */
@Composable
fun KaedeWelcome(
    loading: Boolean,
    error: String?,
    japanese: Boolean,
    onChooseVault: () -> Unit,
    onOpenExample: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Kaede Gallery", style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (japanese) {
                            "既存のVaultフォルダーを選択してください。アクセスは読み取り専用です。"
                        } else {
                            "Select an existing Vault folder. Access is read-only."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(24.dp))
                    KaedeStartActions(
                        chooseVaultLabel = if (japanese) "Vaultを選択" else "Choose Vault",
                        exampleNoteLabel = if (japanese) "ノートの例を見る" else "View example note",
                        enabled = !loading,
                        onChooseVault = onChooseVault,
                        onOpenExample = onOpenExample,
                    )
                    if (error != null) {
                        Spacer(Modifier.height(16.dp))
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/**
 * The example note opened from the start screen, shown in the settings screen's example-only
 * mode.
 */
@Composable
fun KaedeWelcomeExample(
    stateHolder: SettingsStateHolder,
    appearance: AppearanceSettings,
    dynamicColorScheme: ColorScheme?,
    systemDarkTheme: Boolean?,
    loadLicenseText: (String) -> String?,
    onClose: () -> Unit,
) {
    val settingsState by stateHolder.state.collectAsState()
    val language = (settingsState.settings?.appearance?.language ?: LanguagePreference.SYSTEM)
        .resolve(platformSystemLanguagePreference())
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = dynamicColorScheme,
        systemDarkTheme = systemDarkTheme,
    ) {
        GallerySettingsScreen(
            stateHolder = stateHolder,
            onClose = onClose,
            strings = if (language == LanguagePreference.JAPANESE) {
                JapaneseGallerySettingsStrings
            } else {
                EnglishGallerySettingsStrings
            },
            loadOnEnter = false,
            disposeStateHolderOnExit = false,
            loadLicenseText = loadLicenseText,
            openExampleOnStart = true,
            exampleOnly = true,
        )
    }
}

/** The app-wide settings state, loaded on first use and disposed with the composition. */
@Composable
fun rememberRootSettingsStateHolder(repository: SettingsRepository): SettingsStateHolder {
    val scope = rememberCoroutineScope()
    val holder = remember(repository, scope) { SettingsStateHolder(repository, scope) }
    LaunchedEffect(holder) { holder.load() }
    DisposableEffect(holder) { onDispose(holder::dispose) }
    return holder
}

/** [KaedeWelcome] in the app theme, with the language resolved from [appearance]. */
@Composable
fun KaedeWelcomeScreen(
    loading: Boolean,
    error: String?,
    appearance: AppearanceSettings,
    dynamicColorScheme: ColorScheme?,
    systemDarkTheme: Boolean?,
    onChooseVault: () -> Unit,
    onOpenExample: () -> Unit,
) {
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = dynamicColorScheme,
        systemDarkTheme = systemDarkTheme,
    ) {
        KaedeWelcome(
            loading = loading,
            error = error,
            japanese = appearance.language.resolve(platformSystemLanguagePreference()) ==
                LanguagePreference.JAPANESE,
            onChooseVault = onChooseVault,
            onOpenExample = onOpenExample,
        )
    }
}

/** The loading screen shown while the app restores or opens a Vault. */
@Composable
fun KaedeStartupLoadingScreen(
    appearance: AppearanceSettings,
    dynamicColorScheme: ColorScheme?,
    systemDarkTheme: Boolean?,
    vaultName: String? = null,
) {
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = dynamicColorScheme,
        systemDarkTheme = systemDarkTheme,
    ) {
        GalleryLoadingScreen(vaultName)
    }
}
