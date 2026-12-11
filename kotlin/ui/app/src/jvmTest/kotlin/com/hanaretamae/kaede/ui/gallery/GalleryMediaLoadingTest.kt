package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import kotlin.test.Test

class GalleryMediaLoadingTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun loadingIndicatorStaysHiddenForShortLoadsThenAppears() {
        compose.mainClock.autoAdvance = false
        compose.setContent { Box(Modifier.size(200.dp)) { GalleryMediaLoadingIndicator() } }

        compose.mainClock.advanceTimeBy(GALLERY_MEDIA_LOADING_INDICATOR_DELAY_MILLIS - 100)
        compose.onNodeWithTag(GALLERY_MEDIA_LOADING_INDICATOR_TAG).assertDoesNotExist()

        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(GALLERY_MEDIA_LOADING_INDICATOR_TAG).assertIsDisplayed()
    }

    @Test
    fun loadedMediaCrossFadesOverTheLoadingPhase() {
        var phase by mutableStateOf(GalleryMediaPhase.Loading)
        compose.setContent {
            Box(Modifier.size(200.dp)) {
                GalleryMediaPhaseCrossfade(phase) { shown ->
                    if (shown == GalleryMediaPhase.Shown) Text("image") else Text("waiting")
                }
            }
        }
        compose.mainClock.autoAdvance = false
        phase = GalleryMediaPhase.Shown
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        // Mid-transition both phases are composed: the image fades in over the old content.
        compose.onNodeWithText("image").assertExists()
        compose.onNodeWithText("waiting").assertExists()

        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("waiting").assertDoesNotExist()
        compose.onNodeWithText("image").assertIsDisplayed()
    }
}
