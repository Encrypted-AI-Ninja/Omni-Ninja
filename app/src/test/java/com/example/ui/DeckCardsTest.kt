package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.QuickApps
import com.example.data.SavedSwitch
import com.example.ime.KeyboardSettings
import com.example.ime.StripPreset
import com.example.ime.Tool
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The cards on the keyboard's page that are about the strip and what is behind it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h9000dp-xhdpi")
class DeckCardsTest {
  @get:Rule val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private var settings by mutableStateOf(KeyboardSettings())

  private fun tap(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).performClick()

  @Test
  fun `a tool goes from the strip to the drawer, into hiding, and back`() {
    rule.setContent { MyApplicationTheme { StripCard(settings) { settings = it(settings) } } }

    tap("Drawer_Redo")
    assertFalse(Tool.Redo in settings.strip)
    tap("Hidden_Redo")
    assertTrue(Tool.Redo in settings.hidden)
    tap("Drawer_Redo")
    tap("Strip_Camera")
    assertEquals(emptySet<Tool>(), settings.hidden)
    assertEquals(Tool.Camera, settings.strip.last())

    tap("up_Camera")
    assertEquals(Tool.Camera, settings.strip[settings.strip.lastIndex - 1])
    tap("strip_reset")
    assertEquals(Tool.FIRST, settings.strip)
  }

  @Test
  fun `a preset changes the whole strip, and the user's own one can be put away and taken out again`() {
    settings = KeyboardSettings(strip = listOf(Tool.Camera, Tool.Undo), hidden = setOf(Tool.Incognito, Tool.Batch))
    rule.setContent { MyApplicationTheme { StripCard(settings) { settings = it(settings) } } }
    rule.onNodeWithTag("preset_mine").assertIsNotEnabled()

    tap("preset_save")
    tap("preset_Private")
    assertEquals(StripPreset.Private.tools, settings.strip)
    assertEquals("only what it needs comes back", setOf(Tool.Batch), settings.hidden)
    tap("preset_mine")
    assertEquals(listOf(Tool.Camera, Tool.Undo), settings.strip)
  }

  @Test
  fun `the ends of the strip and the settings are where they have to be`() {
    rule.setContent { MyApplicationTheme { StripCard(settings) { settings = it(settings) } } }

    rule.onNodeWithTag("up_${Tool.FIRST.first().name}").assertIsNotEnabled()
    rule.onNodeWithTag("down_${Tool.FIRST.last().name}").assertIsNotEnabled()
    rule.onNodeWithTag("Hidden_Settings").assertDoesNotExist()
  }

  @Test
  fun `the shield, the detonator and the live bar are switches`() {
    rule.setContent { MyApplicationTheme { StealthCard(settings) { settings = it(settings) } } }
    val detonator = settings.detonator

    rule.onNodeWithText("Detonator").performClick()
    rule.onNodeWithText("Live bar").performClick()
    rule.onNodeWithText("Incognito shield").performClick()

    assertEquals(!detonator, settings.detonator)
    assertFalse(settings.liveBar)
    rule.waitUntil(5_000) { SavedSwitch.incognito(context).isOn }
  }

  @Test
  fun `the unread counter is off until Android's own switch is on`() {
    // A library remembers the last answer until there is another one, and nothing at all does not count.
    Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", "")
    rule.setContent { MyApplicationTheme { Column { MessagesCard() } } }
    rule.onNodeWithText("SWITCHED OFF").assertExists()

    tap("messages_allow")
    assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, shadowOf(context).nextStartedActivity.action)
  }

  @Test
  fun `the apps behind the arrow are the user's own choice`() {
    val phone = shadowOf(context.packageManager)
    for (app in listOf("com.brave.browser", "org.example.notes")) {
      val start = ComponentName(app, "$app.Start")
      phone.addActivityIfNotPresent(start)
      phone.addIntentFilterForActivity(start, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }
    assertEquals("browsers that are there come first", listOf("com.brave.browser"), QuickApps(context).shown().map { it.id })
    rule.setContent { MyApplicationTheme { QuickAppsCard() } }

    tap("apps_choose")
    rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("app_org.example.notes")).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("app_com.brave.browser").assertIsOn()
    tap("app_org.example.notes")
    tap("app_com.brave.browser")

    assertEquals(listOf("org.example.notes"), QuickApps(context).shown().map { it.id })
    tap("app_org.example.notes")
    assertEquals("nobody gets the first list back against their will", emptyList<String>(), QuickApps(context).chosen)
  }
}
