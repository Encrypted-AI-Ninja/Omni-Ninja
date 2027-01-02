package com.example.ears

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.SoundPool
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.ime.SpeakerPhone
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import com.example.voice.OwnTakes
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpotterTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val dialer = "com.google.android.dialer"
  private val messages = "com.google.android.apps.messaging"
  private val pressed = mutableListOf<String>()
  private val ear =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        pressed += intent.getStringExtra("name").orEmpty()
      }
    }

  init {
    ContextCompat.registerReceiver(context, ear, IntentFilter("press"), ContextCompat.RECEIVER_NOT_EXPORTED)
  }

  @After
  fun end() {
    context.unregisterReceiver(ear)
    Unread.show(emptyList())
    Unread.show(null as Call?)
    CypherLines.forget()
  }

  private fun press(name: String) = PendingIntent.getBroadcast(context, name.hashCode(), Intent("press").setPackage(context.packageName).putExtra("name", name), PendingIntent.FLAG_IMMUTABLE)

  private fun posted(app: String, id: Int = 1, time: Long = System.currentTimeMillis(), isOngoing: Boolean = false, build: Notification.Builder.() -> Unit): StatusBarNotification {
    val one = Notification.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_email).setOngoing(isOngoing).apply(build).build()
    return StatusBarNotification(app, app, id, null, 10_000, 0, 0, one, Process.myUserHandle(), time)
  }

  private fun call(title: String, text: String, vararg buttons: String) =
    posted(dialer, isOngoing = true) {
      setCategory(Notification.CATEGORY_CALL).setContentTitle(title).setContentText(text).setContentIntent(press("page"))
      for (button in buttons) addAction(Notification.Action.Builder(null, button, press(button)).build())
    }

  @Test
  fun `a bare phone number is a stranger, and a name or a company's short number is none`() {
    for (number in listOf("+1 (555) 010-0199", "5550100199", "555.010.0199", "+49 30 901820")) assertTrue(number, Spotter.isStranger(number))
    for (name in listOf("Uncle Bob", "729-725", "24273", "Dr. Miller 2", "", "+1", "1".repeat(20))) assertFalse(name, Spotter.isStranger(name))
  }

  @Test
  fun `spam is what the phone has marked, or a stranger with a link who is in a hurry`() {
    for (mark in listOf("Suspected spam", "Scam Likely", "Spam risk", "Potential Spam", "Telemarketing", "Possible scam call")) assertTrue(mark, Spotter.isMarked(mark))
    assertFalse(Spotter.isMarked("Hormel Spam recipe night, you coming?"))

    val number = "+1 555 010 0199"
    assertTrue(Spotter.looksLikeSpam(number, "USPS: your package is on hold. Verify at usps-help.top/x1"))
    assertTrue(Spotter.looksLikeSpam(number, "Unpaid toll! Pay immediately: https://bit.ly/3xYz"))
    assertFalse("no link", Spotter.looksLikeSpam(number, "Hi, this is the clinic. Please call us about your package of papers."))
    assertFalse("no hurry", Spotter.looksLikeSpam(number, "Pictures from Sunday: https://photos.example.com/abc"))
    assertFalse("somebody the user knows", Spotter.looksLikeSpam("Aunt May", "Urgent! Look: https://bit.ly/3xYz"))
  }

  @Test
  fun `a call that rings shows who it is, whether it is marked, and can be taken or turned down`() {
    val rings = Call.of(call("+1 555 010 0199", "Suspected spam", "Decline", "Answer"))!!
    assertTrue(rings.isRinging && rings.isMarked && rings.canAnswer && rings.canDecline)
    assertTrue(rings.decline())
    shadowOf(context.mainLooper).idle()
    assertEquals(listOf("Decline"), pressed)

    val bob = Call.of(call("Uncle Bob", "Incoming call", "Decline", "Answer"))!!
    assertEquals("Uncle Bob", bob.from)
    assertFalse(bob.isMarked)
  }

  @Test
  fun `a call that goes on has a speaker, and other notifications are no calls`() {
    val on = Call.of(call("Uncle Bob", "Ongoing call", "Hang up", "Speaker"))!!
    assertFalse(on.isRinging)
    assertFalse("it can't be taken twice", on.canAnswer)
    assertTrue(on.speaker())
    shadowOf(context.mainLooper).idle()
    assertEquals(listOf("Speaker"), pressed)

    assertNull("only a phone app getting ready", Call.of(call("Phone", "Working in the background")))
    assertNull(Call.of(posted(messages) { setContentTitle("Uncle Bob") }))
    assertNull("a missed call is over", Call.of(posted(dialer) { setCategory("missed_call").setContentTitle("Missed call") }))
  }

  @Test
  fun `the speaker button of the phone app comes first, and without a call nothing happens`() = runBlocking {
    val speaker = SpeakerPhone(context)
    assertEquals(SpeakerPhone.Answer.NoCall, speaker.toggle())

    Unread.show(Call.of(call("Uncle Bob", "Ongoing call", "Hang up", "Speaker")))
    assertEquals(SpeakerPhone.Answer.Done, speaker.toggle())
    shadowOf(context.mainLooper).idle()
    assertEquals(listOf("Speaker"), pressed)
  }

  /** Puts a recording where there is none yet, and returns how often it was asked for. */
  private fun withSounds(check: (heard: (CypherLine) -> Int) -> Unit) {
    val wav = context.resources.openRawResource(CypherLine.Online.takes[0].sound).readBytes()
    OwnTakes.folder(context).mkdirs()
    for (line in listOf(CypherLine.Spam, CypherLine.Stranger)) File(OwnTakes.folder(context), "${line.name}_1_1000_x.wav").writeBytes(wav)
    val lines = CypherLines.of(context)
    lines.getReady()
    val pool = shadowOf(ReflectionHelpers.getField<SoundPool>(lines, "pool"))
    for (line in listOf(CypherLine.Spam, CypherLine.Stranger)) pool.notifyPathLoaded(File(OwnTakes.folder(context), "${line.name}_1_1000_x.wav").path, true)
    check { line -> pool.getPathPlaybacks(File(OwnTakes.folder(context), "${line.name}_1_1000_x.wav").path).size }
  }

  @Test
  fun `he says it once for each new text, and nothing about old ones, friends and a switched-off spotter`() = withSounds { heard ->
    val ears = Robolectric.buildService(NinjaEars::class.java).create().get()
    fun hear(from: String, text: String, id: Int = 1, time: Long = System.currentTimeMillis()) = ears.onNotificationPosted(posted(messages, id, time) { setContentTitle(from).setContentText(text) })

    hear("Uncle Bob", "Dinner?")
    hear("+1 555 010 0199", "Hey, it's Dave", id = 2, time = System.currentTimeMillis() - 600_000)
    assertEquals(0, heard(CypherLine.Stranger))

    repeat(3) { hear("+1 555 010 0199", "Hey, it's Dave", id = 2) }
    assertEquals(1, heard(CypherLine.Stranger))
    hear("+1 555 010 0177", "Final notice: pay your toll at ez-toll.top/a", id = 3)
    assertEquals(1, heard(CypherLine.Spam))
    assertEquals("not both", 1, heard(CypherLine.Stranger))

    Spotter.switch(context).isOn = false
    hear("+1 555 010 0188", "Who is this?", id = 4)
    assertEquals(1, heard(CypherLine.Stranger))
  }
}
