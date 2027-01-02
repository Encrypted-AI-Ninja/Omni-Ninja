package com.example.ime

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.media.AudioManager
import android.text.InputType
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.example.FakeGoogle
import com.example.FakeGoogle.Companion.answer
import com.example.PhoneKeyStore
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.Quiet
import com.example.data.SavedSwitch
import com.example.debug.forgetSharedFolders
import com.example.ears.Kind
import com.example.ears.Unread
import com.example.ears.Waiting
import com.example.files.OrganizerActivity
import com.example.grab.CaptureActivity
import com.example.grab.Catches
import com.example.grab.SnipActivity
import com.example.grab.TextReader
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.paper.PaperActivity
import com.example.voice.FakePhoneVoice
import com.example.voice.FakePlayer
import com.example.voice.Speaker
import com.example.voice.VoiceSource
import com.example.voice.Voices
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The strip, the drawer behind the arrow, and everything that they lead to. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class KeyboardToolsTest {
  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val google = FakeGoogle()
  private val phone by lazy { OpenKeyboard(rule, google) }

  private val story = PLAIN or InputType.TYPE_TEXT_FLAG_MULTI_LINE

  @Before fun begin() = forgetSharedFolders()

  @After
  fun end() {
    Unread.show(emptyList())
    TextReader.use(null)
    Catches(phone.context).dropAll()
  }

  private fun key() = runBlocking { BrainKey(phone.context, Brain.Gemini).save("AIzaNotARealKey") }

  private fun started() = phone.phone.started.map { it.component }

  private fun screen(kind: Class<*>) = ComponentName(phone.context, kind)

  private fun tool(tool: Tool) = rule.onNodeWithTag("tool_${tool.name}").performScrollTo().performClick().also { phone.settle() }

  // --- Strip and drawer ---

  @Test
  fun `the arrow opens the drawer with everything that is not in the strip, and closes it again`() {
    phone.open()
    phone.find("q").assertExists()

    phone.tap("More tools")
    for (one in phone.keyboard.settings.drawer) rule.onNodeWithTag("tool_${one.name}").assertExists()
    rule.onNodeWithTag("tool_${Tool.Undo.name}").assertDoesNotExist()
    phone.find("q").assertDoesNotExist()

    phone.tap("Close the drawer")
    phone.find("q").assertExists()
  }

  @Test
  fun `the strip shows what the user has chosen, in their order, and hidden tools are nowhere`() {
    phone.settings.change { it.copy(strip = listOf(Tool.Camera, Tool.Undo), hidden = setOf(Tool.Ai, Tool.Snip)) }
    phone.open()

    phone.find("Take a picture").assertExists()
    phone.find("AI CORE").assertDoesNotExist()
    phone.tap("More tools")
    rule.onNodeWithTag("tool_${Tool.Ai.name}").assertDoesNotExist()
    rule.onNodeWithTag("tool_${Tool.Snip.name}").assertDoesNotExist()
    rule.onNodeWithTag("tool_${Tool.Clipboard.name}").assertExists()
  }

  @Test
  fun `a strip with everything in it can be pushed sideways`() {
    phone.settings.change { it.copy(strip = Tool.entries) }
    phone.open()

    rule.onNodeWithTag("strip_scroll").assertExists()
    phone.find("Other keyboards").performScrollTo().performClick()
    assertEquals(listOf("keyboards"), phone.phone.opened)
  }

  @Test
  fun `tools that need another screen open it, and the drawer is closed when the user comes back`() {
    phone.open()
    for ((one, screen) in
      listOf(
        Tool.Camera to CaptureActivity::class.java,
        Tool.Photos to CaptureActivity::class.java,
        Tool.Snip to SnipActivity::class.java,
        Tool.GrabText to SnipActivity::class.java,
        Tool.Batch to OrganizerActivity::class.java,
      )) {
      phone.tap("More tools")
      tool(one)
      assertEquals("$one", screen(screen), started().last())
      assertEquals(Panel.None, phone.keyboard.panel)
    }
  }

  @Test
  fun `on a locked phone no screen opens and no message shows`() {
    shadowOf(phone.context.getSystemService(KeyguardManager::class.java)).setIsDeviceLocked(true)
    Unread.show(listOf(Waiting("1", Kind.Texts, "Uncle Bob", "Secret", 1, 1, null, null)))
    phone.open()

    phone.tap("Attach one file")
    assertEquals(0, started().size)
    phone.waitFor(Keyboard.LOCKED)
    phone.tap("Close the message", "More tools")
    tool(Tool.Messages)
    phone.find("Secret").assertDoesNotExist()
  }

  // --- X-Ray ---

  @Test
  fun `holding X-Ray looks through the keyboard only as long as the finger stays`() {
    phone.open()
    rule.onNodeWithTag("x_ray").performTouchInput { down(center) }
    rule.waitForIdle()
    assertTrue(phone.keyboard.isXRay)
    phone.find("q").assertExists()

    rule.onNodeWithTag("x_ray").performTouchInput { advanceEventTime(900); up() }
    rule.waitForIdle()
    assertFalse(phone.keyboard.isXRay)
  }

  @Test
  fun `two quick taps keep it, the keys go on typing, and one more tap ends it`() {
    phone.open()
    rule.onNodeWithTag("x_ray").performTouchInput { down(center); advanceEventTime(50); up(); advanceEventTime(90); down(center); advanceEventTime(50); up() }
    rule.waitForIdle()
    assertTrue(phone.keyboard.isXRayLocked)

    phone.tap("h", "i")
    assertEquals("hi", phone.text)
    phone.close()
    assertTrue("also in the next field", phone.keyboard.isXRay)

    rule.onNodeWithTag("x_ray").performTouchInput { down(center); advanceEventTime(50); up() }
    rule.waitForIdle()
    assertFalse(phone.keyboard.isXRay)
  }

  @Test
  fun `a single tap leaves the keyboard as it was`() {
    phone.open()
    rule.onNodeWithTag("x_ray").performTouchInput { down(center); advanceEventTime(50); up() }
    rule.waitForIdle()

    assertFalse(phone.keyboard.isXRay || phone.keyboard.isXRayLocked)
  }

  // --- Incognito ---

  @Test
  fun `under the incognito shield nothing is kept and no AI is asked, in any app`() {
    key()
    phone.open(PLAIN, "hello there")
    phone.tap("x")
    phone.tap("More tools")
    tool(Tool.Incognito)
    assertTrue(SavedSwitch.incognito(phone.context).isOn)
    phone.find("Undo").assertIsNotEnabled()

    phone.tap("Close the drawer", "s", "e", "c", "AI CORE")
    phone.waitForPart(AiCore.INCOGNITO.take(20))
    assertEquals(0, google.requests.size)
    phone.find("Undo").assertIsNotEnabled()

    phone.open(PLAIN, app = "com.example.other")
    val pill = "The incognito shield is up. Tap to take it down."
    phone.waitFor(pill)
    phone.tap(pill)
    phone.waitUntil { !phone.keyboard.isIncognito }
    phone.tap("a")
    phone.find("Undo").assertIsEnabled()
  }

  // --- What is heard ---

  @Test
  fun `the microphone does not listen to what is being read, and stays shut while the recorder runs`() {
    val own = FakePhoneVoice()
    FakePlayer.holds = true
    try {
      Voices.use(Voices(phone.context, Speaker(phone.context) { FakePlayer(it) }, own))
      phone.open(PLAIN, "Dear clinic")
      rule.runOnIdle { phone.keyboard.readAloud() }
      phone.waitUntil { phone.keyboard.live.isReading && own.read.isNotEmpty() }
      rule.runOnIdle { phone.keyboard.startDictation() }
      phone.waitUntil { !phone.keyboard.live.isReading }

      shadowOf(phone.context as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)
      rule.runOnIdle { phone.keyboard.dictation.stop(); phone.keyboard.record() }
      phone.waitUntil { phone.keyboard.recorder.length.value != null }
      rule.runOnIdle { phone.keyboard.startDictation() }
      assertEquals(Keyboard.RECORDING, phone.keyboard.notice)
      assertFalse(phone.keyboard.dictation.isOn)
      phone.tap("x")
      assertTrue("the keys would click into the memo", Quiet.isListening.value)
      rule.runOnIdle { phone.keyboard.recorder.stop() }
      phone.waitUntil { !Quiet.isListening.value }
    } finally {
      FakePlayer.holds = false
      Voices.use(null)
    }
  }

  @Test
  fun `during a call nothing is read out, and the keyboard says why`() {
    phone.context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
    phone.open(PLAIN, "Dear clinic")
    rule.runOnIdle { phone.keyboard.readAloud() }

    assertEquals(Keyboard.ON_CALL, phone.keyboard.notice)
    assertFalse(phone.keyboard.live.isReading)
  }

  @Test
  fun `only what is read to the user shows as reading, and a message is read by the phone itself`() {
    Settings.allowEars(phone.context)
    Unread.show(listOf(Waiting("1", Kind.Texts, "Uncle Bob", "Call me back", 1, 1, null, null)))
    val own = FakePhoneVoice()
    FakePlayer.holds = true
    try {
      Voices.use(Voices(phone.context, Speaker(phone.context) { FakePlayer(it) }, own))
      Voices.source(phone.context).value = VoiceSource.Gemini
      phone.open()
      phone.waitFor("1 unread text. Tap to read.")
      phone.tap("1 unread text. Tap to read.", "READ")

      phone.waitFor("Reading aloud. Tap to stop.")
      phone.waitUntil { own.read.isNotEmpty() }
      assertEquals(0, google.requests.size)
      phone.tap("Reading aloud. Tap to stop.")
      phone.waitUntil { !phone.keyboard.live.isReading }
    } finally {
      FakePlayer.holds = false
      Voices.use(null)
    }
  }

  @Test
  fun `a memo that ends with the keyboard says so the next time, and its red sign stays while the keyboard hides`() {
    shadowOf(phone.context as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    phone.open()
    phone.tap("More tools")
    tool(Tool.Recorder)
    phone.waitUntil { phone.keyboard.recorder.length.value != null }
    fun signs() = rule.onAllNodes(hasContentDescription("Recording for", substring = true)).fetchSemanticsNodes().size
    phone.waitUntil { signs() == 1 }
    rule.runOnIdle { phone.keyboard.lockXRay(true) }
    rule.waitForIdle()
    assertEquals("nobody may forget that it records", 1, signs())
    rule.runOnIdle { phone.keyboard.lockXRay(false) }

    phone.close()
    phone.waitUntil { !phone.keyboard.recorder.isOn && phone.keyboard.recorder.length.value == null }
    phone.open()
    phone.waitFor(Keyboard.MEMO_ENDED)
  }

  @Test
  fun `the detonator also takes the last copy out of the clipboard history`() {
    phone.open()
    val clipboard = phone.context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("", "nobody may see this"))
    phone.waitUntil { phone.keyboard.clips == listOf("nobody may see this") }

    rule.runOnIdle { phone.keyboard.detonate() }
    phone.waitUntil { phone.keyboard.clips.isEmpty() }
  }

  // --- The detonator ---

  @Test
  fun `the detonator takes what was typed, the undo steps and everything that was caught, and leaves the rest alone`() {
    Catches(phone.context).add("words from a picture")
    phone.open(PLAIN, "Dear clinic, ")
    phone.tap("s", "e", "c", "r", "e", "t")
    phone.tap("More tools")
    rule.runOnIdle { phone.keyboard.detonate() }
    phone.settle()

    assertFalse(phone.text, "secret" in phone.text)
    assertEquals(Panel.None, phone.keyboard.panel)
    phone.find("Undo").assertIsNotEnabled()
    assertNull(phone.keyboard.caughtWords)
    assertTrue(Touch.Boom in phone.phone.felt)
  }

  // --- Reviewing several paragraphs ---

  @Test
  fun `a text of several paragraphs opens in the review window, and REPLACE puts the better one in its place`() {
    key()
    google.respond = { 200 to answer("<p1>Hello there.</p1>\n<p2>How are you?</p2>") }
    phone.open(story, "helo ther\n\nhow r u")

    phone.tap("AI CORE")
    rule.onNodeWithTag("paragraph_1").assertExists()
    phone.find("REPLACE").assertIsNotEnabled()
    phone.tap("PROOFREAD")
    phone.waitFor("Hello there.")
    phone.tap("REPLACE")

    assertEquals("Hello there.\n\nHow are you?", phone.text)
    phone.tap("Undo")
    assertEquals("helo ther\n\nhow r u", phone.text)
  }

  @Test
  fun `a single paragraph goes straight to the AI, and a password never opens in the window`() {
    phone.open(PLAIN, "just one line")
    phone.tap("AI CORE")
    assertEquals(Panel.AiCore, phone.keyboard.panel)

    phone.open(PASSWORD, "hunter2")
    phone.tap("More tools")
    tool(Tool.Review)
    rule.onNodeWithTag("review_problem").assertTextContains(AiCore.PRIVATE, substring = true)
    phone.find("hunter2").assertDoesNotExist()
  }

  @Test
  fun `a text that the app changed in the meantime is not replaced`() {
    key()
    google.respond = { 200 to answer("<p1>Hello there.</p1>\n<p2>Bye.</p2>") }
    phone.open(story, "helo ther\nbye")
    phone.tap("AI CORE", "PROOFREAD")
    phone.waitFor("Hello there.")
    phone.change("something else")
    phone.tap("REPLACE")

    assertEquals("something else", phone.text)
    rule.onNodeWithTag("review_problem").assertExists()
  }

  @Test
  fun `turning or unfolding the phone keeps the review and a half-typed reply, and another field does not get them`() {
    key()
    google.respond = { 200 to answer("<p1>Hello there.</p1>\n<p2>How are you?</p2>") }
    phone.open(story, "helo ther\n\nhow r u")
    phone.tap("AI CORE", "PROOFREAD")
    phone.waitFor("Hello there.")

    phone.close()
    phone.open(story, "helo ther\n\nhow r u")
    phone.find("Hello there.").assertExists()
    phone.open(story, "something else\n\nentirely")
    phone.find("Hello there.").assertDoesNotExist()

    val bob = Waiting("1", Kind.Texts, "Uncle Bob", "Dinner?", 1, 1, null, null)
    rule.runOnIdle { phone.keyboard.show(Panel.Messages); phone.keyboard.replies.answer(bob) }
    phone.close()
    phone.open(story, "something else\n\nentirely")
    assertEquals(bob, phone.keyboard.replies.to)
    phone.open(story, "", app = "com.example.other")
    assertNull(phone.keyboard.replies.to)
  }

  // --- Messages ---

  @Test
  fun `unread messages are counted above the keys, and the pill leads to them`() {
    Settings.allowEars(phone.context)
    Unread.show(listOf(Waiting("1", Kind.Texts, "Uncle Bob", "Call me back", 1, 3, null, null), Waiting("2", Kind.Gmail, "The clinic", "Your results", 2, 1, null, null)))
    phone.open()

    phone.waitFor("3 unread texts. Tap to read.")
    phone.find("1 unread mail in Gmail. Tap to read.").assertExists()
    phone.tap("3 unread texts. Tap to read.")
    phone.find("Call me back").assertExists()
    phone.find("Your results").assertExists()
    rule.onNode(hasText("REPLY")).assertDoesNotExist()
  }

  private object Settings {
    fun allowEars(context: android.content.Context) = set(context, "${context.packageName}/com.example.ears.NinjaEars")

    /** A library remembers the last answer until there is another one, and nothing at all does not count. */
    fun forbidEars(context: android.content.Context) = set(context, "")

    private fun set(context: android.content.Context, who: String) = android.provider.Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", who)
  }

  @Test
  fun `before Android has allowed it, the panel says what it is for, and leads to the switch`() {
    Settings.forbidEars(phone.context)
    phone.open()
    phone.tap("More tools")
    tool(Tool.Messages)

    phone.tap("ALLOW IT")
    assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, phone.phone.started.single().action)
  }

  // --- What was caught ---

  @Test
  fun `words from a picture wait above the keys until they are put in`() {
    phone.open(PLAIN, "Total: ")
    Catches(phone.context).add("42 dollars")
    phone.waitFor("42 dollars")
    phone.tap("INSERT")

    assertEquals("Total: 42 dollars", phone.text)
    rule.onNodeWithTag("caught").assertDoesNotExist()
  }

  @Test
  fun `a caught file can be dropped`() {
    phone.open()
    val catches = Catches(phone.context)
    val file = catches.place("letter.pdf").apply { writeText("x") }
    catches.add(file, "application/pdf")
    phone.waitFor("letter.pdf")
    phone.find("WORDS").assertDoesNotExist()
    phone.tap("DROP")

    assertFalse(file.exists())
    rule.onNodeWithTag("caught").assertDoesNotExist()
  }

  // --- Paper, sound and the red button ---

  @Test
  fun `the text goes on paper, but not out of a password field`() {
    phone.open(PASSWORD, "hunter2")
    phone.tap("More tools")
    tool(Tool.Pdf)
    assertEquals(0, started().size)
    phone.waitFor(Keyboard.PRIVATE)

    phone.open(PLAIN, "Dear clinic")
    phone.tap("More tools")
    tool(Tool.Pdf)
    assertEquals(screen(PaperActivity::class.java), started().single())
  }

  @Test
  fun `a password is not read aloud, and an empty field says so`() {
    phone.open(PASSWORD, "hunter2")
    phone.tap("More tools")
    tool(Tool.ReadAloud)
    phone.waitFor(Keyboard.PRIVATE)

    phone.open(PLAIN)
    phone.tap("More tools")
    tool(Tool.ReadAloud)
    phone.waitFor(Review.NOTHING)
  }

  @Test
  fun `the red button asks for the microphone first, shows that it records, and stops when the keyboard goes`() {
    phone.open()
    phone.tap("More tools")
    tool(Tool.Recorder)
    assertEquals(listOf("microphone"), phone.phone.opened)

    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    tool(Tool.Recorder)
    phone.waitUntil { phone.keyboard.recorder.isOn }
    phone.waitUntil { rule.onAllNodes(hasContentDescription("Recording for", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    phone.close()
    phone.waitUntil { !phone.keyboard.recorder.isOn }
  }

  @Test
  fun `the drawer and its tools are still readable with very large letters`() {
    phone.fontScale = 2f
    phone.open()
    phone.tap("More tools")

    tool(Tool.Diagnostics)
    assertNotEquals(Panel.Drawer, phone.keyboard.panel)
    assertEquals(Panel.Diagnostics, phone.keyboard.panel)
  }

  @Test
  fun `a tool that is on says so`() {
    SavedSwitch.incognito(phone.context).isOn = true
    phone.open()
    phone.tap("More tools")

    rule.onNodeWithTag("tool_${Tool.Incognito.name}").performScrollTo().assertIsSelected()
  }
}
