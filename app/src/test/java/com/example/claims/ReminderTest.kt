package com.example.claims

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReminderTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val clock = shadowOf(application.getSystemService(AlarmManager::class.java))
  private val notifications = application.getSystemService(NotificationManager::class.java)
  private val home = TimeZone.getDefault()

  @Before fun setUp() {
    TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
    shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
  }

  @After fun tearDown() = TimeZone.setDefault(home)

  private fun day(text: String) = Day.parse(text)!!
  private val next get() = clock.scheduledAlarms.singleOrNull()?.triggerAtMs?.let { time -> Calendar.getInstance().apply { timeInMillis = time }.let { "${Day.of(time)} ${it.get(Calendar.HOUR_OF_DAY)}:${it.get(Calendar.MINUTE)}" } }
  private val shown get() = notifications.activeNotifications.map { it.notification.extras.run { "${getString(Notification.EXTRA_TITLE)} / ${getCharSequence(Notification.EXTRA_TEXT)}" } }

  private fun save(first: String, rhythm: Rhythm = Rhythm.Month, daysBefore: Int = 3, name: String = "Gym", paid: String? = null) =
    runBlocking { Bills(application).save(Bill(name, name, 4_500, rhythm, day(first), daysBefore, paid?.let(::day))) }

  private fun plan(now: String, hour: Int = 12) = runBlocking { Reminders.plan(application, day(now).at(hour)) }
  private fun look(now: String, hour: Int = 9) = runBlocking { Reminders.look(application, day(now).at(hour)) }

  @Test
  fun `the alarm is set for three days before, at nine in the morning`() {
    save("2030-05-31")
    plan("2030-05-03")

    assertEquals("2030-05-28 9:0", next)
  }

  @Test
  fun `after that one come the day before and the day itself, and then the next month`() {
    save("2030-05-31")
    plan("2030-05-28", hour = 9)
    assertEquals("2030-05-30 9:0", next)
    plan("2030-05-30", hour = 9)
    assertEquals("2030-05-31 9:0", next)

    plan("2030-05-31", hour = 9)
    assertEquals("2030-06-27 9:0", next)
  }

  /** In New York the clocks go forward on March 10, 2030 and back on November 3, 2030. */
  @Test
  fun `a change of the clock does not move the hour`() {
    save("2030-03-10", daysBefore = 1)
    plan("2030-03-01")
    assertEquals("2030-03-09 9:0", next)
    plan("2030-03-09")
    assertEquals("2030-03-10 9:0", next)

    save("2030-11-04", daysBefore = 0)
    plan("2030-11-01")
    assertEquals("2030-11-04 9:0", next)
  }

  @Test
  fun `the earliest of all bills and deadlines comes first, and what is done or closed is quiet`() = runBlocking {
    save("2030-05-31")
    val claims = Claims(application)
    claims.save(Claim("c", "My claim", steps = listOf(Step("s", "Send it", day("2030-05-20"), daysBefore = 7), Step("t", "Done already", day("2030-05-10"), done = day("2030-05-01")))))
    claims.save(Claim("d", "Old claim", status = Status.Closed, steps = listOf(Step("u", "Too late", day("2030-05-09")))))
    plan("2030-05-03")
    assertEquals("2030-05-13 9:0", next)

    claims.change("c") { it.tick(it.steps.first(), day("2030-05-04")) }
    plan("2030-05-04")
    assertEquals("2030-05-28 9:0", next)
  }

  /** A letter that was found late in a pile. */
  @Test
  fun `a deadline that is closer than its first reminder still rings before its last day`() = runBlocking {
    Claims(application).save(Claim("c", "My claim", steps = listOf(Step("s", "Appeal", day("2030-01-12"), daysBefore = 14))))
    val days = mutableListOf<String?>()
    plan("2030-01-02")
    for (day in listOf("2030-01-05", "2030-01-09", "2030-01-11", "2030-01-12")) {
      days += next
      plan(day, hour = 9)
    }
    assertEquals(listOf("2030-01-05 9:0", "2030-01-09 9:0", "2030-01-11 9:0", "2030-01-12 9:0"), days)
  }

  @Test
  fun `when the last bill goes, the alarm goes, too`() {
    save("2130-05-31")
    assertTrue(clock.scheduledAlarms.isNotEmpty())

    runBlocking { Bills(application).delete("Gym") }

    assertNull(next)
  }

  @Test
  fun `needs no permission for exact alarms`() {
    save("2130-05-31")

    assertFalse(application.packageManager.getPackageInfo(application.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!.any { "EXACT_ALARM" in it })
    assertEquals(AlarmManager.RTC_WAKEUP, clock.scheduledAlarms.single().type)
  }

  @Test
  fun `a reminder says what, how much and when, and the lock screen says none of it`() {
    save("2030-05-31")
    look("2030-05-03")
    assertEquals(emptyList<String>(), shown)

    look("2030-05-28")

    assertEquals(listOf("Gym: $45.00 / Due on Friday, May 31, 2030, in 3 days."), shown)
    val note = notifications.activeNotifications.single().notification
    assertEquals(Notification.VISIBILITY_PRIVATE, note.visibility)
    val public = note.publicVersion.extras.run { "${getString(Notification.EXTRA_TITLE)} ${getCharSequence(Notification.EXTRA_TEXT)}" }
    assertFalse(public, "Gym" in public || "45" in public)
  }

  @Test
  fun `the newer reminder takes the place of the older one, and none comes twice`() {
    save("2030-05-31")
    look("2030-05-03")
    look("2030-05-28")
    look("2030-05-31")
    assertEquals(listOf("Gym: $45.00 / Due today."), shown)

    notifications.cancelAll()
    look("2030-05-31", hour = 10)

    assertEquals("comes again", emptyList<String>(), shown)
  }

  @Test
  fun `what was missed while the phone was off comes when it is on again`() {
    save("2030-05-31")
    look("2030-05-20")

    look("2030-06-02")

    assertEquals(listOf("Gym: $45.00 / Was due on Friday, May 31, 2030."), shown)
    assertEquals("2030-06-27 9:0", next)
  }

  @Test
  fun `a paid bill is quiet until the next time`() {
    save("2030-05-31", paid = "2030-05-31")
    look("2030-05-03")
    look("2030-06-05")

    assertEquals(emptyList<String>(), shown)
    assertEquals("2030-06-27 9:0", next)
  }

  @Test
  fun `a clock that was turned back does not bring old reminders again`() {
    save("2030-05-31")
    look("2030-05-28")
    notifications.cancelAll()

    look("2030-05-20")
    assertEquals(emptyList<String>(), shown)
    look("2030-05-28")

    assertEquals("the day has come again", 1, shown.size)
  }

  @Test
  fun `a tap leads to the bill`() {
    save("2030-05-31")
    look("2030-05-03")
    look("2030-05-28")

    val intent = shadowOf(notifications.activeNotifications.single().notification.contentIntent).savedIntent

    assertEquals(LifeActivity::class.java.name, intent.component!!.className)
    assertEquals(LifePage.Bills.name, intent.getStringExtra("page"))
    assertEquals("Gym", intent.getStringExtra("id"))
  }

  @Test
  fun `without the permission nothing is shown, and nothing breaks`() {
    shadowOf(application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    save("2030-05-31")
    look("2030-05-03")

    look("2030-05-28")

    assertEquals(emptyList<String>(), shown)
    assertEquals("2030-05-30 9:0", next)
  }

  @Test
  fun `a restart, an update and a change of the clock set the alarm again`() {
    save("2130-05-31")
    val receivers = application.packageManager
    for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
      assertEquals(action, listOf(ReminderReceiver::class.java.name), receivers.queryBroadcastReceivers(Intent(action).setPackage(application.packageName), 0).map { it.activityInfo.name })
    }
    assertFalse("another app can wake it", receivers.getReceiverInfo(android.content.ComponentName(application, ReminderReceiver::class.java), 0).exported)

    // A restart takes all alarms.
    clock.scheduledAlarms.forEach { application.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
    assertNull(next)
    ReminderReceiver().onReceive(application, Intent(Intent.ACTION_BOOT_COMPLETED))

    val end = System.currentTimeMillis() + 10_000
    while (next == null && System.currentTimeMillis() < end) Thread.sleep(10)
    assertEquals("2130-05-28 9:0", next)
  }

  @Test
  fun `code red takes the alarm and the notifications`() {
    save("2030-05-31")
    look("2030-05-03")
    look("2030-05-28")

    Reminders.wipe(application)

    assertNull(next)
    assertEquals(emptyList<String>(), shown)
  }
}
