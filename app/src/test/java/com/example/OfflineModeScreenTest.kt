package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.ui.CompanionViewModel
import com.example.ui.OpsTab
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineModeScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `going offline greys out the scan and call summary buttons and says why`() {
    val needGemini = listOf("btn_scan_aflac", "btn_scan_lease", "btn_summarize_call")
    val viewModel = CompanionViewModel(ApplicationProvider.getApplicationContext())
    viewModel.toggleCallConsent()
    composeTestRule.setContent { MyApplicationTheme { OpsTab(viewModel) } }
    needGemini.forEach { composeTestRule.onNodeWithTag(it).assertIsEnabled() }

    viewModel.toggleOfflineSlm()

    needGemini.forEach { composeTestRule.onNodeWithTag(it).assertIsNotEnabled() }
    composeTestRule.onAllNodesWithText("Offline mode is on", substring = true).assertCountEquals(2)
  }
}
