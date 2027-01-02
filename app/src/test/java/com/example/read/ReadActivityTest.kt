package com.example.read

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.FakeChatServer
import com.example.FakeModel
import com.example.MainActivity
import com.example.PhoneKeyStore
import com.example.QuietMainThread
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.LocalBrain
import com.example.data.LocalModel
import com.example.data.Quiet
import com.example.data.SavedSwitch
import com.example.data.SlotFourBrain
import com.example.ime.KeyboardSettingsActivity
import com.example.voice.FakePhoneVoice
import com.example.voice.FakePlayer
import com.example.voice.Speaker
import com.example.voice.Voices
import java.time.Duration
import kotlinx.coroutines.runBlocking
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class ReadActivityTest {
  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createEmptyComposeRule()
  @get:Rule(order = 2) val quietMainThread = QuietMainThread()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val cypher = FakeBrain("Cypher")
  private val sugartaint = FakeBrain("Sugartaint")
  private val vector = FakeBrain("Vector")
  private val voice = FakePhoneVoice()
  private val players = mutableListOf<FakePlayer>()
  private var window: ActivityController<ReadActivity>? = null

  @Before
  fun prepare() {
    Quiet.isListening.value = false
    FakePlayer.holds = false
    val speaker = Speaker.of(app) { sound -> FakePlayer(sound).also { players += it } }
    Voices.use(Voices(app, speaker, voice))
    ReadActivity.make = { app, scope ->
      Reader(app, scope, Brains(app, cypher, sugartaint, vector, SlotFourBrain(app, FakeChatServer().chat)), LocalBrain(app, FakeModel().apply { status = LocalModel.Status.Missing }), Voices.of(app))
    }
  }

  @After
  fun cleanUp() {
    FakePlayer.holds = false
    window?.close()
    ReadActivity.make = ReadActivity::reader
    Voices.use(null)
    Speaker.forget()
  }

  // --- In Android's menus ---

  @Test
  fun `it stands in the menu over highlighted text, and in the share menu`() {
    for (action in listOf(Intent.ACTION_PROCESS_TEXT, Intent.ACTION_SEND)) {
      val entry = app.packageManager.queryIntentActivities(Intent(action).setType("text/plain"), PackageManager.MATCH_DEFAULT_ONLY).single { it.activityInfo.name == ReadActivity::class.java.name }

      assertEquals(action, "Omni Ninja — Read & Analyze", entry.loadLabel(app.packageManager).toString())
      assertTrue("not open to other apps", entry.activityInfo.exported)
      assertNull("nobody else has this permission", entry.activityInfo.permission)
    }
  }

  @Test
  fun `it belongs to the other app's screen and not to the app's own ones`() {
    val info = app.packageManager.getActivityInfo(ComponentName(app, ReadActivity::class.java), 0)

    assertNotEquals(app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0).taskAffinity, info.taskAffinity)
    assertTrue("in the list of recent apps", info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    // With any other mode Android would tell the other app at once that there is no result.
    assertEquals(ActivityInfo.LAUNCH_MULTIPLE, info.launchMode)
    val isSeeThrough = app.obtainStyledAttributes(info.theme, intArrayOf(android.R.attr.windowIsTranslucent))
    assertTrue("hides the page behind it", isSeeThrough.getBoolean(0, false))
    isSeeThrough.recycle()
  }

  // --- The text ---

  @Test
  fun `the highlighted text arrives, folded up if it is long`() {
    val words = "The first words. " + "Many more words. ".repeat(100) + "The last words."
    open(highlighted(words))

    node("read_picked").assertTextContains("The first words.", substring = true)
    assertEquals(0, rule.onAllNodes(hasText("The last words.", substring = true)).fetchSemanticsNodes().size)

    tap("read_open")
    assertEquals(1, rule.onAllNodes(hasText("The last words.", substring = true)).fetchSemanticsNodes().size)
    tap("read_open")
    assertEquals(0, rule.onAllNodes(hasText("The last words.", substring = true)).fetchSemanticsNodes().size)
  }

  @Test
  fun `a shared text arrives too`() {
    open(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Dear customer."))

    node("read_picked").assertTextContains("Dear customer.")
    assertEquals(0, rule.onAllNodesWithTag("read_about_text").fetchSemanticsNodes().size)
    assertEquals(0, rule.onAllNodesWithTag("read_open").fetchSemanticsNodes().size)
  }

  @Test
  fun `the address of a page alone is no page, and it says so`() {
    SavedSwitch(app, "read_by_itself").isOn = true
    open(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://example.com/letter"))

    node("read_about_text").assertTextContains(Reader.ONLY_ADDRESS)
    rule.waitForIdle()
    assertEquals(emptyList<String>(), voice.read)
  }

  @Test
  fun `without a text it says what to do and offers only the way out`() {
    for (empty in listOf(highlighted(" \n"), Intent(Intent.ACTION_PROCESS_TEXT), Intent())) {
      open(empty)

      node("read_nothing").assertIsDisplayed()
      assertEquals(0, rule.onAllNodesWithTag("read_aloud").fetchSemanticsNodes().size)
      tapText("CLOSE")
      assertTrue(activity.isFinishing)
      window!!.close()
      window = null
    }
  }

  @Test
  fun `a hundred thousand letters are shown, opened, read and sent`() {
    saveKeys(Brain.Gemini)
    FakePlayer.holds = true
    val words = (1..1_000).joinToString("\n") { "Line $it of a letter that somebody has written to make others tired. And it goes on." + "!".repeat(it % 30) }.padEnd(100_000, 'x').take(100_000)
    open(highlighted(words))

    node("read_picked").assertTextContains("Line 1 of", substring = true)
    node("read_about_text").assertTextContains(Reader.CUT_OFF)
    tap("read_open")
    node("read_picked").performScrollToIndex(pieces(words).lastIndex)
    assertTrue(rule.onAllNodes(hasText("xxx", substring = true)).fetchSemanticsNodes().isNotEmpty())

    tap("read_aloud")
    until { players.size == 1 && players[0].starts == 1 }
    tap("read_aloud")
    until { players[0].stops == 1 }

    tap("read_Explain")
    waitFor("read_answer")
    assertTrue(words in cypher.asked.single().text)
  }

  @Test
  fun `a very long answer without a single line break can be read to its end`() {
    saveKeys(Brain.Gemini)
    cypher.respond = { BrainReply.Answer("word ".repeat(20_000) + "The end.") }
    open(highlighted("Words"))

    tap("read_Explain")
    waitFor("read_answer")
    node("read_answer").performScrollToIndex(pieces("word ".repeat(20_000) + "The end.").lastIndex)

    assertEquals(1, rule.onAllNodes(hasText("The end.", substring = true)).fetchSemanticsNodes().size)
  }

  @Test
  fun `a text is cut into pieces without losing anything`() {
    assertEquals(listOf("One", "", "Two"), pieces("One\n\nTwo"))
    assertEquals(listOf(""), pieces(""))
    val long = "word ".repeat(1_000).trim()
    assertTrue(pieces(long).size > 1 && pieces(long).all { it.length <= 2_000 })
    assertEquals(long, pieces(long).joinToString(" "))
    assertEquals(5_000, pieces("x".repeat(5_000)).sumOf { it.length })
  }

  // --- The answer ---

  @Test
  fun `the answer is shown, can be copied, and another brain can check it`() {
    saveKeys(Brain.Gemini, Brain.Claude)
    open(highlighted("Words"))

    tap("read_Summarize")
    waitFor("read_answer")
    node("read_title").assertTextContains("SUMMARY FROM SUGARTAINT")
    tap("read_copy")
    assertEquals("Sugartaint reply", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
    node("read_copy").assertTextContains("COPIED")

    tap("read_opinion")
    until { rule.onAllNodes(hasText("Cypher reply")).fetchSemanticsNodes().isNotEmpty() }
    node("read_title").assertTextContains("SECOND OPINION FROM CYPHER")
    node("read_copy").assertTextContains("COPY")
    assertEquals("nobody else is there", 0, rule.onAllNodesWithTag("read_opinion").fetchSemanticsNodes().size)

    tap("read_back")
    node("read_picked").assertTextContains("Words")
  }

  @Test
  fun `the answer goes back into the place of a text that may be changed`() {
    saveKeys(Brain.Gemini)
    open(highlighted("Words ").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false))
    tap("read_Explain")
    waitFor("read_answer")

    tap("read_replace")
    assertFalse("one slip of the finger", activity.isFinishing)
    tap("read_replace")

    assertTrue(activity.isFinishing)
    assertEquals("the way back", "Words", activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals("Cypher reply ", shadowOf(activity).resultIntent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT).toString())
  }

  @Test
  fun `where the text may not be changed nobody offers it`() {
    saveKeys(Brain.Gemini)
    open(highlighted("Words").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true))
    tap("read_Explain")
    waitFor("read_answer")

    assertEquals(0, rule.onAllNodesWithTag("read_replace").fetchSemanticsNodes().size)
    tap("read_close")
    assertTrue(activity.isFinishing)
    assertEquals("the other app keeps its text", Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
  }

  @Test
  fun `in a podcast the line that is spoken lights up`() {
    saveKeys(Brain.Gemini)
    cypher.respond = { BrainReply.Answer("CYPHER: What is it?\nSUGARTAINT: A form.\nCYPHER: By when?") }
    FakePlayer.holds = true
    open(highlighted("Send the form back by June 3."))

    tap("read_Podcast")
    for (i in 0..2) {
      until { players.size == i + 1 && players[i].starts == 1 }
      rule.waitForIdle()
      node("read_line_$i").assertIsSelected().assertIsDisplayed()
      players[i].position = 1e6
    }
    until { rule.onAllNodes(hasText("READ ALOUD")).fetchSemanticsNodes().isNotEmpty() }
  }

  // --- The voice ---

  @Test
  fun `the button reads, turns into STOP, and stops at once`() {
    FakePlayer.holds = true
    open(highlighted("Dear customer. ".repeat(50)))
    node("read_aloud").assertTextContains("READ ALOUD")
    assertEquals("not by itself", emptyList<String>(), voice.read)

    tap("read_aloud")
    until { players.size == 1 && players[0].starts == 1 }
    node("read_aloud").assertTextContains("STOP")
    assertTrue("the screen must not go off", hasScreenOn())

    tap("read_aloud")
    until { players[0].stops == 1 }
    node("read_aloud").assertTextContains("READ ALOUD")
    assertFalse(hasScreenOn())
  }

  @Test
  fun `closing the window ends the voice before Android has even put it away`() {
    FakePlayer.holds = true
    open(highlighted("Dear customer. ".repeat(50)))
    tap("read_aloud")
    until { players.size == 1 && players[0].starts == 1 }

    tap("read_close")
    window!!.pause()

    until { players[0].stops == 1 }
    assertFalse(Voices.of(app).isBusy)
  }

  @Test
  fun `going to another app ends the voice, turning the phone does not`() {
    saveKeys(Brain.Gemini)
    FakePlayer.holds = true
    open(highlighted("Dear customer. ".repeat(50)))
    tap("read_Explain")
    waitFor("read_answer")
    tap("read_aloud")
    until { players.size == 1 && players[0].starts == 1 }

    window!!.recreate()
    rule.waitForIdle()
    node("read_aloud").assertTextContains("STOP")
    assertEquals(0, players[0].stops)
    node("read_answer").assertExists()
    assertEquals("nothing is asked twice", 1, cypher.asked.size)

    window!!.pause().stop()
    until { players[0].stops == 1 }
  }

  // --- When nobody can answer ---

  @Test
  fun `without a key the way to the keys is one tap away, and reading still works`() {
    open(highlighted("Dear customer."))
    waitFor("read_advice")
    node("read_Explain").assertIsNotEnabled()

    tap("read_open_app")
    assertEquals(KeyboardSettingsActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)

    tap("read_aloud")
    until { voice.read.isNotEmpty() }
    assertEquals(listOf("Dear customer."), voice.read)
  }

  @Test
  fun `in offline mode it leads to the app, and a tap says why nothing was sent`() {
    saveKeys(Brain.Gemini)
    SavedSwitch.offlineMode(app).isOn = true
    open(highlighted("Dear customer."))
    waitFor("read_advice")
    tap("read_open_app")
    assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)

    tap("read_Explain")

    waitFor("read_problem")
    node("read_problem").assertTextContains("nothing was sent", substring = true)
    assertEquals(0, cypher.asked.size)
  }

  // --- Small screens and large letters ---

  @Test
  @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
  fun `on a narrow phone with very large letters everything can be reached and nothing is cut off`() = checkEverything()

  @Test
  @Config(qualifiers = "w740dp-h320dp-land-xhdpi")
  fun `on a phone that is held sideways everything can be reached`() = checkEverything()

  @Test
  @Config(qualifiers = "w840dp-h900dp-xhdpi")
  fun `on an unfolded phone everything can be reached`() = checkEverything()

  private fun checkEverything() {
    saveKeys(Brain.Gemini, Brain.Claude, Brain.OpenAi)
    sugartaint.respond = { BrainReply.Answer("The letter wants a form from you. ".repeat(40)) }
    cypher.respond = { BrainReply.Problem("This Gemini key has reached Google's limit for now. Try again in a while.") }
    FakePlayer.holds = true
    open(highlighted("Dear customer. ".repeat(50)))
    until { rule.onAllNodesWithTag("read_brain_Claude").fetchSemanticsNodes().isNotEmpty() }
    checkLabels()
    for (tag in listOf("read_close", "read_aloud")) node(tag).assertIsDisplayed()
    for (tag in listOf("read_Explain", "read_Summarize", "read_Podcast", "read_brain_auto", "read_brain_Gemini", "read_brain_Claude", "read_brain_OpenAi", "switch_read_by_itself", "read_open")) {
      node(tag).performScrollTo().assertIsDisplayed()
    }

    tap("read_Explain")
    waitFor("read_answer")
    checkLabels()
    for (tag in listOf("read_close", "read_aloud", "read_title")) node(tag).assertIsDisplayed()
    for (tag in listOf("read_copy", "read_replace", "read_opinion", "read_back")) node(tag).performScrollTo().assertIsDisplayed()
    // Three lines at least, also when there is hardly any room.
    assertTrue("no room for the answer", node("read_answer").performScrollTo().fetchSemanticsNode().boundsInRoot.height > 3 * 18.5f * app.resources.displayMetrics.scaledDensity)

    tap("read_back")
    tap("read_brain_Gemini")
    tap("read_Explain")
    waitFor("read_problem")
    checkLabels()
    for (tag in listOf("read_again", "read_back")) node(tag).performScrollTo().assertIsDisplayed()
  }

  /** No text is cut off, and none sticks out of its button. */
  private fun checkLabels() {
    val isText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    val isControl = SemanticsMatcher("is a button") { it.config.getOrNull(SemanticsProperties.Role) in listOf(Role.Button, Role.RadioButton, Role.Switch) }
    val labels = rule.onAllNodes(isText and hasAnyAncestor(hasTestTag("read_card")), useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue(labels.size > 4)
    val misfits = labels.mapNotNull { label ->
      val layout = label.textLayout()
      val control = generateSequence(label.parent) { it.parent }.firstOrNull { isControl.matches(it) }
      when {
        layout.didOverflowHeight || layout.lineCount == 1 && layout.multiParagraph.maxIntrinsicWidth > layout.size.width -> "${layout.layoutInput.text} is cut off"
        control != null && label.boundsInWindow.width > control.boundsInWindow.width -> "${layout.layoutInput.text} sticks out"
        else -> null
      }
    }
    assertEquals("", misfits.joinToString("\n"))
  }

  private fun SemanticsNode.textLayout(): TextLayoutResult = mutableListOf<TextLayoutResult>().also { config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()

  // --- Helpers ---

  private val activity get() = window!!.get()

  private fun highlighted(words: String) = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, words)

  /** As an app opens it that waits for the result. */
  private fun open(intent: Intent) {
    window = Robolectric.buildActivity(ReadActivity::class.java, intent.setClass(app, ReadActivity::class.java))
    shadowOf(activity).setCallingActivity(ComponentName("com.example.browser", "Page"))
    window!!.setup()
    rule.waitForIdle()
  }

  private fun node(tag: String) = rule.onNodeWithTag(tag)

  private fun tap(tag: String) {
    val node = node(tag)
    if (tag !in listOf("read_aloud", "read_close")) node.performScrollTo()
    node.performClick()
    rule.waitForIdle()
  }

  private fun tapText(text: String) {
    rule.onNode(hasText(text)).performClick()
    rule.waitForIdle()
  }

  private fun waitFor(tag: String) {
    until { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
  }

  /** Lets the phone's clock go on, or else no voice would ever get to its end. */
  private fun until(isTrue: () -> Boolean) {
    rule.waitUntil(20_000) {
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
      isTrue()
    }
    rule.waitForIdle()
  }

  private fun hasScreenOn(): Boolean {
    fun isOn(view: View): Boolean = view.keepScreenOn || view is android.view.ViewGroup && (0 until view.childCount).any { isOn(view.getChildAt(it)) }
    return isOn(activity.window.decorView)
  }

  private fun saveKeys(vararg brains: Brain) = runBlocking {
    val keys = mapOf(Brain.Gemini to "AIzaNotARealKey", Brain.Claude to "sk-ant-not-a-real-key", Brain.OpenAi to "sk-not-a-real-key")
    for (brain in brains) assertNull(BrainKey(app, brain).save(keys.getValue(brain)))
  }
}
