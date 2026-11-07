package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PredictiveBackTest {
    @get:Rule
    val compose = createComposeRule()

    private var stack by mutableStateOf(listOf("Gallery"))
    private var progress by mutableStateOf(0f)

    private fun showNavigation() {
        compose.setContent {
            val navigation = rememberPredictiveBackTransition(
                current = stack.last(),
                backTarget = stack.dropLast(1).lastOrNull(),
                progress = progress,
                label = "test-navigation",
            )
            navigation.transition.AnimatedContent(
                transitionSpec = {
                    if (navigation.preview.active) {
                        predictiveBackContentTransform()
                    } else {
                        fadeIn() togetherWith fadeOut()
                    }
                },
            ) { destination ->
                Box(
                    Modifier.size(400.dp).then(predictiveBackPage(navigation.preview))
                        .background(Color.White),
                ) { Text(destination) }
            }
        }
    }

    private fun left(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.x

    @Test
    fun gestureShowsTheDestinationBehindAndCancelReturnsToTheCurrentOne() {
        showNavigation()
        compose.runOnIdle { stack = stack + "Viewer" }
        compose.waitForIdle()
        compose.onNodeWithText("Gallery").assertDoesNotExist()
        val restingLeft = left("Viewer")

        compose.runOnIdle { progress = 0.6f }
        compose.waitForIdle()
        compose.onNodeWithText("Gallery").assertExists()
        assertTrue(left("Viewer") > restingLeft, "a left-edge gesture shifts the screen right")

        compose.runOnIdle { progress = -0.6f }
        compose.waitForIdle()
        assertTrue(left("Viewer") > restingLeft, "the swipe edge is fixed when the gesture starts")

        val draggedLeft = left("Viewer")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { progress = 0f }
        compose.mainClock.advanceTimeBy((PredictiveBackDurationMillis / 8).toLong())
        // Midway through the cancel animation the screen is still on top and settling back.
        compose.onNodeWithText("Gallery").assertExists()
        val settlingLeft = left("Viewer")
        assertTrue(settlingLeft > restingLeft && settlingLeft < draggedLeft)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Gallery").assertDoesNotExist()
        assertEquals(restingLeft, left("Viewer"))
    }

    @Test
    fun committedGestureFinishesOnTheDestinationBehind() {
        showNavigation()
        compose.runOnIdle { stack = stack + "First note" + "Second note" }
        compose.waitForIdle()

        compose.runOnIdle { progress = -0.4f }
        compose.waitForIdle()
        compose.onNodeWithText("First note").assertExists()
        compose.onNodeWithText("Gallery").assertDoesNotExist()

        // The platform handler pops the destination before the progress resets.
        compose.runOnIdle {
            stack = stack.dropLast(1)
            progress = 0f
        }
        compose.waitForIdle()
        compose.onNodeWithText("Second note").assertDoesNotExist()
        compose.onNodeWithText("First note").assertExists()
    }

    @Test
    fun destinationBehindStartsWithParallaxAndSettlesWhenBackCommits() {
        showNavigation()
        compose.runOnIdle { stack = stack + "Viewer" }
        compose.waitForIdle()
        val restingLeft = left("Viewer")

        compose.runOnIdle { progress = 0.5f }
        compose.waitForIdle()
        assertTrue(left("Gallery") < restingLeft, "a left-edge gesture offsets the page behind left")

        compose.runOnIdle { progress = -0.5f }
        compose.waitForIdle()
        assertTrue(left("Gallery") < restingLeft, "the parallax direction is fixed at gesture start")

        compose.runOnIdle {
            stack = stack.dropLast(1)
            progress = 0f
        }
        compose.waitForIdle()
        compose.onNodeWithText("Viewer").assertDoesNotExist()
        assertEquals(restingLeft, left("Gallery"))
    }

    @Test
    fun rightEdgeGestureOffsetsTheDestinationBehindToTheRight() {
        showNavigation()
        compose.runOnIdle { stack = stack + "Viewer" }
        compose.waitForIdle()
        val restingLeft = left("Viewer")

        compose.runOnIdle { progress = -0.5f }
        compose.waitForIdle()
        assertTrue(left("Gallery") > restingLeft, "a right-edge gesture offsets the page behind right")
    }

    @Test
    fun gestureWithoutADestinationBehindDoesNotMoveTheScreen() {
        showNavigation()
        compose.waitForIdle()
        val restingLeft = left("Gallery")
        compose.runOnIdle { progress = 0.8f }
        compose.waitForIdle()
        assertEquals(restingLeft, left("Gallery"))
    }
}
