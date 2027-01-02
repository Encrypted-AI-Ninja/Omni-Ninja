package com.example.ime

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.QuietMainThread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrontActivityTest {

  @get:Rule val quietMainThread = QuietMainThread()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val answer = CompletableDeferred<String>()
  private var hasStarted = false

  @Before
  fun keepClockStill() {
    // Or else the spinning star would spin forever at each look at the main thread.
    ShadowChoreographer.setPaused(true)
  }

  @Test
  fun `the work starts when the screen is in front, and its end closes the screen`() {
    val result = visit()
    assertFalse(hasStarted)

    val screen = arrive()
    assertTrue(hasStarted)
    assertFalse(screen.get().isFinishing)

    answer.complete("done")
    idle()
    assertEquals("done", result.getCompleted())
    assertTrue(screen.get().isFinishing)
    screen.close()
  }

  @Test
  fun `leaving the screen stops the work`() {
    val result = visit()
    val screen = arrive()

    screen.pause().stop()
    idle()

    assertNull(result.getCompleted())
    assertTrue(screen.get().isFinishing)
    screen.close()
  }

  @Test
  fun `a screen that never comes does not hold up the keyboard`() {
    val result = visit()
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10))

    assertNull(result.getCompleted())
    assertFalse(hasStarted)
    // It is late now, and has nothing to do any more.
    val screen = arrive()
    assertTrue(screen.get().isFinishing)
    screen.close()
  }

  private fun visit() =
    CoroutineScope(Dispatchers.Main).async {
      FrontActivity.inFront(context) {
        hasStarted = true
        answer.await()
      }
    }.also { idle() }

  /** Android puts the screen in front. */
  private fun arrive(): ActivityController<FrontActivity> {
    val intent: Intent = shadowOf(context).nextStartedActivity
    assertEquals(FrontActivity::class.java.name, intent.component!!.className)
    return Robolectric.buildActivity(FrontActivity::class.java, intent).setup().also { idle() }
  }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
