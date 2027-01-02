package com.example.ears

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnreadTest {
  private val context: Application = ApplicationProvider.getApplicationContext()

  @After fun end() = Unread.show(emptyList())

  private fun posted(app: String, id: Int, time: Long = 1_000, build: NotificationCompat.Builder.() -> Unit) =
    StatusBarNotification(app, app, id, null, 10_000, 0, 0, NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_email).apply(build).build(), Process.myUserHandle(), time)

  private val messages = "com.google.android.apps.messaging"
  private val gmail = "com.google.android.gm"
  private val proton = "ch.protonmail.android"

  private fun read(vararg all: StatusBarNotification) = NinjaEars.waiting(context, all.toList())

  @Test
  fun `texts, mails and missed calls are told apart, and nothing else counts`() {
    val all =
      read(
        posted(messages, 1) { setContentTitle("Uncle Bob") },
        posted(gmail, 2) { setContentTitle("The clinic") },
        posted(proton, 3) { setContentTitle("Proton") },
        posted("com.google.android.dialer", 4) { setContentTitle("Missed call").setCategory("missed_call") },
        posted("com.facebook.orca", 6) { setContentTitle("Aunt May") },
        posted("com.example.game", 5) { setContentTitle("Play again!") },
      )

    assertEquals(listOf(Kind.Texts, Kind.Gmail, Kind.Proton, Kind.Missed, Kind.Messenger), all.map { it.kind })
  }

  @Test
  fun `a talk shows its last message, and the user's own lines are not unread`() {
    val bob = Person.Builder().setName("Uncle Bob").build()
    val talk =
      NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build())
        .addMessage("Are you there?", 1, bob)
        .addMessage("Yes", 2, null as Person?)
        .addMessage("Call me back", 3, bob)
    val one = read(posted(messages, 1) { setStyle(talk) }).single()

    assertEquals("Uncle Bob", one.from)
    assertEquals("Call me back", one.text)
    assertEquals(2, one.count)
  }

  @Test
  fun `a summary only counts when nothing stands behind it`() {
    val summary = posted(gmail, 1) { setContentTitle("3 new mails").setGroup("mail").setGroupSummary(true).setNumber(3) }
    val first = posted(gmail, 2) { setContentTitle("The clinic").setGroup("mail") }

    assertEquals(listOf("The clinic"), read(summary, first).map { it.from })
    assertEquals(3, read(summary).single().count)
  }

  @Test
  fun `what always stands there is not a message`() {
    assertEquals(0, read(posted(messages, 1) { setOngoing(true).setContentTitle("Connected to your computer") }).size)
  }

  @Test
  fun `an answer goes to the app of the message, which sends it`() {
    val got = mutableListOf<CharSequence?>()
    val ear =
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          got += RemoteInput.getResultsFromIntent(intent)?.getCharSequence("words")
        }
      }
    ContextCompat.registerReceiver(context, ear, IntentFilter("answer"), ContextCompat.RECEIVER_NOT_EXPORTED)
    val send = PendingIntent.getBroadcast(context, 1, Intent("answer").setPackage(context.packageName), PendingIntent.FLAG_MUTABLE)
    val action = NotificationCompat.Action.Builder(0, "Reply", send).addRemoteInput(RemoteInput.Builder("words").build()).build()
    val one = read(posted(messages, 1) { setContentTitle("Uncle Bob").addAction(NotificationCompat.Action.Builder(0, "Mark as read", send).build()).addAction(action) }).single()

    assertTrue(one.canAnswer)
    assertTrue(one.answer(context, "On my way"))
    shadowOf(context.mainLooper).idle()
    assertEquals(listOf<CharSequence?>("On my way"), got)

    send.cancel()
    assertFalse("the message is gone", one.answer(context, "Hello?"))
    context.unregisterReceiver(ear)
  }

  @Test
  fun `a message without an answer button can't be answered`() {
    val one = read(posted(gmail, 1) { setContentTitle("The clinic") }).single()

    assertFalse(one.canAnswer)
    assertFalse(one.answer(context, "Hi"))
    assertFalse("and has no page", one.open())
  }

  @Test
  fun `the newest comes first`() {
    Unread.show(read(posted(messages, 1, time = 5) { setContentTitle("old") }, posted(messages, 2, time = 9) { setContentTitle("new") }))

    assertEquals(listOf("new", "old"), Unread.all.value.map { it.from })
  }

  @Test
  fun `nothing is read before the user has allowed it`() {
    // A library remembers the last answer until there is another one, and nothing at all does not count.
    Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", "")
    assertFalse(Unread.isAllowed(context))

    Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", "${context.packageName}/${NinjaEars::class.java.name}")
    assertTrue(Unread.isAllowed(context))
    assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, Unread.permissionPage(context).action)
  }

  @Test
  fun `while Android listens, a message can be taken away, and afterwards it can't`() {
    val ears = org.robolectric.Robolectric.buildService(NinjaEars::class.java).create()
    val shadow = shadowOf(ears.get())
    shadow.addActiveNotification(posted(messages, 1) { setContentTitle("Uncle Bob") })
    shadow.addActiveNotification(posted(messages, 2) { setContentTitle("Aunt May") })
    assertFalse("before Android is there", Unread.clear(Unread.all.value))
    ears.get().onListenerConnected()
    assertEquals(2, Unread.all.value.size)

    assertTrue(Unread.clear(Unread.all.value.filter { it.from == "Uncle Bob" }))
    assertEquals(listOf("Aunt May"), ears.get().activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) })

    ears.destroy()
    assertFalse(Unread.clear(emptyList()))
    assertFalse(Unread.snooze(emptyList(), 1))
  }

  @Test
  fun `when the ears go, the messages go too`() {
    Unread.show(read(posted(messages, 1) { setContentTitle("Uncle Bob") }))
    val ears = org.robolectric.Robolectric.buildService(NinjaEars::class.java).create()

    ears.get().onListenerDisconnected()
    assertEquals(emptyList<Waiting>(), Unread.all.value)
    Unread.show(read(posted(messages, 1) { setContentTitle("Uncle Bob") }))
    ears.destroy()
    assertEquals(emptyList<Waiting>(), Unread.all.value)
  }
}
