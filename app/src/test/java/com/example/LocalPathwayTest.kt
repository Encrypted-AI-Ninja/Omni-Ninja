package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalBrain
import com.example.data.LocalModel.Status
import com.example.data.LocalModel.Trouble
import com.example.data.Pathways
import com.example.ui.LocalPathway
import com.example.ui.PathwaySettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp-xhdpi")
class LocalPathwayTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val pathways = Pathways(context)
  private val model = FakeModel()
  private val row
    get() = composeTestRule.onNodeWithTag("switch_pathway_local")

  @Test
  fun `a phone without an AI of its own shows a badge and a switch that rests`() {
    pathways.local.isOn = true // Came along from the user's last phone.
    composeTestRule.setContent { PathwaySettings() }

    waitFor("NOT ON THIS PHONE")
    row.assertIsOff().assertIsNotEnabled()
  }

  @Test
  fun `a phone that has one is ready at once`() {
    show()
    waitFor("READY")
    row.assertIsOff().performClick()
    row.assertIsOn()
    assertTrue(pathways.local.isOn)
  }

  @Test
  fun `the download only starts with a tap, and shows how far it is`() {
    val half = CompletableDeferred<Unit>()
    model.status = Status.CanDownload
    model.download = flow {
      emit(0.5f)
      half.await()
      model.status = Status.Ready
    }
    show()
    waitFor("NEEDS A DOWNLOAD")
    row.performClick()
    composeTestRule.onNodeWithText("NEEDS A DOWNLOAD").assertExists()

    composeTestRule.onNodeWithText("DOWNLOAD").performClick()
    waitFor("ON ITS WAY: 50%")
    composeTestRule.onNodeWithText("DOWNLOAD").assertDoesNotExist()
    half.complete(Unit)
    waitFor("READY")
  }

  @Test
  fun `a failed download says why`() {
    model.status = Status.CanDownload
    model.download = flow { throw Trouble(Trouble.Kind.DiskFull) }
    show()
    waitFor("NEEDS A DOWNLOAD")
    composeTestRule.onNodeWithText("DOWNLOAD").performClick()

    waitFor("The phone has too little free space for it.")
    composeTestRule.onNodeWithText("DOWNLOAD").assertExists()
    assertFalse(pathways.local.isOn)
  }

  private fun show() {
    val brain = LocalBrain(context, model)
    composeTestRule.setContent { Column { LocalPathway(pathways, brain) } }
  }

  private fun waitFor(text: String) =
    composeTestRule.waitUntil("\"$text\" to show", 5_000) { composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}
