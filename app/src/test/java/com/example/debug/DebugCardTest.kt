package com.example.debug

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.PhoneKeyStore
import com.example.data.Brains
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.ui.CompanionApp
import com.example.ui.CompanionViewModel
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
@Config(sdk = [36], qualifiers = "w411dp-h9000dp-xhdpi")
class DebugCardTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val phone = Answers()

  @Before
  fun setUp() {
    forgetSharedFolders()
    PhoneFiles.add(application)
  }

  @Test
  fun `a tap makes the drop, tells where it is and shows the ways to share it`() {
    open("Tactical")
    assertEquals(0, count("debug_share_Claude"))

    composeTestRule.onNodeWithTag("debug_chop").performClick()
    waitFor("debug_share_Claude")

    assertEquals(5, DebugDrop(application).latest()!!.files.size)
    composeTestRule.onNodeWithText("Documents/OmniNinja_Debug_Drop", substring = true).assertExists()
    composeTestRule.onNodeWithTag("debug_share_Claude").performClick()
    assertEquals(Intent.ACTION_CHOOSER, shadowOf(application).nextStartedActivity.action)
  }

  @Test
  fun `the first tap asks for notifications, and a yes brings one`() {
    phone.saysYes = true
    open("Tactical")
    composeTestRule.onNodeWithTag("debug_chop").performClick()
    waitFor("debug_share_Claude")

    assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), phone.asked)
    composeTestRule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      shadowOf(application.getSystemService(NotificationManager::class.java)).allNotifications.size == 1
    }
  }

  @Test
  fun `the last drop can still be shared after a restart`() {
    kotlinx.coroutines.runBlocking { DebugDrop(application) { emptyList() }.chop() }
    open("Tactical")
    waitFor("debug_share_ProtonDrive")
  }

  @Test
  fun `a folder is picked and forgotten again`() {
    val folder = PickedFolder.add(application, "Synced")
    phone.folder = folder.uri
    open("Tactical")

    composeTestRule.onNodeWithTag("debug_folder_ProtonDrive").performClick()
    composeTestRule.waitForIdle()
    assertTrue(DropFolders(application).isPicked(Handoff.ProtonDrive))

    composeTestRule.onNodeWithTag("debug_chop").performClick()
    waitFor("debug_share_Claude")
    assertEquals(6, File(folder.root, "08_OmniNinja_Proton_Bridge").list()!!.size)

    composeTestRule.onNodeWithTag("debug_folder_ProtonDrive").performClick()
    composeTestRule.waitForIdle()
    assertFalse(DropFolders(application).isPicked(Handoff.ProtonDrive))
  }

  @Test
  fun `a folder that no longer answers is named`() {
    DropFolders(application).pick(Handoff.GoogleDrive, Uri.parse("content://com.example.nobody/tree/gone"))
    open("Tactical")
    composeTestRule.onNodeWithTag("debug_chop").performClick()
    waitFor("debug_share_Claude")

    composeTestRule.onNodeWithText("The folder for GOOGLE DRIVE did not take the files", substring = true).assertExists()
  }

  @Test
  fun `with pathway B off there is only the drop itself`() {
    open("Tactical")
    composeTestRule.onNodeWithTag("switch_pathway_handoff").performClick()
    composeTestRule.waitForIdle()
    assertFalse(Pathways(application).handoff.isOn)

    composeTestRule.onNodeWithTag("debug_chop").performClick()
    composeTestRule.waitUntil(20_000) {
      shadowOf(Looper.getMainLooper()).idle()
      composeTestRule.onAllNodesWithText("Documents/OmniNinja_Debug_Drop", substring = true).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(0, count("debug_share_Claude"))
    assertEquals(0, count("debug_folder_ProtonDrive"))
  }

  // --- Chat without a key ---

  @Test
  fun `a question goes to the Claude app`() {
    open("Ops")
    composeTestRule.onNodeWithTag("chat_handoff").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("chat_text_input").performScrollTo().performTextInput("What is next?")
    composeTestRule.onNodeWithTag("chat_handoff").performClick()

    assertEquals("What is next?", askedText())
  }

  @Test
  fun `with the privacy switch on, the question goes without its secrets`() {
    SavedSwitch.privacy(application).isOn = true
    open("Ops")
    composeTestRule.onNodeWithTag("chat_text_input").performScrollTo().performTextInput("My number is 123-45-6789, is that safe?")
    composeTestRule.onNodeWithTag("chat_handoff").performClick()

    assertEquals("My number is [SSN-1], is that safe?", askedText())
  }

  @Test
  fun `with pathway B off the button is gone`() {
    Pathways(application).handoff.isOn = false
    open("Ops")
    assertEquals(0, count("chat_handoff"))
  }

  private fun askedText(): String? {
    val chooser = shadowOf(application).nextStartedActivity
    return chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!.getStringExtra(Intent.EXTRA_TEXT)
  }

  private fun open(tab: String) {
    val viewModel = CompanionViewModel(application, Brains(application, FakeBrain("Gemini"), FakeBrain("Claude")))
    composeTestRule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides phone) { MyApplicationTheme { CompanionApp(viewModel) } }
    }
    composeTestRule.onNodeWithText(tab).performClick()
    composeTestRule.waitForIdle()
  }

  private fun count(tag: String) = composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

  private fun waitFor(tag: String) = composeTestRule.waitUntil(20_000) {
    shadowOf(Looper.getMainLooper()).idle()
    count(tag) == 1
  }

  /** Android's questions and pickers, already answered. */
  private inner class Answers : ActivityResultRegistryOwner {
    var saysYes = false
    var folder: Uri? = null
    val asked = mutableListOf<String>()

    override val activityResultRegistry =
      object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
          if (contract is ActivityResultContracts.RequestPermission) {
            asked += input as String
            if (saysYes) shadowOf(application).grantPermissions(input)
            dispatchResult(requestCode, saysYes)
          } else {
            dispatchResult(requestCode, folder)
          }
        }
      }
  }
}
