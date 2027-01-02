package com.example.ime

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.view.inputmethod.InputMethod
import android.view.inputmethod.InputMethodInfo
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.example.PhoneKeyStore
import com.example.QuietMainThread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The way to the keyboard's page and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h15000dp-xhdpi")
class KeyboardSettingsActivityTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createEmptyComposeRule()
  @get:Rule(order = 2) val quietMainThread = QuietMainThread()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val phone = app.packageManager

  @Test
  fun `the gear in Android's list of keyboards leads to the page`() {
    val service = phone.queryIntentServices(Intent(InputMethod.SERVICE_INTERFACE), PackageManager.GET_META_DATA).single()

    val page = InputMethodInfo(app, service).settingsActivity

    assertEquals(KeyboardSettingsActivity::class.java.name, page)
    assertTrue("not open to other apps", phone.getActivityInfo(ComponentName(app.packageName, page), 0).exported)
  }

  /** Back leads to the app the user was writing in, not to the app's other screens. */
  @Test
  fun `the page is a task of its own`() {
    fun taskOf(screen: Class<*>) = phone.getActivityInfo(ComponentName(app, screen), 0).taskAffinity

    assertNotEquals(taskOf(MainActivity::class.java), taskOf(KeyboardSettingsActivity::class.java))
  }

  @Test
  fun `the arrow closes the page`() {
    ActivityScenario.launch<KeyboardSettingsActivity>(KeyboardSettingsActivity.intent(app)).use { page ->
      rule.onNodeWithText("NINJA SEEK KEYBOARD").assertExists()

      rule.onNodeWithContentDescription("Back").performClick()

      page.onActivity { assertTrue(it.isFinishing) }
    }
  }

  @Test
  fun `an open page moves AI CORE's part to the top when the user comes from there`() {
    Robolectric.buildActivity(KeyboardSettingsActivity::class.java, KeyboardSettingsActivity.intent(app)).use { page ->
      page.setup()
      assertTrue(top("THEME AND SIZE") < top("Google Gemini"))

      page.newIntent(KeyboardSettingsActivity.intent(app, isForAi = true))
      rule.waitForIdle()

      assertTrue(top("Google Gemini") < top("THEME AND SIZE"))
    }
  }

  private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
}
