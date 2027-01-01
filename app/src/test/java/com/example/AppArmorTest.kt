package com.example

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_UP
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.ime.KeyboardSettingsActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/** The real app with its real windows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppArmorTest {
  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createAndroidComposeRule<MainActivity>()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val window get() = composeTestRule.activity.window

  @Test
  fun `a tap through another app's window does nothing in the Vault and says why`() {
    composeTestRule.onNodeWithText("Vault").performClick()
    composeTestRule.onNodeWithText("FREEZE NOW").assertExists()

    window.decorView.tap("FREEZE NOW", isCovered = true)
    composeTestRule.onNodeWithText("FREEZE NOW").assertExists()
    assertTrue(ShadowToast.getTextOfLatestToast(), "covers" in ShadowToast.getTextOfLatestToast())

    window.decorView.tap("FREEZE NOW", isCovered = false)
    composeTestRule.onNodeWithText("UNLOCK CARDS").assertExists()
  }

  @Test
  fun `a tap through another app's window cannot start a code red`() {
    composeTestRule.onNodeWithContentDescription("Emergency Menu").performClick()
    composeTestRule.onNodeWithText("CODE RED").assertExists()

    ShadowDialog.getLatestDialog().window!!.decorView.tap("CODE RED", isCovered = true)
    composeTestRule.onNodeWithText("PERMANENT CLEANSE?").assertDoesNotExist()
    ShadowDialog.getLatestDialog().window!!.decorView.tap("CODE RED", isCovered = false)
    composeTestRule.onNodeWithText("PERMANENT CLEANSE?").assertExists()

    ShadowDialog.getLatestDialog().window!!.decorView.tap("ERASE MEMORY", isCovered = true)
    composeTestRule.onNodeWithText("PERMANENT CLEANSE?").assertExists()
  }

  @Test
  fun `the screen shield hides the app from screenshots at once and after a restart`() {
    assertFalse("shielded without being asked", isShielded())
    composeTestRule.onNodeWithText("Tactical").performClick()
    composeTestRule.onNodeWithTag("switch_screen_shield").performScrollTo().assertIsOff().performClick().assertIsOn()
    composeTestRule.waitUntil { isShielded() }

    val page = Robolectric.buildActivity(KeyboardSettingsActivity::class.java).setup()
    composeTestRule.waitUntil { page.get().window.attributes.flags and FLAG_SECURE != 0 }
    page.close()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitUntil { isShielded() }

    SavedSwitch.screenShield(application).isOn = false
    composeTestRule.waitUntil { !isShielded() }
  }

  @Test
  fun `the armor card says where the key to the vault is`() {
    composeTestRule.onNodeWithText("Tactical").performClick()
    composeTestRule.onNodeWithText("NO SECRETS YET").performScrollTo()

    runBlocking { Vault(application).write("note", "my secret") }

    composeTestRule.waitUntil { runCatching { composeTestRule.onNodeWithText("GUARDED BY THE PROCESSOR").assertExists() }.isSuccess }
  }

  private fun isShielded() = window.attributes.flags and FLAG_SECURE != 0

  /** Taps the middle of a button as Android would report it. */
  private fun View.tap(button: String, isCovered: Boolean) {
    val place = composeTestRule.onNodeWithText(button).fetchSemanticsNode().boundsInWindow.center
    val finger = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_FINGER }
    val spot = MotionEvent.PointerCoords().apply { x = place.x; y = place.y; pressure = 1f; size = 1f }
    val flags = if (isCovered) MotionEvent.FLAG_WINDOW_IS_OBSCURED else 0
    val start = SystemClock.uptimeMillis()
    for (action in listOf(ACTION_DOWN, ACTION_UP)) {
      val touch =
        MotionEvent.obtain(
          start, start + action * 50, action, 1, arrayOf(finger), arrayOf(spot), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags,
        )
      composeTestRule.runOnUiThread { dispatchTouchEvent(touch) }
      composeTestRule.waitForIdle()
    }
  }
}
