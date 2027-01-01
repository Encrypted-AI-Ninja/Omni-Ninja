package com.example

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import java.util.regex.Pattern
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Slow virtual phones put windows such as "Media picker isn't responding" in front of everything. They belong to other apps and say
 * nothing about this one, so they are answered with "Wait", or closed where there is nothing to wait for. Without this, a test would
 * look at such a window until it is stopped from outside.
 */
class SystemPopups : TestWatcher() {
  private val phone: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

  override fun starting(description: Description) {
    phone.executeShellCommand("settings put global hide_error_dialogs 1")
    clear()
  }

  override fun finished(description: Description) {
    clear()
    phone.executeShellCommand("settings delete global hide_error_dialogs")
  }

  /** True if there was one. */
  fun clear(): Boolean {
    if (!phone.hasObject(By.text(NOT_RESPONDING))) return false
    val button = phone.findObject(By.res("android", "aerr_wait")) ?: phone.findObject(By.res("android", "aerr_close")) ?: phone.findObject(By.res("android", "aerr_restart"))
    button?.click() ?: phone.pressBack()
    return true
  }

  /** Looks again and again until it is so, and puts away whatever Android lays over it. Ends by itself. */
  fun waitUntil(what: String, seconds: Long = 60, isSo: () -> Boolean) {
    val end = SystemClock.uptimeMillis() + seconds * 1_000
    while (!isSo()) {
      if (SystemClock.uptimeMillis() > end) throw AssertionError("After $seconds seconds still not: $what")
      clear()
      SystemClock.sleep(250)
    }
  }

  private companion object {
    val NOT_RESPONDING: Pattern = Pattern.compile(".*(isn.t responding|keeps stopping|has stopped).*", Pattern.DOTALL or Pattern.CASE_INSENSITIVE)
  }
}
