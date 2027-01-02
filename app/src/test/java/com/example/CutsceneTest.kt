package com.example

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.data.SavedSwitch
import com.example.ui.CinematicSequenceOverlay
import com.example.ui.CompanionApp
import com.example.ui.Reel
import com.example.ui.theme.MyApplicationTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowMediaPlayer.InvalidStateBehavior
import org.robolectric.shadows.ShadowMediaPlayer.MediaInfo
import org.robolectric.shadows.ShadowMediaPlayer.State

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi", shadows = [CutsceneTest.PlayerWithSpeed::class])
class CutsceneTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var player: MediaPlayer
  private lateinit var view: View

  private val playing get() = shadowOf(player) as PlayerWithSpeed

  @Before
  fun aPhoneThatPlaysClips() {
    ShadowMediaPlayer.setMediaInfoProvider { MediaInfo(LENGTH, 0) }
    ShadowMediaPlayer.setCreateListener { player, shadow ->
      this.player = player
      shadow.invalidStateBehavior = InvalidStateBehavior.ASSERT
    }
  }

  @Test
  fun `the clip starts by itself once there is a screen to show it on`() {
    composeTestRule.setContent { Cutscene() }
    composeTestRule.waitForIdle()
    assertFalse("plays without a picture", player.isPlaying)

    giveItAScreen()

    assertTrue(player.isPlaying)
  }

  @Test
  fun `a scene button jumps to its scene`() {
    open()

    composeTestRule.onNodeWithText("3: ZEN").performClick()

    assertPlace(4_267..4_500)
    composeTestRule.onNodeWithText("3: ZEN").assertIsSelected()
    composeTestRule.onNodeWithText("SCENE 3: ZEN MODE").assertIsDisplayed()
  }

  @Test
  fun `the text follows the clip`() {
    open()
    composeTestRule.onNodeWithText("SCENE 1: THE SWIPE").assertIsDisplayed()

    playing.setCurrentPosition(5_500)
    composeTestRule.mainClock.advanceTimeBy(200)

    composeTestRule.onNodeWithText("SCENE 4: DUCK ALERT").assertIsDisplayed()
  }

  @Test
  fun `pause holds the clip and play goes on from there`() {
    open()
    playing.setCurrentPosition(3_000)

    composeTestRule.onNodeWithContentDescription("Pause").performClick()
    assertFalse(player.isPlaying)

    composeTestRule.onNodeWithContentDescription("Play").performClick()
    assertTrue(player.isPlaying)
    assertPlace(3_000..3_500)
  }

  @Test
  fun `a tap on the picture pauses it too`() {
    open()

    composeTestRule.onNodeWithTag("cutscene_clip").performClick()

    assertFalse(player.isPlaying)
  }

  @Test
  fun `a scene button also plays a paused clip`() {
    open()
    composeTestRule.onNodeWithContentDescription("Pause").performClick()

    composeTestRule.onNodeWithText("2: STAR").performClick()

    assertTrue(player.isPlaying)
  }

  @Test
  fun `next scene goes through one clip after the other and back to the first`() {
    open()

    val titles = listOf("STAR THROW", "ZEN MODE", "DUCK ALERT", "THE REBOOT", "HARDWARE BRIDGE", "THE TURN", "SMOKE EVASION", "THE SWIPE")
    for (title in titles) {
      composeTestRule.onNodeWithText("NEXT SCENE").performScrollTo().performClick()
      if (title == "THE REBOOT" || title == "THE SWIPE") giveItAScreen()
      composeTestRule.onNode(hasText(": $title", substring = true) and hasText("SCENE", substring = true)).assertExists()
    }
  }

  @Test
  fun `the second clip starts when the first one is over, and the last one ends with the play button`() {
    open()

    ShadowLooper.idleMainLooper(LENGTH + 1_000L, TimeUnit.MILLISECONDS)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("film_1").assertIsSelected()
    giveItAScreen()
    assertTrue(player.isPlaying)
    composeTestRule.onNodeWithText("SCENE 1: THE REBOOT").assertExists()

    ShadowLooper.idleMainLooper(LENGTH + 1_000L, TimeUnit.MILLISECONDS)
    composeTestRule.onNodeWithContentDescription("Play").performClick()
    assertTrue(player.isPlaying)
    assertPlace(0..500)
  }

  // --- The user's own clips ---

  @Test
  fun `a clip of the user joins the reel, plays, and can be taken out again`() {
    val film = Uri.parse("content://films/blood_eagle.mp4")
    composeTestRule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides FilePicker(film)) { Cutscene() } }
    giveItAScreen()

    composeTestRule.onNodeWithTag("film_add").performScrollTo().performClick()
    composeTestRule.waitUntil(5_000) { Reel(context).clips.size == 3 }
    composeTestRule.onNodeWithTag("film_2").performScrollTo().performClick()
    giveItAScreen()

    assertEquals(film, playing.sourceUri)
    assertTrue(player.isPlaying)
    composeTestRule.onNodeWithTag("film_out_2").performScrollTo().performClick()
    composeTestRule.waitUntil(5_000) { Reel(context).clips.size == 2 }
    composeTestRule.onNodeWithTag("film_1").assertIsSelected()
  }

  @Test
  fun `the speed button slows the clip down, then speeds it up`() {
    open()
    assertEquals(null, playing.speed)

    composeTestRule.onNodeWithText("1.0x SPEED").performScrollTo().performClick()
    assertEquals(0.5f, playing.speed)
    composeTestRule.onNodeWithText("0.5x SPEED").performClick()
    assertEquals(2f, playing.speed)
    composeTestRule.onNodeWithText("2.0x SPEED").performClick()
    assertEquals(1f, playing.speed)
  }

  @Test
  fun `another speed does not start a paused clip`() {
    open()
    composeTestRule.onNodeWithContentDescription("Pause").performClick()

    composeTestRule.onNodeWithText("1.0x SPEED").performScrollTo().performClick()
    assertFalse(player.isPlaying)

    composeTestRule.onNodeWithContentDescription("Play").performClick()
    assertEquals(0.5f, playing.speed)
  }

  @Test
  fun `the sound can be switched off and on`() {
    open()
    assertEquals(1f, playing.leftVolume)

    composeTestRule.onNodeWithContentDescription("Sound off").performClick()
    assertEquals(0f, playing.leftVolume)

    composeTestRule.onNodeWithContentDescription("Sound on").performClick()
    assertEquals(1f, playing.leftVolume)
  }

  @Test
  fun `a muted ninja keeps quiet in the cutscene as well`() {
    SavedSwitch.ninjaMuted(ApplicationProvider.getApplicationContext<Context>()).isOn = true

    open()

    assertEquals(0f, playing.leftVolume)
  }

  @Test
  fun `closing the cutscene lets go of the clip`() {
    open()

    composeTestRule.onNodeWithTag("btn_close_cinematic").performClick()
    composeTestRule.waitForIdle()

    assertEquals(State.END, playing.state)
  }

  @Test
  fun `the clip waits while the app is in the background`() {
    val app = Screen()
    composeTestRule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides app) { Cutscene() } }
    giveItAScreen()

    composeTestRule.runOnIdle { app.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
    assertFalse(player.isPlaying)

    composeTestRule.runOnIdle { app.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START) }
    assertTrue(player.isPlaying)
  }

  @Test
  fun `a phone that cannot play the clip says so`() {
    ShadowMediaPlayer.setMediaInfoProvider { throw IllegalArgumentException("no such codec") }

    composeTestRule.setContent { Cutscene() }

    composeTestRule.onNodeWithText("This phone can't play the clip.").assertIsDisplayed()
  }

  @Test
  fun `a clip that breaks off says so`() {
    open()

    composeTestRule.runOnIdle { playing.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0) }

    composeTestRule.onNodeWithText("This phone can't play the clip.").assertIsDisplayed()
    composeTestRule.onNodeWithText("2: STAR").performClick()
    composeTestRule.onNodeWithTag("btn_close_cinematic").performClick()
  }

  @Test
  fun `turning the phone keeps the place in the clip`() {
    val turn = StateRestorationTester(composeTestRule)
    turn.setContent { Cutscene() }
    giveItAScreen()
    composeTestRule.onNodeWithTag("film_1").performScrollTo().performClick()
    giveItAScreen()
    playing.setCurrentPosition(2_500)
    composeTestRule.mainClock.advanceTimeBy(200)

    turn.emulateSavedInstanceStateRestore()
    giveItAScreen()

    assertPlace(2_500..3_000)
    composeTestRule.onNodeWithText("SCENE 2: HARDWARE BRIDGE").assertExists()
  }

  @Test
  fun `the cutscene stays open when the phone is turned`() {
    val turn = StateRestorationTester(composeTestRule)
    turn.setContent { MyApplicationTheme { CompanionApp() } }
    composeTestRule.onNodeWithTag("btn_play_cinematic_main").performClick()

    turn.emulateSavedInstanceStateRestore()

    composeTestRule.onNodeWithTag("cinematic_overlay_container").assertExists()
  }

  @Test
  fun `the picture is as wide as the phone`() {
    open()

    val picture = composeTestRule.onNodeWithTag("cutscene_clip").getUnclippedBoundsInRoot()

    assertTrue("${picture.width} wide", picture.width > 375.dp)
    assertEquals(16f / 9f, picture.width / picture.height, 0.02f)
  }

  @Test
  @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
  fun `on a phone held sideways the picture fills the height and the buttons stay in reach`() {
    open()

    val picture = composeTestRule.onNodeWithTag("cutscene_clip").getUnclippedBoundsInRoot()
    assertTrue("${picture.height} tall", picture.height > 340.dp)
    composeTestRule.onNodeWithTag("btn_close_cinematic").assertIsDisplayed()
    composeTestRule.onNodeWithText("4: DUCK").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("NEXT SCENE").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `every clip is in the app, and not squeezed, so that the player can open it`() {
    for (clip in Reel(context).clips) {
      context.contentResolver.openInputStream(clip.source)!!.use {
        val start = ByteArray(12)
        it.read(start)
        assertEquals(clip.title, "ftyp", String(start, 4, 4))
      }
    }
  }

  private val context get() = ApplicationProvider.getApplicationContext<Context>()

  @Composable
  private fun Cutscene() {
    view = LocalView.current
    var isOpen by remember { mutableStateOf(true) }
    MyApplicationTheme { if (isOpen) CinematicSequenceOverlay(onDismiss = { isOpen = false }) }
  }

  private fun open() {
    composeTestRule.setContent { Cutscene() }
    giveItAScreen()
  }

  /** What a real phone does by itself as soon as the picture is on the screen. */
  private fun giveItAScreen() {
    composeTestRule.runOnIdle {
      val picture = view.all().filterIsInstance<TextureView>().single()
      picture.surfaceTextureListener!!.onSurfaceTextureAvailable(SurfaceTexture(0), 1280, 720)
    }
    composeTestRule.waitForIdle()
  }

  private fun assertPlace(expected: IntRange) {
    val place = composeTestRule.runOnIdle { player.currentPosition }
    assertTrue("at $place", place in expected)
  }

  private fun View.all(): Sequence<View> =
    sequenceOf(this) + if (this is ViewGroup) (0 until childCount).asSequence().flatMap { getChildAt(it).all() } else emptySequence()

  private class Screen : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
  }

  /** The test phone's player does not know speeds. */
  @Implements(MediaPlayer::class)
  class PlayerWithSpeed : ShadowMediaPlayer() {
    var speed: Float? = null

    @Implementation
    fun setPlaybackParams(params: PlaybackParams) {
      speed = params.speed
      start()
    }
  }

  private companion object {
    const val LENGTH = 10_000
  }
}
