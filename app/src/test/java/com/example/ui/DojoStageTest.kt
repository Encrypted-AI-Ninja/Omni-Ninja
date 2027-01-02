package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.avatar.NinjaStyle
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2000dp-xhdpi")
class DojoStageTest {
  @get:Rule val rule = createComposeRule()

  private val saved = NinjaStyle.saved(ApplicationProvider.getApplicationContext<Application>())

  @Test
  fun `the user picks one of two ninjas, and it stays that way`() {
    rule.setContent { MyApplicationTheme { Column { StyleChoice() } } }
    rule.onNodeWithTag("style_Spiky").assertIsSelected()

    rule.onNodeWithTag("style_Hooded").performClick()
    rule.onNodeWithTag("style_Hooded").assertIsSelected()
    assertEquals(NinjaStyle.Hooded, saved.value)
    rule.onNodeWithText(NinjaStyle.Hooded.about).assertExists()
  }

  @Test
  fun `he is on the stage, unless he was sent away`() {
    rule.setContent { MyApplicationTheme { Column { DojoStage(isSick = false, isAway = true, hasSash = true) } } }

    rule.onNodeWithText("BOUNDS").assertExists()
    rule.onNodeWithContentDescription("Omni Ninja").assertDoesNotExist()
  }

  @Test
  fun `both styles stand on the stage`() {
    rule.setContent { MyApplicationTheme { Column { DojoStage(isSick = true, isAway = false, hasSash = false) } } }
    for (style in NinjaStyle.entries) {
      rule.runOnIdle { saved.value = style }
      rule.waitForIdle()
      rule.onNodeWithContentDescription("Omni Ninja").assertExists()
    }
  }
}
