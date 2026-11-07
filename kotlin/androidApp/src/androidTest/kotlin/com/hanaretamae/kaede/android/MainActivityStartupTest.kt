package com.hanaretamae.kaede.android

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityStartupTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun freshInstallFinishesStartupOnWelcomeScreen() {
        val chooseVault = hasText("Choose Vault") or hasText("Vaultを選択")

        // The button stays disabled until settings and the saved-Vault lookup
        // through the Rust facade have finished.
        composeRule.waitUntil(STARTUP_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(chooseVault and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(chooseVault).assertIsEnabled()
        composeRule.onNode(hasText("Kaede Gallery")).assertExists()
    }

    private companion object {
        const val STARTUP_TIMEOUT_MILLIS = 15_000L
    }
}
