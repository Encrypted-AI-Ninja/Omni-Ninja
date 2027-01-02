package com.example

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import java.lang.reflect.Method
import org.robolectric.Shadows.shadowOf
import org.robolectric.TestLifecycleApplication

/**
 * Robolectric takes this one in place of [OmniNinjaApp], because of its name.
 *
 * Compose notes that it has asked the main thread for a moment, and asks no second time. If a test ends right then, Robolectric throws
 * the request away, and no later test in the same process ever comes to rest. So whatever is still waiting gets its turn here.
 */
class TestOmniNinjaApp : OmniNinjaApp(), TestLifecycleApplication {
  override fun beforeTest(method: Method) = Unit

  override fun prepareTest(test: Any) = Unit

  override fun afterTest(method: Method) {
    Snapshot.sendApplyNotifications()
    shadowOf(Looper.getMainLooper()).idle()
  }
}
