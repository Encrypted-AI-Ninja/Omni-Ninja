package com.example

import android.os.Looper
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * For tests that use Compose's state or its screens without one of its test rules. What still waits for the main thread
 * when a test ends gets lost together with the test's phone, and then Compose waits for it in every test that follows.
 */
class QuietMainThread : ExternalResource() {
  override fun after() = shadowOf(Looper.getMainLooper()).idle()
}
