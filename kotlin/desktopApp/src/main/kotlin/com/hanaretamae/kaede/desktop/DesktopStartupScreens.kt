@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.desktop

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.unit.dp

import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.GalleryLoadingScreen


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
    val darkTheme = when (appearance.theme) {
        com.hanaretamae.kaede.core.settings.ThemePreference.SYSTEM ->
            systemAppearance.darkTheme ?: isSystemInDarkTheme()
        com.hanaretamae.kaede.core.settings.ThemePreference.LIGHT -> false
        com.hanaretamae.kaede.core.settings.ThemePreference.DARK -> true
    }
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = desktopSystemColorScheme(
            systemAppearance.accentColor,
            darkTheme,
        ),
        systemDarkTheme = systemAppearance.darkTheme,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                                    "Choose an existing, read-only Vault folder to begin."
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(24.dp))
                            Button(
                                shapes = ButtonDefaults.shapes(),
                                onClick = onChooseVault,
                                enabled = !loading,
                            ) {
                                Text(if (japanese) "Vaultを選択" else "Choose Vault")
                            }
                            Button(
                                shapes = ButtonDefaults.shapes(),
                                onClick = onOpenExample,
                                enabled = !loading,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Filled.Description, contentDescription = null)
                                    Text(if (japanese) "ノートの例を見る" else "View example note")
                                }
                            }
                            if (error != null) {
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    if (japanese) {
                                        "Vaultを読み込めませんでした。フォルダーへのアクセス権限を確認してください。"
                                    } else {
                                        error
                                    },
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopStartupLoading(
    vaultName: String?,
    appearance: AppearanceSettings,
    systemAppearance: DesktopSystemAppearance,
) {
    val darkTheme = when (appearance.theme) {
        com.hanaretamae.kaede.core.settings.ThemePreference.SYSTEM ->
            systemAppearance.darkTheme ?: isSystemInDarkTheme()
        com.hanaretamae.kaede.core.settings.ThemePreference.LIGHT -> false
        com.hanaretamae.kaede.core.settings.ThemePreference.DARK -> true
    }
    KaedeGalleryTheme(
        appearance = appearance,
        dynamicColorScheme = desktopSystemColorScheme(systemAppearance.accentColor, darkTheme),
        systemDarkTheme = systemAppearance.darkTheme,
    ) {
        GalleryLoadingScreen(vaultName)
    }
}
