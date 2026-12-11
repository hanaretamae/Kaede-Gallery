package com.hanaretamae.kaede.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the code a session runs first: startup, then the start screen's example note, or,
 * when a Vault is already selected, the gallery and the viewer. Select only a fictional Vault on
 * the device before generating the profile.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = "com.hanaretamae.kaede",
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()
        val example = device.findObject(By.text(EXAMPLE_LABEL))
        if (example != null) {
            example.click()
            device.wait(Until.gone(By.text(EXAMPLE_LABEL)), WAIT_MILLIS)
            device.waitForIdle()
            device.pressBack()
        } else {
            // The gallery: scroll it, then open the first tile in the viewer and return.
            val width = device.displayWidth
            val height = device.displayHeight
            device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
            device.waitForIdle()
            device.click(width / 4, height / 4)
            device.waitForIdle()
            Thread.sleep(WAIT_MILLIS)
            device.pressBack()
        }
        device.waitForIdle()
    }

    private companion object {
        val EXAMPLE_LABEL: Pattern = Pattern.compile("ノートの例を見る|View example note")
        const val WAIT_MILLIS = 2_000L
    }
}
