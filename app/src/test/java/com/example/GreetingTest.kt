package com.example

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.media.SoundPool
import android.os.Bundle
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** "Cypher online" whenever the user opens the app, and not whenever Android happens to show it again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GreetingTest {
  @get:Rule val keyStore = PhoneKeyStore()

  private val app = ApplicationProvider.getApplicationContext<Application>()

  private val greetings: Int
    get() {
      val pool = ReflectionHelpers.getField<SoundPool?>(CypherLines.of(app), "pool") ?: return 0
      return shadowOf(pool).getResourcePlaybacks(CypherLine.Online.takes[0].sound).size
    }

  @Before
  fun load() {
    CypherLines.forget()
    MainActivity.forget()
    CypherLines.of(app).getReady()
    shadowOf(ReflectionHelpers.getField<SoundPool>(CypherLines.of(app), "pool")).notifyResourceLoaded(CypherLine.Online.takes[0].sound, true)
  }

  @After
  fun forget() {
    CypherLines.forget()
    MainActivity.forget()
  }

  private fun open(intent: Intent = Intent(app, MainActivity::class.java)) = Robolectric.buildActivity(MainActivity::class.java, intent).create().start().resume()

  private fun ActivityController<MainActivity>.leave() = pause().stop()

  /** To restart includes the start. */
  private fun ActivityController<MainActivity>.comeBack() = restart().resume()

  @Test
  fun `he greets when the app is opened, and again when the user comes back to it`() {
    val page = open()
    assertEquals(1, greetings)

    page.leave().comeBack()
    assertEquals(2, greetings)
  }

  @Test
  fun `a dialog on top of the app is no reason to greet again`() {
    open().pause().resume()
    assertEquals(1, greetings)
  }

  @Test
  fun `turning or unfolding the phone is no reason either`() {
    val page = open()
    ReflectionHelpers.setField(android.app.Activity::class.java, page.get(), "mChangingConfigurations", true)
    val state = Bundle()
    page.pause().stop().saveInstanceState(state).destroy()
    val turned = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume()
    assertEquals(1, greetings)

    turned.leave().comeBack()
    assertEquals("only that one time", 2, greetings)
  }

  @Test
  fun `back from a page that the app itself has opened, he says nothing`() {
    val page = open()
    page.get().startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
    page.leave().comeBack()
    assertEquals(1, greetings)

    page.leave().comeBack()
    assertEquals("only that one time", 2, greetings)
  }

  @Test
  fun `a screen that goes off and on again is no reason to greet`() {
    val page = open()
    val power = shadowOf(app.getSystemService(PowerManager::class.java))
    power.turnScreenOn(false)
    page.leave()
    power.turnScreenOn(true)
    page.comeBack()
    assertEquals(1, greetings)
  }

  @Test
  fun `whoever calls the ninja hears the ninja`() {
    open(Intent(app, MainActivity::class.java).putExtra(MainActivity.SUMMON, true))
    assertEquals(0, greetings)
  }

  @Test
  fun `a silent phone stays silent`() {
    app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
    open()
    assertEquals(0, greetings)
  }
}
