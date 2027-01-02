package com.example.ime

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.InputType
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.core.content.ContextCompat
import com.example.PhoneKeyStore
import com.example.data.SavedSwitch
import com.example.ears.Call
import com.example.ears.Kind
import com.example.ears.Unread
import com.example.ears.Waiting
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.voice.CypherLine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The buttons for texts, calls and mail, and the lines that Cypher says. Both come from the first Ninja Seek. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class CommsTest {
  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val phone by lazy { OpenKeyboard(rule) }
  private val said get() = phone.phone.said

  /** What Android was asked to do with notifications. */
  private val cleared = mutableListOf<String>()
  private val snoozed = mutableListOf<Pair<String, Long>>()

  private val ears =
    object : Unread.Ears {
      override fun clear(keys: List<String>) {
        cleared += keys
        Unread.show(Unread.all.value.filter { it.key !in keys })
      }

      override fun snooze(keys: List<String>, pause: Long) {
        snoozed += keys.map { it to pause }
      }
    }

  @Before
  fun begin() {
    android.provider.Settings.Secure.putString(phone.context.contentResolver, "enabled_notification_listeners", "${phone.context.packageName}/com.example.ears.NinjaEars")
    Unread.ears = ears
  }

  @After
  fun end() {
    Unread.ears = null
    Unread.show(emptyList())
    Unread.show(null as Call?)
  }

  private fun message(key: String, kind: Kind, from: String, count: Int = 1, answer: Notification.Action? = null) = Waiting(key, kind, from, "$from wrote", key.toLong(), count, answer, null)

  private val many
    get() = listOf(message("1", Kind.Texts, "Uncle Bob", 3), message("2", Kind.Messenger, "Aunt May"), message("3", Kind.Gmail, "The clinic", 2), message("4", Kind.Proton, "Proton"), message("5", Kind.Missed, "Grandma", 120))

  // --- The buttons ---

  @Test
  fun `the three buttons are always there, and each counts its own`() {
    phone.open()
    for (name in listOf("Texts", "Calls", "Mail")) phone.find("$name: nothing new").assertExists()

    Unread.show(many)
    phone.waitFor("Texts: 3 unread texts, 1 unread in Messenger")
    phone.find("Calls: 120 missed calls").assertExists()
    phone.find("Mail: 2 unread in Gmail, 1 unread in Proton").assertExists()
    assertEquals("99+", number(120))
  }

  @Test
  fun `a button shows only its own messages, and another tap leads back to the keys`() {
    Unread.show(many)
    phone.open()
    phone.waitFor("Calls: 120 missed calls")

    phone.tap("Mail: 2 unread in Gmail, 1 unread in Proton")
    phone.find("The clinic wrote").assertExists()
    phone.find("Uncle Bob wrote").assertDoesNotExist()
    rule.onNodeWithTag("comm_Mail").assertIsSelected()

    phone.tap("Texts: 3 unread texts, 1 unread in Messenger")
    phone.find("Uncle Bob wrote").assertExists()
    phone.find("Aunt May wrote").assertExists()
    phone.find("The clinic wrote").assertDoesNotExist()

    phone.tap("Texts: 3 unread texts, 1 unread in Messenger")
    assertEquals(Panel.None, phone.keyboard.panel)
    phone.find("q").assertExists()
  }

  @Test
  fun `a button opens the user's own app, and says so if there is none`() {
    phone.open()
    phone.tap("Calls: nothing new", "OPEN CALLS")
    assertEquals(Intent.ACTION_DIAL, phone.phone.started.single().action)

    phone.tap("Mail: nothing new", "OPEN MAIL")
    assertEquals(setOf(Intent.CATEGORY_APP_EMAIL), phone.phone.started.last().selector?.categories)

    phone.phone.hasApps = false
    phone.tap("Texts: nothing new", "OPEN TEXTS")
    assertEquals(Keyboard.NO_APP, phone.keyboard.notice)
  }

  @Test
  fun `hidden buttons are gone, and with the live bar all of them are`() {
    phone.settings.change { it.copy(comms = setOf(Comm.Mail)) }
    phone.open()
    phone.find("Mail: nothing new").assertExists()
    phone.find("Texts: nothing new").assertDoesNotExist()

    phone.settings.change { it.copy(comms = Comm.entries.toSet(), liveBar = false) }
    phone.settle()
    rule.onNodeWithTag("live_bar").assertDoesNotExist()
  }

  @Test
  fun `a locked phone gives no numbers away, and a hidden keyboard no buttons`() {
    Unread.show(many)
    shadowOf(phone.context.getSystemService(KeyguardManager::class.java)).setIsDeviceLocked(true)
    phone.open()
    phone.find("Texts: nothing new").assertExists()
    phone.hold("Texts: nothing new")
    assertEquals(Keyboard.LOCKED, phone.keyboard.notice)
    assertNull(phone.keyboard.replies.to)

    phone.keyboard.lockXRay(true)
    phone.settle()
    rule.onNodeWithTag("comm_Texts").assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "w891dp-h411dp-xhdpi")
  fun `on a phone held sideways the keys need the room`() {
    phone.open()
    rule.onNodeWithTag("comm_Texts").assertDoesNotExist()
    phone.find("q").assertExists()
  }

  // --- Away with them ---

  @Test
  fun `a swipe clears one message, and clearing all takes two taps`() {
    Unread.show(many + message("6", Kind.Texts, "Cousin Vinny"))
    phone.open()
    phone.waitFor("Texts: 4 unread texts, 1 unread in Messenger")
    phone.tap("Texts: 4 unread texts, 1 unread in Messenger")

    phone.find("Uncle Bob wrote").performTouchInput { swipeLeft() }
    phone.waitUntil { cleared.isNotEmpty() }
    assertEquals(listOf("1"), cleared)

    phone.tap("CLEAR ALL")
    assertEquals(listOf("1"), cleared)
    phone.tap("TAP AGAIN")
    assertEquals("mail and calls stay", setOf("1", "2", "6"), cleared.toSet())
    assertEquals(setOf("3", "4", "5"), Unread.all.value.map { it.key }.toSet())
  }

  @Test
  fun `snoozing puts them away for an hour`() {
    Unread.show(many)
    phone.open()
    phone.waitFor("Calls: 120 missed calls")
    phone.tap("Calls: 120 missed calls", "SNOOZE 1 H")

    assertEquals(listOf("5" to 3_600_000L), snoozed)
    assertEquals(Keyboard.SNOOZED, phone.keyboard.notice)
  }

  @Test
  fun `when Android does not listen, nothing is lost and the keyboard says so`() {
    Unread.ears = null
    Unread.show(many)
    phone.open()
    phone.waitFor("Calls: 120 missed calls")
    phone.tap("Calls: 120 missed calls")
    phone.find("Grandma wrote").performTouchInput { swipeLeft() }
    phone.waitUntil { phone.keyboard.notice == Keyboard.NOT_CLEARED }

    phone.find("Grandma wrote").assertExists()
  }

  // --- Quick answers ---

  private fun withAnswer(check: (Notification.Action, got: List<CharSequence?>) -> Unit) {
    val got = mutableListOf<CharSequence?>()
    val ear =
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          got += RemoteInput.getResultsFromIntent(intent)?.getCharSequence("words")
        }
      }
    ContextCompat.registerReceiver(phone.context, ear, IntentFilter("answer"), ContextCompat.RECEIVER_NOT_EXPORTED)
    try {
      val send = PendingIntent.getBroadcast(phone.context, 1, Intent("answer").setPackage(phone.context.packageName), PendingIntent.FLAG_MUTABLE)
      check(Notification.Action.Builder(null, "Reply", send).addRemoteInput(RemoteInput.Builder("words").build()).build(), got)
    } finally {
      phone.context.unregisterReceiver(ear)
    }
  }

  @Test
  fun `holding the button for texts writes the first answer, and only SEND sends it`() = withAnswer { answer, got ->
    Unread.show(listOf(message("1", Kind.Texts, "Uncle Bob", answer = answer), message("9", Kind.Gmail, "The clinic", answer = answer)))
    phone.open()
    phone.waitFor("Texts: 1 unread text")
    phone.hold("Texts: 1 unread text")

    assertEquals("the newest text, not the newest mail", "Uncle Bob", phone.keyboard.replies.to?.from)
    assertEquals(QuickAnswers.FIRST[0], phone.keyboard.replies.words)
    assertEquals(emptyList<CharSequence?>(), got)
    assertFalse(CypherLine.Active in said)

    phone.tap("Texts: 1 unread text")
    assertNotNull("a half-typed answer stays", phone.keyboard.replies.to)

    phone.tap("SEND")
    phone.waitUntil { got.isNotEmpty() }
    assertEquals(listOf<CharSequence?>(QuickAnswers.FIRST[0]), got)
    assertEquals(CypherLine.Active, said.last())
  }

  @Test
  fun `both answers wait above the keys until the user types`() = withAnswer { answer, _ ->
    Unread.show(listOf(message("1", Kind.Texts, "Uncle Bob", answer = answer)))
    phone.open()
    phone.waitFor("Texts: 1 unread text")
    phone.tap("Texts: 1 unread text", "REPLY")

    phone.find(QuickAnswers.FIRST[0]).assertExists()
    phone.tap(QuickAnswers.FIRST[1])
    assertEquals(QuickAnswers.FIRST[1], phone.keyboard.replies.words)
    rule.onNode(hasContentDescription(QuickAnswers.FIRST[0])).assertDoesNotExist()
    phone.find(QuickAnswers.FIRST[0]).assertDoesNotExist()
  }

  @Test
  fun `holding it without a text says so`() {
    phone.open()
    phone.hold("Texts: nothing new")
    assertEquals(Keyboard.NO_TEXT, phone.keyboard.notice)
  }

  // --- Calls ---

  private fun call(from: String, isRinging: Boolean, isMarked: Boolean, press: PendingIntent?) = Call("c", from, isRinging, isMarked, press, press, press, press)

  @Test
  fun `a call marked as spam can be turned down above the keys, and an honest one is left to the phone`() {
    phone.open()
    val press = PendingIntent.getBroadcast(phone.context, 1, Intent("nobody"), PendingIntent.FLAG_IMMUTABLE)
    Unread.show(call("Uncle Bob", isRinging = true, isMarked = false, press))
    phone.waitUntil { phone.keyboard.live.call != null }
    phone.settle()
    phone.find("SPAM? DECLINE").assertDoesNotExist()

    Unread.show(call("+1 555 010 0199", isRinging = true, isMarked = true, press))
    val down = "+1 555 010 0199 is calling, and it is marked as spam. Tap to turn the call down."
    phone.waitFor(down)
    phone.tap(down)
    assertEquals(CypherLine.Spam, said.last())
    assertNull(phone.keyboard.notice)
    phone.tap("Take the call from +1 555 010 0199.")
    phone.waitUntil { said.last() == CypherLine.Stranger }

    Unread.show(call("+1 555 010 0199", isRinging = true, isMarked = true, null))
    phone.settle()
    rule.runOnIdle { phone.keyboard.settle(Unread.call.value!!, isTaken = false) }
    phone.waitUntil { phone.keyboard.notice == Keyboard.CALL_GONE }
  }

  @Test
  fun `the loudspeaker has a button in the drawer, one while a call goes on, and one under a long press`() {
    phone.open()
    phone.hold("Calls: nothing new")
    phone.waitUntil { phone.keyboard.notice == Keyboard.NO_CALL }

    Unread.show(call("Uncle Bob", isRinging = false, isMarked = false, PendingIntent.getBroadcast(phone.context, 1, Intent("nobody"), PendingIntent.FLAG_IMMUTABLE)))
    phone.waitFor("You are on a call. Tap to switch the loudspeaker.")
    said.clear()
    phone.tap("You are on a call. Tap to switch the loudspeaker.")
    phone.waitUntil { CypherLine.Speaker in said }
    rule.runOnIdle { phone.keyboard.use(Tool.Speaker) }
    phone.waitUntil { said.count { it == CypherLine.Speaker } == 2 }
  }

  @Test
  fun `strangers and spam are marked in the list`() {
    Unread.show(listOf(Waiting("1", Kind.Texts, "+1 555 010 0199", "Hey, it's Dave", 1, 1, null, null), Waiting("2", Kind.Texts, "+1 555 010 0177", "Final notice: pay your toll at ez-toll.top/a", 2, 1, null, null), message("3", Kind.Texts, "Uncle Bob")))
    phone.open()
    phone.waitFor("Texts: 3 unread texts")
    phone.tap("Texts: 3 unread texts")

    rule.onNodeWithText("NOT IN YOUR CONTACTS", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("LOOKS LIKE SPAM", substring = true, useUnmergedTree = true).assertExists()
  }

  // --- What Cypher says ---

  @Test
  fun `he is online when the board comes up, but not again for every text field`() {
    phone.phone.lineLength = 1_000
    phone.open()
    assertEquals(listOf(CypherLine.Online), said)

    phone.close()
    phone.open(app = "com.example.other")
    assertEquals(1, said.size)

    ShadowSystemClock.advanceBy(Duration.ofMinutes(6))
    phone.close()
    phone.open()
    assertEquals(listOf(CypherLine.Online, CypherLine.Online), said)
  }

  @Test
  fun `what nobody has heard comes the next time`() {
    phone.open()
    phone.close()
    phone.open(app = "com.example.other")

    assertEquals("the phone was silent the first time", 2, said.size)
  }

  @Test
  fun `in front of a password and under the incognito shield he says nothing at all`() {
    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    phone.phone.lineLength = 1_000
    phone.open(PASSWORD)
    phone.tap("Texts: nothing new", "Texts: nothing new", "AI CORE")

    SavedSwitch.incognito(phone.context).isOn = true
    phone.open(PLAIN or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    phone.waitUntil { phone.keyboard.isIncognito }
    said.clear()
    phone.tap("Texts: nothing new", "AI CORE")
    rule.runOnIdle { phone.keyboard.use(Tool.XRay); phone.keyboard.use(Tool.XRay) }

    assertEquals(emptyList<CypherLine>(), said)
    SavedSwitch.incognito(phone.context).isOn = false
  }

  @Test
  fun `he confirms AI CORE, the buttons and a locked X-Ray, and not their end`() {
    phone.open()
    said.clear()

    phone.tap("AI CORE", "AI CORE")
    assertEquals(listOf(CypherLine.Online), said)
    phone.tap("Calls: nothing new", "Calls: nothing new")
    rule.runOnIdle { phone.keyboard.use(Tool.XRay) }
    rule.runOnIdle { phone.keyboard.use(Tool.XRay) }
    assertEquals(listOf(CypherLine.Online, CypherLine.Active, CypherLine.Active), said)
  }

  @Test
  fun `the recorder starts when he is done, and a second tap calls it off`() {
    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    phone.open()
    phone.phone.lineLength = 60_000

    rule.runOnIdle { phone.keyboard.record() }
    assertEquals(CypherLine.Recording, said.last())
    phone.waitUntil { phone.keyboard.notice == Keyboard.ABOUT_TO_RECORD }
    assertFalse("he would be on the recording", phone.keyboard.recorder.isOn)
    rule.runOnIdle { phone.keyboard.record() }
    phone.waitUntil { phone.keyboard.notice == null }
    assertFalse(phone.keyboard.recorder.isOn)

    phone.phone.lineLength = 20
    rule.runOnIdle { phone.keyboard.record() }
    phone.waitUntil { phone.keyboard.recorder.isOn }
    assertNull(phone.keyboard.notice)
    phone.close()
    phone.waitUntil { !phone.keyboard.recorder.isOn }
  }

  @Test
  fun `a keyboard that is gone does not start to record`() {
    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    phone.open()
    phone.phone.lineLength = 60_000
    rule.runOnIdle { phone.keyboard.record() }
    phone.waitUntil { phone.keyboard.notice == Keyboard.ABOUT_TO_RECORD }

    phone.close()
    rule.mainClock.advanceTimeBy(61_000)
    shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
    assertFalse(phone.keyboard.recorder.isOn)
    assertTrue(CypherLine.Recording in said)
  }
}
