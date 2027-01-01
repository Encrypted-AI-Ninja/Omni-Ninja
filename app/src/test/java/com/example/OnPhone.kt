package com.example

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Runs something on the phone's main thread, as the app does, and lets the phone's clock go on until it is done. */
fun <T> onPhone(work: suspend CoroutineScope.() -> T): T {
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  val result = scope.async(block = work)
  val end = System.nanoTime() + 20_000_000_000
  while (!result.isCompleted) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
    if (!result.isCompleted) Thread.sleep(1)
    check(System.nanoTime() < end) { "This never ends." }
  }
  scope.cancel()
  @Suppress("OPT_IN_USAGE")
  return result.getCompleted()
}
