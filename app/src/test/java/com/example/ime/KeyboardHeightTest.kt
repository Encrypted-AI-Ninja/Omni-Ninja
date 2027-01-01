package com.example.ime

import android.content.Context
import android.os.Looper
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.PhoneKeyStore
import com.example.QuietMainThread
import com.example.ime.OpenKeyboard.FakePhone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric.buildActivity
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class KeyboardHeightTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val quietMainThread = QuietMainThread()

  private val screen = buildActivity(ComponentActivity::class.java).setup()
  private val activity = screen.get()
  private val window = KeyboardWindow(activity)

  @After fun closeScreen() = screen.close()

  @Test
  fun `the window grows when Android reports the navigation bar too late`() {
    PhoneSpellChecker.addTo(activity.application)
    val keyboard = Keyboard(activity, activity.lifecycleScope, FakePhone())
    val info = EditorInfo()
    keyboard.open(EditText(activity).onCreateInputConnection(info)!!, info)
    window.addView(ComposeView(activity).apply { setContent { KeyboardView(keyboard) } })
    activity.setContentView(FrameLayout(activity).apply { addView(window, MATCH_PARENT, WRAP_CONTENT) })
    shadowOf(Looper.getMainLooper()).idle()
    val height = window.height

    window.reportNavigationBar(100)
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(height + 100, window.height)
  }

  /** Like the window of a real keyboard: what its content asks for while Android measures it is lost. */
  private class KeyboardWindow(context: Context) : FrameLayout(context) {
    private var isBusy = false

    override fun requestLayout() {
      if (!isBusy) super.requestLayout()
    }

    /** Android has just given the window its place on the screen. That is how it learns about the bar. */
    fun reportNavigationBar(height: Int) {
      isBusy = true
      val bar = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, height)).build()
      ViewCompat.dispatchApplyWindowInsets(this, bar)
      measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(this.height, MeasureSpec.AT_MOST))
      layout(left, top, right, bottom)
      isBusy = false
    }
  }
}
