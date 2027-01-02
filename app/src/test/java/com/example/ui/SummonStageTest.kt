package com.example.ui

import android.app.Application
import android.os.Looper
import android.speech.RecognizerIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.avatar.LipSync
import com.example.data.Brains
import com.example.data.SavedSwitch
import com.example.ui.theme.MyApplicationTheme
import com.example.voice.CypherLine
import com.example.voice.FakePhoneVoice
import com.example.voice.FakePlayer
import com.example.voice.Sound
import com.example.voice.Speaker
import com.example.voice.Talker
import com.example.voice.Voices
import java.time.Duration
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class SummonStageTest {
  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val phone = FakePhoneVoice()
  private val job = Job()
  private var kicks = 0
  private val played = mutableListOf<Sound>()
  private val voices = Voices(context, Speaker(context, LipSync(context)) { sound -> FakePlayer(sound).also { played += sound } }, phone)
  private val summon =
    Summon(Brains(context), voices, CoroutineScope(Dispatchers.Main.immediate + job), Random(1)) { kicks++ }

  @After fun end() = job.cancel()

  private fun call(who: Talker) {
    rule.setContent { MyApplicationTheme { SummonStage(summon) } }
    rule.runOnIdle { summon.call(who) }
    rule.waitForIdle()
  }

  @Test
  fun `he comes with a line of his own, says it out loud, and goes when he is told`() {
    call(Talker.Cypher)
    val line = summon.show.value.words
    assertTrue(line.isNotEmpty())
    rule.onNodeWithTag("summon_words").assertTextContains(line)
    rule.waitUntil(5_000) {
      // His recording has to end first, and time stands still here.
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
      phone.read.isNotEmpty()
    }
    assertTrue(phone.read.first(), line.startsWith(phone.read.first()))
    assertEquals("his own recording comes first", CypherLine.Online.takes[0].length.toDouble(), played.first().length.toDouble(), 60.0)

    rule.onNodeWithTag("summon_close").performClick()
    rule.onNodeWithTag("summon_stage").assertDoesNotExist()
    assertNull(summon.show.value.who)
  }

  @Test
  fun `he also leaves the stage when he is told to kick rocks`() {
    call(Talker.Vector)
    rule.onNodeWithTag("summon_input").performTextInput("Kick rocks, will you?")
    rule.onNodeWithTag("summon_send").performClick()
    rule.waitForIdle()

    assertNull(summon.show.value.who)
    assertEquals(1, kicks)
  }

  @Test
  fun `a tap on him does not reach the screen behind him`() {
    var taps = 0
    rule.setContent {
      MyApplicationTheme {
        Box(Modifier.fillMaxSize().clickable { taps++ })
        SummonStage(summon)
      }
    }
    rule.runOnIdle { summon.call(Talker.Cypher) }
    rule.onNodeWithTag("summon_stage").performTouchInput { click(center) }
    rule.waitForIdle()

    assertEquals(0, taps)
  }

  @Test
  @Config(qualifiers = "w360dp-h380dp-xhdpi")
  fun `on a short screen the words make room for the buttons and the field`() {
    call(Talker.Cypher)
    rule.onNodeWithTag("summon_input").assertHeightIsAtLeast(40.dp)
    rule.onNodeWithTag("wish_Joke").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `without a key he still has jokes, and nobody is asked for them`() {
    call(Talker.Vector)
    rule.onNodeWithTag("wish_Joke").performClick()

    rule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      summon.show.value.words in Summon.Wish.Joke.ready
    }
  }

  /** Google's speech window would send his voice out. */
  @Test
  fun `in offline mode and under the incognito shield his microphone stays shut, and he says why`() {
    call(Talker.Sugartaint)
    rule.runOnIdle { summon.hush() }
    for (switch in listOf(SavedSwitch.offlineMode(context), SavedSwitch.incognito(context))) {
      switch.isOn = true
      rule.waitForIdle()
      rule.onNodeWithTag("summon_mic").performClick()

      rule.onNodeWithTag("summon_deaf").assertExists()
      assertNull(shadowOf(context).nextStartedActivityForResult)
      switch.isOn = false
    }
    rule.onNodeWithTag("summon_mic").performClick()
    rule.waitForIdle()
    val asked = shadowOf(context).nextStartedActivity ?: shadowOf(context).nextStartedActivityForResult?.intent
    if (asked != null) assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, asked.action)
    else rule.onNodeWithTag("summon_deaf").assertTextContains("no speech service", substring = true)
  }
}
