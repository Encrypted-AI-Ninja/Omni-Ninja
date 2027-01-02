package com.example

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AndroidUiDispatcher
import java.lang.reflect.Method
import kotlin.coroutines.ContinuationInterceptor
import org.robolectric.Shadows.shadowOf
import org.robolectric.TestLifecycleApplication

/**
 * Robolectric takes this one in place of [OmniNinjaApp], because of its name.
 *
 * Compose notes that it has asked the main thread for a moment, and asks no second time. If a test ends right then, Robolectric throws
 * the request away, and no later test in the same process ever comes to rest. So whatever is still waiting gets its turn here.
 */
class TestOmniNinjaApp : OmniNinjaApp(), TestLifecycleApplication {
  /** A thread of the last test may have been a moment too late for that. Its request is gone, so what waits is answered here. */
  override fun beforeTest(method: Method) {
    val dispatcher = AndroidUiDispatcher.Main[ContinuationInterceptor]!!
    val answer = dispatcher.javaClass.getDeclaredField("dispatchCallback").apply { isAccessible = true }.get(dispatcher)
    (answer as Runnable).run()
  }

  override fun prepareTest(test: Any) = Unit

  override fun afterTest(method: Method) {
    Snapshot.sendApplyNotifications()
    shadowOf(Looper.getMainLooper()).idle()
  }
}
