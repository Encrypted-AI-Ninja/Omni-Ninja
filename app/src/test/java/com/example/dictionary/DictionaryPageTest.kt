package com.example.dictionary

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.FilePicker
import com.example.PhoneKeyStore
import com.example.data.SavedSwitch
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The dictionary's page. The screen is extra tall, so that nothing has to scroll. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h9000dp-xhdpi")
class DictionaryPageTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val dictionary = LivingDictionary(app)
  private var fontScale = 1f

  @Test
  fun `the card tells how much is known and leads to the page`() {
    runBlocking { dictionary.merge(listOf(Book(listOf(Entry("cal vara", "Kalvara", isAnywhere = true, byHand = 2, changed = 1), Entry("spiral", "squirrel", byHand = 1, changed = 1))))) }
    show { DictionaryCard() }

    waitFor("1 OF 2 IN USE")
    tap("dictionary_open")
    assertEquals(DictionaryActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
  }

  @Test
  fun `a word is added, found, changed and deleted`() {
    open()
    tap("dictionary_add")
    write("entry_heard", "Cal vara")
    write("entry_meant", "Kalvara")
    tap("entry_save")
    waitFor("The phone hears: cal vara")
    rule.onNodeWithText("In use everywhere.").assertExists()

    write("dictionary_search", "KALVARA")
    rule.onNodeWithTag("entry_cal vara").assertExists()
    rule.onNodeWithTag("dictionary_search").performTextReplacement("zebra")
    rule.waitForIdle()
    assertEquals(0, count("entry_cal vara"))
    rule.onNodeWithTag("dictionary_search").performTextReplacement("")

    tap("edit_cal vara")
    tap("entry_anywhere")
    write("entry_context", "claim, money")
    tap("entry_stays")
    tap("entry_save")
    waitFor("In use near: claim, money.")
    rule.onNodeWithText("Stays on this phone.").assertExists()

    tap("delete_cal vara")
    waitUntil { count("entry_cal vara") == 0 }
    assertEquals(emptyList<Entry>(), book().entries)
  }

  @Test
  fun `what is missing is explained, and cancel changes nothing`() {
    open()
    tap("dictionary_add")
    tap("entry_save")
    waitUntil { count("entry_problem") == 1 }
    write("entry_heard", "spiral")
    write("entry_meant", "squirrel")
    tap("entry_anywhere")
    tap("entry_save")
    waitFor("Write a word that is near it, or switch on \"Everywhere\".")

    tap("entry_cancel")
    assertEquals(emptyList<Entry>(), book().entries)
  }

  @Test
  fun `each entry says what it does and why`() {
    val spiral = Entry("spiral", "squirrel")
    assertEquals("Still learning. Correct it once more, and I use it.", stateOf(spiral.copy(byHand = 1)))
    assertEquals("In use near: tree, mascot. Corrected 2 times.", stateOf(spiral.copy(byHand = 2, context = "tree mascot")))
    assertTrue(stateOf(spiral.copy(byHand = 2)).startsWith("An everyday word"))
    assertTrue(stateOf(spiral.copy(byHand = 2, undone = 1)).startsWith("Resting"))
  }

  @Test
  fun `forgetting everything takes two taps`() {
    runBlocking { dictionary.save("cal vara", "Kalvara", "", isAnywhere = true, staysHere = false) }
    open()
    tap("dictionary_clear")
    assertEquals(1, book().entries.size)
    tap("dictionary_keep")
    tap("dictionary_clear")
    tap("dictionary_clear")

    waitFor("Nothing yet.", isPart = true)
    assertEquals(emptyList<Entry>(), book().entries)
  }

  @Test
  fun `the switches switch`() {
    open()
    for (tag in listOf("dictionary_learns", "dictionary_applies", "dictionary_drops_noise")) tap(tag)
    assertEquals(listOf(false, false, false), listOf(LivingDictionary.learns(app), LivingDictionary.applies(app), LivingDictionary.dropsNoise(app)).map { it.isOn })
  }

  @Test
  fun `noise lines can be added, switched off and deleted`() {
    open()
    write("noise_line", "And now the weather")
    tap("noise_add")
    waitUntil { count("noise_and now the weather") == 1 }
    tap("noise_stop resisting")
    tap("noise_delete_get on the ground")

    waitUntil { count("noise_get on the ground") == 0 }
    assertFalse(book().noise.single { it.line == "stop resisting" }.isOn)
  }

  // --- The computer ---

  @Test
  fun `a folder is picked and synced, and private words are counted`() {
    val folder = SyncedFolder.add(app, "08_OmniNinja_Proton_Bridge")
    runBlocking {
      dictionary.save("cal vara", "Kalvara", "", isAnywhere = true, staysHere = false)
      dictionary.save("my mail", "somebody@example.com", "", isAnywhere = true, staysHere = false)
    }
    open(FilePicker(folder.uri))
    rule.onNodeWithTag("sync_private").assertTextContains("1 word with something private in it stays on this phone.", substring = true)
    rule.onNodeWithTag("sync_now").assertIsNotEnabled()

    tap("sync_pick_Bridge")
    rule.onNodeWithTag("sync_folder_Bridge").assertTextContains("Goes into: 08 OmniNinja Proton Bridge.")
    tap("sync_now")
    waitFor("Proton folder: done. The file is up to date.")
    assertTrue("Kalvara" in folder.file.readText())

    tap("sync_pick_Bridge")
    assertFalse(DictionarySync(app).hasFolder)
    assertTrue("the file stays", folder.file.exists())
  }

  @Test
  fun `the shield is a reason not to sync`() {
    DictionarySync(app).pick(SyncPlace.Drive, SyncedFolder.add(app, "Drive").uri)
    SavedSwitch.incognito(app).isOn = true
    open()
    tap("sync_now")
    waitFor("The incognito shield is up. Take it down first.")
  }

  // --- Large letters ---

  @Test
  @Config(qualifiers = "w320dp-h20000dp-xhdpi")
  fun `everything fits on a narrow phone with large letters`() {
    fontScale = 2f
    runBlocking { dictionary.save("cal vara", "Kalvara", "", isAnywhere = true, staysHere = false) }
    open()
    tap("edit_cal vara")

    for (tag in listOf("dictionary_learns", "dictionary_add", "entry_save", "entry_cancel", "noise_add", "sync_now", "sync_share", "dictionary_clear")) {
      val place = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
      assertTrue("$tag: $place", place.left >= 0.dp && place.right <= 320.dp && place.bottom - place.top >= 48.dp)
    }
  }

  // --- How it is done ---

  private fun open(picker: FilePicker = FilePicker()) {
    show(picker) { DictionaryPage {} }
    waitUntil { count("dictionary_page") == 1 }
  }

  private fun show(picker: FilePicker = FilePicker(), content: @Composable () -> Unit) {
    rule.setContent {
      val density = LocalDensity.current.density
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker, LocalDensity provides Density(density, fontScale)) { MyApplicationTheme { content() } }
    }
  }

  private fun tap(tag: String) {
    waitUntil { count(tag) == 1 }
    rule.onNodeWithTag(tag).performClick()
    waitUntil { true }
  }

  private fun write(tag: String, text: String) {
    rule.onNodeWithTag(tag).performTextInput(text)
    rule.waitForIdle()
  }

  private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

  private fun waitFor(text: String, isPart: Boolean = false) = waitUntil { rule.onAllNodes(hasText(text, substring = isPart)).fetchSemanticsNodes().isNotEmpty() }

  private fun waitUntil(isDone: () -> Boolean) = rule.waitUntil(10_000) {
    shadowOf(Looper.getMainLooper()).idle()
    isDone()
  }

  private fun book() = runBlocking { dictionary.load() }
}
