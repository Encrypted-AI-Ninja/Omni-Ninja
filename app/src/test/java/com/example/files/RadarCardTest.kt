package com.example.files

import android.app.Application
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.ui.Look
import com.example.ui.RadarCard
import com.example.ui.Wear
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2000dp-xhdpi", shadows = [AllFiles::class])
class RadarCardTest {

  @get:Rule(order = 0) val allFiles = AllFilesSwitch(isAllowed = false)
  @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val downloads by lazy { android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() } }
  private val radar by lazy { Radar(context) }

  @Before
  fun setUp() {
    repeat(12) { File(downloads, "$it.pdf").writeText("x") }
    shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
  }

  private fun open() = rule.setContent { MyApplicationTheme { Wear(Look.Glass) { RadarCard() } } }

  private fun waitFor(text: String) = rule.waitUntil(10_000) {
    shadowOf(Looper.getMainLooper()).idle()
    rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
  }

  private fun comeBack() {
    rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    rule.waitForIdle()
  }

  @Test
  fun `the switch leads to Android's page first, and is on when the user comes back with a yes`() {
    open()
    assertEquals(1, rule.onAllNodesWithTag("radar_permission").fetchSemanticsNodes().size)
    rule.onNodeWithTag("radar_switch").assertIsOff().performClick()
    assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, shadowOf(context).nextStartedActivity.action)
    assertFalse(radar.watches.isOn)

    AllFiles.isAllowed = true
    comeBack()

    waitFor("12 files wait.")
    rule.onNodeWithTag("radar_switch").assertIsOn()
    assertTrue(radar.watches.isOn)
    rule.onNodeWithTag("radar_switch").performClick()
    assertFalse("off with one tap", radar.watches.isOn)
  }

  @Test
  fun `who comes back with a no is not asked again and again`() {
    open()
    rule.onNodeWithTag("radar_switch").performClick()
    shadowOf(context).nextStartedActivity
    comeBack()
    rule.onNodeWithTag("radar_switch").assertIsOff()
    assertFalse(radar.watches.isOn)
    AllFiles.isAllowed = true
    comeBack()
    assertFalse("a yes for something else does not switch it on", radar.watches.isOn)
  }

  @Test
  fun `the limit is moved with the slider, and a tap sorts`() {
    AllFiles.isAllowed = true
    radar.watches.isOn = true
    open()
    waitFor("Tell me from 25 files on")
    rule.onNodeWithTag("radar_limit").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
    waitFor("Tell me from 40 files on")
    assertEquals(40, radar.limit.value)

    rule.onNodeWithTag("radar_sort").performClick()
    assertEquals(Wish.Downloads, Wish.of(shadowOf(context).nextStartedActivity, context.packageName))
  }
}
