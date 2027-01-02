package com.example

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.example.avatar.NinjaFrame
import com.example.avatar.Shot
import com.example.data.Bounds
import com.example.data.Kennel
import com.example.data.Quiet
import com.example.ime.KeyboardRim
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import com.example.voice.CypherLine
import com.example.voice.FakePhoneVoice
import com.example.voice.FakePlayer
import com.example.voice.Sound
import com.example.voice.Speaker
import com.example.voice.Talker
import com.example.voice.Tone
import com.example.voice.Voice
import com.example.voice.Voices
import java.time.Duration
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloatingNinjaTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val ninja = Robolectric.buildService(NinjaOverlayService::class.java)

  @Before
  fun openDojo() {
    composeTestRule.setContent { MyApplicationTheme { CompanionApp() } }
  }

  @After
  fun removeNinja() {
    if (NinjaOverlayService.isOnScreen.value) ninja.destroy()
  }

  @Test
  fun `the button asks for permission first, then starts the ninja on the way back`() {
    ShadowSettings.setCanDrawOverlays(false)

    tap(START)

    val permissionPage = shadowOf(application).nextStartedActivity
    assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, permissionPage.action)
    assertEquals(Uri.parse("package:${application.packageName}"), permissionPage.data)
    assertNull("started without permission", shadowOf(application).nextStartedService)

    ShadowSettings.setCanDrawOverlays(true)
    comeBackFrom(permissionPage)

    assertStarted()
  }

  @Test
  fun `coming back without giving permission does not start the ninja`() {
    ShadowSettings.setCanDrawOverlays(false)
    tap(START)

    comeBackFrom(shadowOf(application).nextStartedActivity)

    assertNull(shadowOf(application).nextStartedService)
  }

  /** Android can also stop the ninja by itself, so the button has to follow the ninja. */
  @Test
  fun `the button says stop only while the ninja is on screen`() {
    ShadowSettings.setCanDrawOverlays(true)
    tap(START)
    assertStarted()

    ninja.create()
    tap(STOP)
    assertEquals(
      NinjaOverlayService::class.java.name,
      shadowOf(application).nextStoppedService.component?.className,
    )

    ninja.destroy()
    composeTestRule.onNodeWithText(START).assertExists()
  }

  /** Android restarts the ninja by itself, even after the permission is switched off. */
  @Test
  fun `the ninja quits instead of crashing when the permission is gone`() {
    ShadowSettings.setCanDrawOverlays(false)

    ninja.create()

    assertTrue("still running", shadowOf(ninja.get()).isStoppedBySelf)
    assertFalse("drew itself without permission", NinjaOverlayService.isOnScreen.value)
  }

  @Test
  fun `a muted ninja makes no noise`() {
    showNinja()
    passFiveMinutes()
    val spokenAloud = players.size
    assertTrue("the ninja never speaks, so this test proves nothing", spokenAloud > 0)

    tapMuteSwitch()
    val before = players.size // He may have begun another line in the very last moment.
    val messages = ShadowToast.shownToastCount()
    passFiveMinutes()
    assertEquals("spoke while muted", before, players.size)
    assertEquals("announced a noise while muted", messages, ShadowToast.shownToastCount())

    tapMuteSwitch()
    passFiveMinutes()
    assertTrue("still silent after switching mute off", players.size > before)
  }

  /** From the waist up, one can see his eyes and the bars of his voice. */
  @Test
  fun `while he talks he comes closer, and steps back when he is done`() {
    showNinja()
    val picture = (ninjaView() as ViewGroup).children.filterIsInstance<NinjaFrame>().single().figure
    waitUntil { picture.art?.shot == Shot.Full }

    hearHimTalk()
    waitUntil { picture.art?.shot == Shot.Bust }
    players.last().position = 1e9
    waitUntil { picture.art?.shot == Shot.Full }
  }

  @Test
  fun `muting cuts the ninja off in the middle of a sentence`() {
    showNinja()
    hearHimTalk()

    tapMuteSwitch()

    assertEquals("he finishes his sentence first", 1, players.last().stops)
  }

  @Test
  fun `the ninja is still muted when he comes back`() {
    tapMuteSwitch()

    showNinja()
    passFiveMinutes()

    assertEquals(0, players.size)
  }

  /** The microphone would hear him too. */
  @Test
  fun `he is silent while the keyboard listens`() {
    showNinja()
    hearHimTalk()

    Quiet.isListening.value = true
    idle()
    assertEquals(1, players.last().stops)
    val before = players.size
    passFiveMinutes()
    assertEquals(before, players.size)
    Quiet.isListening.value = false
  }

  /** He burped into calls with the insurance company. */
  @Test
  fun `he talks into no call, no music and no recording, and not in a dark pocket`() {
    showNinja()
    passFiveMinutes()
    val audio = application.getSystemService(AudioManager::class.java)
    val power = application.getSystemService(PowerManager::class.java)
    fun silent(why: String) {
      passTime(2_000) // What he has just begun to say.
      Thread.sleep(50)
      passTime(2_000)
      val before = players.size
      passFiveMinutes()
      assertEquals(why, before, players.size)
    }
    audio.mode = AudioManager.MODE_IN_COMMUNICATION
    silent("in a call")
    audio.mode = AudioManager.MODE_NORMAL
    shadowOf(audio).setIsMusicActive(true)
    silent("over music")
    shadowOf(audio).setIsMusicActive(false)
    shadowOf(power).turnScreenOn(false)
    silent("in the dark")
    shadowOf(power).turnScreenOn(true)

    val before = players.size
    passFiveMinutes()
    assertTrue("and never again", players.size > before)
  }

  @Test
  fun `when he is told to kick rocks, he is gone and silent for a minute`() {
    showNinja()
    Bounds(application).start(60_000)
    idle()
    assertEquals(View.GONE, ninjaView().visibility)
    assertTrue(Quiet(application).isOn)

    Bounds(application).end()
    idle()
    assertEquals(View.VISIBLE, ninjaView().visibility)
    assertFalse(Quiet(application).isOn)
  }

  @Test
  fun `above the keyboard, the cage leaves the line free in which the user writes`() {
    showNinja()
    Kennel(application).isCaged = true
    idle()
    val floor = window().y + window().height
    KeyboardRim.isAt(600)
    idle()
    try {
      assertTrue("it covers the button that sends", window().y + window().height <= 600 - 72)
    } finally {
      KeyboardRim.isAt(null)
    }
    idle()
    assertEquals(floor, window().y + window().height)
  }

  // --- Cage #13 ---

  @Test
  fun `one tap in the Dojo puts him into his cage, and there he is silent and stays put`() {
    showNinja()
    hearHimTalk()

    tapTag("btn_cage")

    assertEquals("he finishes his sentence first", 1, players.last().stops)
    val place = window()
    assertTrue("still as large", place.width < 120 && place.height < 130)
    val spoken = players.size
    val messages = ShadowToast.shownToastCount()
    passFiveMinutes()
    assertEquals(spoken, players.size)
    assertEquals(messages, ShadowToast.shownToastCount())
    assertEquals(place.x to place.y, window().let { it.x to it.y })

    tapTag("btn_cage")
    assertEquals(132, window().width)
  }

  @Test
  fun `in the Dojo he is out of sight`() {
    tapTag("kennel_Hub")
    showNinja()
    assertEquals(View.VISIBLE, ninjaView().visibility)

    tapTag("btn_cage")

    assertEquals(View.GONE, ninjaView().visibility)
  }

  @Test
  fun `three taps stun him, and then he can be dragged into the cage`() {
    showNinja()
    val before = views().size
    repeat(3) { touch(300f, 300f) }
    idle()
    assertEquals("no cage to drag him to", before + 1, views().size)
    val dock = windowOf(views().last())

    val from = window()
    drag(from.x + 66f, from.y + 100f, dock.x + 42f, dock.y + 56f)

    assertTrue(Kennel(application).isCaged)
    idle()
    assertEquals("the empty cage is still there", before, views().size)
  }

  @Test
  fun `without stars before his eyes he can't be caged, and a tap on the cage lets him out`() {
    showNinja()
    drag(300f, 300f, 400f, 700f)
    assertFalse(Kennel(application).isCaged)

    Kennel(application).isCaged = true
    idle()
    val before = players.size
    touch(window().x + 20f, window().y + 20f)
    passTime(1_000)

    assertFalse(Kennel(application).isCaged)
    waitUntil { players.size > before }
    assertEquals("Standard activation", CypherLine.Active.takes[0].length.toDouble(), players[before].sound.length.toDouble(), 60.0)
  }

  @Test
  fun `the notification can cage him too, and send him home`() {
    showNinja()
    val service = ninja.get()
    val manager = shadowOf(application.getSystemService(NotificationManager::class.java))
    fun titles() = manager.getNotification(1).actions.map { it.title.toString() }
    idle()
    assertEquals(listOf("CAGE HIM", "SEND HIM HOME"), titles())

    service.onStartCommand(shadowOf(manager.getNotification(1).actions[0].actionIntent).savedIntent, 0, 1)
    idle()
    assertTrue(Kennel(application).isCaged)
    assertEquals(listOf("LET HIM OUT", "SEND HIM HOME"), titles())

    service.onStartCommand(shadowOf(manager.getNotification(1).actions[1].actionIntent).savedIntent, 0, 2)
    assertTrue(shadowOf(service).isStoppedBySelf)
  }

  /** Between two sentences nothing sounds, because the next one is still being made. */
  @Test
  fun `he does not interrupt somebody who reads a long text`() {
    val slow = object : Voice {
      override suspend fun read(words: String, tone: Tone): Sound? = awaitCancellation()
    }
    Voices.use(Voices(application, Speaker.of(application), slow))
    showNinja()
    val reading = MainScope().launch { Voices.of(application).say("Dear customer.", Talker.Reader) }

    passFiveMinutes()

    assertTrue(Voices.of(application).isBusy)
    reading.cancel()
    idle()
    assertFalse(Voices.of(application).isBusy)
  }

  private val players = mutableListOf<FakePlayer>()

  @Before
  fun giveHimAVoice() {
    // Otherwise the test phone draws a thousand pictures in a second.
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(100))
    Quiet.isListening.value = false
    val speaker = Speaker.of(application) { sound -> FakePlayer(sound) { players += it } }
    Voices.use(Voices(application, speaker, FakePhoneVoice()))
  }

  @After
  fun takeHisVoice() {
    Voices.use(null)
    Speaker.forget()
  }

  private fun showNinja() {
    ShadowSettings.setCanDrawOverlays(true)
    ninja.create()
    idle()
  }

  private fun waitUntil(isDone: () -> Boolean) {
    repeat(100) {
      if (isDone()) return
      passTime(100)
      Thread.sleep(10) // His pictures are read beside the main thread.
    }
    fail("still waiting")
  }

  private fun hearHimTalk() {
    val until = players.size + 1
    FakePlayer.holds = true
    repeat(600) { if (players.size < until || players.last().starts == 0) passTime(200) }
    FakePlayer.holds = false
    assertEquals("the ninja is not speaking", 1, players.last().starts)
    assertEquals(0, players.last().stops)
  }

  /** What floats over the other apps. */
  private fun views() =
    (shadowOf(ninja.get().getSystemService(Context.WINDOW_SERVICE) as WindowManager) as ShadowWindowManagerImpl).views.filter { windowOf(it).type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }

  private fun ninjaView() = views().first()

  private fun windowOf(view: View) = view.layoutParams as WindowManager.LayoutParams

  private fun window() = WindowManager.LayoutParams().apply { copyFrom(windowOf(ninjaView())) }

  private fun touch(x: Float, y: Float) {
    send(MotionEvent.ACTION_DOWN, x, y)
    send(MotionEvent.ACTION_UP, x, y)
  }

  private fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float) {
    send(MotionEvent.ACTION_DOWN, fromX, fromY)
    for (i in 1..10) send(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * i / 10, fromY + (toY - fromY) * i / 10)
    passTime(50)
    send(MotionEvent.ACTION_UP, toX, toY)
    idle()
  }

  private fun send(action: Int, x: Float, y: Float) {
    val now = SystemClock.uptimeMillis()
    val event = MotionEvent.obtain(now, now, action, x, y, 0)
    ninjaView().dispatchTouchEvent(event)
    event.recycle()
  }

  private fun idle() = passTime(50)

  private fun passTime(millis: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    Thread.sleep(2) // The voice is made in the background.
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun tapTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    idle()
  }

  /** Long enough for every one of his noises. */
  private fun passFiveMinutes() = repeat(60) { passTime(5_000) }

  private fun tapMuteSwitch() {
    composeTestRule.onNodeWithTag("switch_mute_ninja").performScrollTo().performClick()
    composeTestRule.waitForIdle()
  }

  private fun tap(label: String) {
    composeTestRule.onNodeWithText(label).performScrollTo().performClick()
  }

  private fun comeBackFrom(page: Intent) {
    composeTestRule.runOnUiThread {
      // Android's permission page always reports "cancelled", whatever was chosen on it.
      shadowOf(composeTestRule.activity).receiveResult(page, Activity.RESULT_CANCELED, null)
    }
    composeTestRule.waitForIdle()
  }

  private fun assertStarted() =
    assertEquals(
      NinjaOverlayService::class.java.name,
      shadowOf(application).nextStartedService?.component?.className,
    )

  private companion object {
    const val START = "ACTIVATE NINJA OVERLAY"
    const val STOP = "STOP NINJA OVERLAY"
  }
}
