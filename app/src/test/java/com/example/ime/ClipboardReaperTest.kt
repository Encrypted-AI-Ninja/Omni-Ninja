package com.example.ime

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import android.os.PersistableBundle
import androidx.test.core.app.ApplicationProvider
import com.example.data.SavedSwitch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** All numbers in here are made up. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClipboardReaperTest {

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val clipboard = application.getSystemService(ClipboardManager::class.java)
  private val privacy = SavedSwitch.privacy(application).apply { isOn = true }

  private val copied
    get() = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()

  @Test
  fun `a private detail disappears after 45 seconds`() = reaping {
    copy("SSN 123-45-6789")

    advanceTimeBy(44_000)
    assertEquals("SSN 123-45-6789", copied)
    advanceTimeBy(1_100)
    assertEquals("", copied)
  }

  @Test
  fun `an everyday text stays`() = reaping {
    copy("See you at 10:30")

    advanceTimeBy(600_000)

    assertEquals("See you at 10:30", copied)
  }

  /** Password managers mark what they copy. */
  @Test
  fun `a password that is marked as one disappears too`() = reaping {
    copy("correct horse", isMarked = true)

    advanceTimeBy(45_100)

    assertEquals("", copied)
  }

  @Test
  fun `a switched-off screen takes the detail along at once`() = reaping {
    copy("claim number WA-2024-00981")

    turnScreenOff()

    assertEquals("", copied)
  }

  @Test
  fun `a switched-off screen leaves an everyday text alone`() = reaping {
    copy("See you at 10:30")

    turnScreenOff()

    assertEquals("See you at 10:30", copied)
  }

  @Test
  fun `the time starts again with every detail, and what came after one is safe`() = reaping {
    copy("SSN 123-45-6789")
    advanceTimeBy(30_000)
    copy("SSN 987-65-4321")
    advanceTimeBy(30_000)
    assertEquals("SSN 987-65-4321", copied)

    copy("See you at 10:30")
    advanceTimeBy(60_000)
    assertEquals("See you at 10:30", copied)
  }

  /** The keyboard may have been restarted in between. */
  @Test
  fun `a detail that was already there goes as well`() = runTest {
    copy("SSN 123-45-6789")
    reap()

    advanceTimeBy(45_100)

    assertEquals("", copied)
  }

  @Test
  fun `the privacy switch decides, also in the middle of it`() = reaping {
    privacy.isOn = false
    settle()
    copy("SSN 123-45-6789")
    advanceTimeBy(60_000)
    assertEquals("SSN 123-45-6789", copied)

    privacy.isOn = true
    settle()
    advanceTimeBy(45_100)
    assertEquals("", copied)
  }

  private fun reaping(test: suspend TestScope.() -> Unit) = runTest {
    reap()
    test()
  }

  private fun TestScope.reap() {
    backgroundScope.launch { ClipboardReaper(application).reap() }
    settle()
  }

  private fun TestScope.copy(text: String, isMarked: Boolean = false) {
    val clip = ClipData.newPlainText("", text)
    if (isMarked) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    clipboard.setPrimaryClip(clip)
    settle()
  }

  private fun TestScope.turnScreenOff() {
    application.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    settle()
  }

  private fun TestScope.settle() {
    runCurrent()
    shadowOf(Looper.getMainLooper()).idle()
    runCurrent()
  }
}
