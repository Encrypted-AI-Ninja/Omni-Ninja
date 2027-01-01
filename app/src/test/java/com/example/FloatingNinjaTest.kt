package com.example

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import java.time.Duration
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast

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

  @Test
  fun `a muted ninja makes no noise`() {
    showNinja()
    passFiveMinutes()
    val spokenAloud = voice().spokenTextList.size
    assertTrue("the ninja never speaks, so this test proves nothing", spokenAloud > 0)

    tapMuteSwitch()
    val messages = ShadowToast.shownToastCount()
    passFiveMinutes()
    assertEquals("spoke while muted", spokenAloud, voice().spokenTextList.size)
    assertEquals("announced a noise while muted", messages, ShadowToast.shownToastCount())

    tapMuteSwitch()
    passFiveMinutes()
    assertTrue("still silent after switching mute off", voice().spokenTextList.size > spokenAloud)
  }

  @Test
  fun `muting cuts the ninja off in the middle of a sentence`() {
    showNinja()
    passFiveMinutes()
    assertFalse("the ninja is not speaking", voice().isStopped)

    tapMuteSwitch()

    assertTrue("he finishes his sentence first", voice().isStopped)
  }

  @Test
  fun `the ninja is still muted when he comes back`() {
    tapMuteSwitch()

    showNinja()
    passFiveMinutes()

    assertEquals(emptyList<String>(), voice().spokenTextList)
  }

  /** Android first lists all voices of the phone, which can be hundreds. The whole app stood still for as long. */
  @Test
  @Config(shadows = [SlowVoice::class])
  fun `the app does not wait for the ninja's voice`() {
    ShadowSettings.setCanDrawOverlays(true)
    ninja.create()
    voice().onInitListener.onInit(TextToSpeech.SUCCESS)
    passFiveMinutes()
    assertEquals("spoke before he had a voice", emptyList<String>(), voice().spokenTextList)

    SlowVoice.isListed.countDown()
    composeTestRule.waitUntil(5_000) { voice().currentLanguage == Locale.US }
    assertNotEquals("the app stood still", Looper.getMainLooper().thread, SlowVoice.askedFrom)
    passFiveMinutes()
    assertTrue("he never found his voice", voice().spokenTextList.isNotEmpty())
  }

  private fun showNinja() {
    ShadowSettings.setCanDrawOverlays(true)
    ninja.create()
    voice().onInitListener.onInit(TextToSpeech.SUCCESS)
    composeTestRule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      voice().currentLanguage == Locale.US
    }
  }

  private fun voice() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())

  private fun passFiveMinutes() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))

  private fun tapMuteSwitch() {
    composeTestRule.onNodeWithTag("switch_mute_ninja").performScrollTo().performClick()
    composeTestRule.waitForIdle()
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

@Implements(TextToSpeech::class)
class SlowVoice : ShadowTextToSpeech() {
  @Implementation
  public override fun setLanguage(language: Locale): Int {
    askedFrom = Thread.currentThread()
    isListed.await(1, TimeUnit.MINUTES)
    return super.setLanguage(language)
  }

  companion object {
    val isListed = CountDownLatch(1)

    @Volatile
    var askedFrom: Thread? = null
  }
}
