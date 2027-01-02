package com.example.claims

import android.app.Application
import android.app.Notification
import android.content.Context
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.SETTINGS
import com.example.ears.NinjaEars
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentsTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val noon = Day.parse("2026-05-03")!!.at(12)

  @After fun tearDown() = Payments.wipe(application)

  private fun find(text: String, title: String = "") = PaymentWords.find(title, text)?.let { it.what to it.cents }

  @Test
  fun `money that came in is recognized`() {
    val texts = mapOf(
      "You received $120.00 from Alex Sample." to ("From Alex Sample" to 12_000L),
      "You've received $1,480.00" to ("Money received" to 148_000L),
      "Alex S. sent you $25" to ("From Alex S" to 2_500L),
      "Alex paid you $25.50 for pizza" to ("From Alex" to 2_550L),
      "Direct deposit of $1,500.00 from ACME CORP has been posted to your account ending in 1234." to ("From ACME CORP" to 150_000L),
      "A direct deposit of $1,500.00 was made to your checking account. Balance: $2,000.00" to ("Money received" to 150_000L),
      "$900.25 was deposited into your account" to ("Money received" to 90_025L),
      "Your disability benefit payment of $1,480.00 was credited to your account" to ("Money received" to 148_000L),
      "Your claim payment of $350.25 was posted" to ("Money received" to 35_025L),
      "A payment of $50.00 from Alex was received" to ("From Alex" to 5_000L),
      "Refund of $12.99 from Corner Store" to ("From Corner Store" to 1_299L),
      "You got a payment of $45.00 from Alex on May 3" to ("From Alex" to 4_500L),
    )
    for ((text, payment) in texts) assertEquals(text, payment, find(text))
    assertEquals("From Alex" to 2_000L, find("Tap to see it", title = "Alex sent you $20.00"))
  }

  @Test
  fun `money that went out is recognized`() {
    val texts = mapOf(
      "Payment of $45 to City Power was successful." to ("To City Power" to -4_500L),
      "You sent $20.00 to Alex" to ("To Alex" to -2_000L),
      "You paid $8.75 at Corner Store" to ("To Corner Store" to -875L),
      "You've just sent Alex $20.00" to ("To Alex" to -2_000L),
      "You paid Corner Store $8.75" to ("To Corner Store" to -875L),
      "Purchase of $23.10 at CORNER STORE #0441 with card 1234" to ("To CORNER STORE" to -2_310L),
      "$45.00 was charged at City Gym." to ("To City Gym" to -4_500L),
      "We received your payment of $200.00. Thank you!" to ("Money sent" to -20_000L),
      "Your payment of $120.33 has been received" to ("Money sent" to -12_033L),
      "Your credit card payment of $250.00 was received" to ("Money sent" to -25_000L),
      "We got your payment of $120.33" to ("Money sent" to -12_033L),
      "Your payment of $250.00 has been credited to your account" to ("Money sent" to -25_000L),
      "Aflac: Your premium payment of $45.00 was received" to ("Money sent" to -4_500L),
      "Your payment to City Power of $85.20 was received" to ("To City Power" to -8_520L),
      "Transaction: $12.00" to ("Money sent" to -1_200L),
      "Withdrawal of $60.00 from your account" to ("Money sent" to -6_000L),
    )
    for ((text, payment) in texts) assertEquals(text, payment, find(text))
  }

  @Test
  fun `codes, adverts, requests and bills that are not paid yet are left alone`() {
    for (text in listOf(
      "Your code is 123456. Use it to approve your payment of $45.00 to City Power.", "123456 is your one-time passcode for a transfer of $100.00", "Verification needed: you received $500.00",
      "Your payment of $45.00 is due on May 9", "Alex requests $20.00", "Your payment of $45.00 was declined", "Get $50 off your next purchase of $100", "You could receive $500.00",
      "You earned $5.00 cash back", "Your balance is $1,200.00", "Your transfer of $45.00 is scheduled for May 9", "Low balance alert: $12.00", "Your bill of $85.20 is ready", "Dinner at 7?", "", "I paid attention", "You received 3 messages",
    )) assertNull(text, find(text))
  }

  @Test
  fun `an account number never ends up in the name`() {
    assertEquals("From ACME", find("You received $10.00 from ACME 99887766")!!.first)
    assertEquals("Money sent", find("Transfer of $10.00 to account 99887766")!!.first)
  }

  @Test
  fun `strange and endless texts do no harm`() {
    val pieces = listOf("You", "received", "$", "45.00", " ", "from", "to", "payment of ", "\n", "sent", "\uD83D\uDE00", ".", ",", "$1,")
    val random = java.util.Random(7)
    repeat(3_000) { find((0..random.nextInt(50)).joinToString("") { pieces[random.nextInt(pieces.size)] }) }
    val begin = System.nanoTime()
    find("received a ".repeat(50_000))
    assertFalse("took too long", System.nanoTime() - begin > 2_000_000_000)
  }

  private fun posted(text: String, app: String = "com.example.pay", tag: String = "1", time: Long = noon, flags: Int = 0): StatusBarNotification {
    val note = NotificationCompat.Builder(application, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Pay").setContentText(text).build().apply { this.flags = this.flags or flags }
    return StatusBarNotification(app, app, 1, tag, 1, 1, 0, note, Process.myUserHandle(), time)
  }

  private fun hear(posted: StatusBarNotification) = runBlocking { Payments.hear(application, posted)?.join() }
  private fun tick(app: String = "com.example.pay") = runBlocking { PaymentApps(application).set(app, true) }
  private fun entries() = runBlocking { Ledger(application).months.first() }.flatMap { it.entries }
  private fun apps() = runBlocking { PaymentApps(application).all.first() }

  @Test
  fun `nothing is heard before the user switches it on`() {
    assertFalse(Payments.switch(application).isOn)
    tick()

    hear(posted("You received $120.00 from Alex"))

    assertEquals(emptyList<Entry>(), entries())
  }

  @Test
  fun `an app is only offered at first, and what it said is kept nowhere`() {
    Payments.switch(application).isOn = true

    hear(posted("You received $120.00 from Alex"))

    assertEquals(mapOf("com.example.pay" to false), apps())
    assertEquals(emptyList<Entry>(), entries())
    assertFalse(application.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).all.toString().contains("com.example.pay"))
  }

  @Test
  fun `from a ticked app, a payment waits to be checked, with nothing but the amount and the name`() {
    Payments.switch(application).isOn = true
    tick()

    hear(posted("You received $120.00 from Alex for the secret surprise"))

    val entry = entries().single()
    assertEquals(listOf("From Alex", 12_000L, false, "2026-05-03"), listOf(entry.what, entry.cents, entry.isChecked, entry.day.toString()))
    assertFalse("secret" in entry.toJson())
  }

  @Test
  fun `the same notification again is the same payment, another one is not`() {
    Payments.switch(application).isOn = true
    tick()

    hear(posted("You received $120.00 from Alex"))
    hear(posted("You received $120.00 from Alex", time = noon + 5_000))
    assertEquals(1, entries().size)

    hear(posted("You received $120.00 from Alex", tag = "2", time = noon + 9_000))
    hear(posted("You received $120.00 from Alex", time = noon + 3_600_000))
    assertEquals(3, entries().size)
  }

  @Test
  fun `summaries, things that go on, other words and the app itself are not heard`() {
    Payments.switch(application).isOn = true
    tick()
    tick(application.packageName)

    hear(posted("You received $120.00 from Alex", flags = Notification.FLAG_GROUP_SUMMARY))
    hear(posted("You received $120.00 from Alex", flags = Notification.FLAG_ONGOING_EVENT))
    hear(posted("You received $120.00 from Alex", app = application.packageName))
    hear(posted("Hello there"))
    hear(posted("Hello there", app = "com.example.chat"))
    runBlocking { Payments.hear(application, null)?.join() }

    assertEquals(emptyList<Entry>(), entries())
    assertFalse("an app without a payment is offered", "com.example.chat" in apps())
  }

  @Test
  fun `the service that Android tells about notifications passes payments on`() {
    Payments.switch(application).isOn = true
    tick()

    Robolectric.buildService(NinjaEars::class.java).create().get().onNotificationPosted(posted("You received $120.00 from Alex"))

    val end = System.currentTimeMillis() + 10_000
    while (entries().isEmpty() && System.currentTimeMillis() < end) Thread.sleep(10)
    assertEquals("From Alex", entries().single().what)
  }

  @Test
  fun `a tick that is taken away ends it`() {
    Payments.switch(application).isOn = true
    tick()
    runBlocking { PaymentApps(application).set("com.example.pay", false) }

    hear(posted("You received $120.00 from Alex"))

    assertEquals(emptyList<Entry>(), entries())
  }
}
