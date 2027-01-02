package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.ui.CompanionViewModel
import com.example.ui.CompanionViewModelFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReopenAppTest {

  /**
   * Once the database is open, the saved profile sometimes loads while the view model is still being
   * built. That depends on timing, so this reopens the app many times.
   */
  @Test
  fun `reopening the app does not crash when the saved profile loads at once`() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    val crashes = mutableListOf<Throwable>()
    val mainThread = Thread.currentThread()
    val originalHandler = mainThread.uncaughtExceptionHandler
    mainThread.setUncaughtExceptionHandler { _, crash -> crashes += crash }

    try {
      repeat(200) {
        val store = ViewModelStore()
        ViewModelProvider(store, CompanionViewModelFactory(application))[CompanionViewModel::class.java]
        shadowOf(Looper.getMainLooper()).idle()
        store.clear()
      }
    } finally {
      mainThread.uncaughtExceptionHandler = originalHandler
    }

    assertEquals(emptyList<Throwable>(), crashes)
  }
}
