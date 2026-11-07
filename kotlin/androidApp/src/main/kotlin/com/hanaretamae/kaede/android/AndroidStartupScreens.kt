@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
        Box(Modifier.fillMaxSize()) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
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
                        error?.let {
                            Spacer(Modifier.height(16.dp))
                            Text(
                                if (japanese) {
                                    "Vaultを読み込めませんでした。アクセス権限を確認して、フォルダーを選択し直してください。"
                                } else {
                                    it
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
