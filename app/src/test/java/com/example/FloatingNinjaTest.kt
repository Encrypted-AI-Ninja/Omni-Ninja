package com.example

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloatingNinjaTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val ninja = Robolectric.buildService(NinjaOverlayService::class.java)

  @Before
  fun openDojo() {
    composeTestRule.setContent { MyApplicationTheme { CompanionApp() } }
  }

  @After
  fun removeNinja() {
    if (NinjaOverlayService.isOnScreen.value) ninja.destroy()
  }

  @Test
  fun `the button asks for permission first, then starts the ninja on the way back`() {
    ShadowSettings.setCanDrawOverlays(false)

    tap(START)

    val permissionPage = shadowOf(application).nextStartedActivity
    assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, permissionPage.action)
    assertEquals(Uri.parse("package:${application.packageName}"), permissionPage.data)
    assertNull("started without permission", shadowOf(application).nextStartedService)

    ShadowSettings.setCanDrawOverlays(true)
    comeBackFrom(permissionPage)

    assertStarted()
  }

  @Test
  fun `coming back without giving permission does not start the ninja`() {
    ShadowSettings.setCanDrawOverlays(false)
    tap(START)

    comeBackFrom(shadowOf(application).nextStartedActivity)

    assertNull(shadowOf(application).nextStartedService)
  }

  /** Android can also stop the ninja by itself, so the button has to follow the ninja. */
  @Test
  fun `the button says stop only while the ninja is on screen`() {
    ShadowSettings.setCanDrawOverlays(true)
    tap(START)
    assertStarted()

    ninja.create()
    tap(STOP)
    assertEquals(
      NinjaOverlayService::class.java.name,
      shadowOf(application).nextStoppedService.component?.className,
    )

    ninja.destroy()
    composeTestRule.onNodeWithText(START).assertExists()
  }

  /** Android restarts the ninja by itself, even after the permission is switched off. */
  @Test
  fun `the ninja quits instead of crashing when the permission is gone`() {
    ShadowSettings.setCanDrawOverlays(false)

    ninja.create()

    assertTrue("still running", shadowOf(ninja.get()).isStoppedBySelf)
    assertFalse("drew itself without permission", NinjaOverlayService.isOnScreen.value)
  }

  private fun tap(label: String) {
    composeTestRule.onNodeWithText(label).performScrollTo().performClick()
  }

  private fun comeBackFrom(page: Intent) {
    composeTestRule.runOnUiThread {
      // Android's permission page always reports "cancelled", whatever was chosen on it.
      shadowOf(composeTestRule.activity).receiveResult(page, Activity.RESULT_CANCELED, null)
    }
    composeTestRule.waitForIdle()
  }

  private fun assertStarted() =
    assertEquals(
      NinjaOverlayService::class.java.name,
      shadowOf(application).nextStartedService?.component?.className,
    )

  private companion object {
    const val START = "ACTIVATE NINJA OVERLAY"
    const val STOP = "STOP NINJA OVERLAY"
  }
}
