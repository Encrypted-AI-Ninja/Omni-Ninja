package com.example.ime

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.FakeAnthropic
import com.example.FakeGoogle
import com.example.FakeModel
import com.example.data.Brains
import com.example.data.Claude
import com.example.data.Gemini
import com.example.data.LocalModel
import com.example.voice.CypherLine
import org.robolectric.Shadows.shadowOf

/** The keyboard on the screen, typing into a real text field. */
class OpenKeyboard(private val rule: ComposeContentTestRule, private val google: FakeGoogle = FakeGoogle(), private val anthropic: FakeAnthropic = FakeAnthropic()) {
  val context: Application = ApplicationProvider.getApplicationContext()
  val settings = SavedKeyboardSettings(context)
  val phone = FakePhone()
  var fontScale by mutableStateOf(1f)
  lateinit var keyboard: Keyboard

  /** Holds what Android itself draws in the keyboard. */
  lateinit var window: View
    private set

  private val field = EditText(context)
  private var isShown = false

  init {
    PhoneSpellChecker.addTo(context)
  }

  /** The enter key's actions that reached the app. */
  val actions = mutableListOf<Int>()

  val text
    get() = field.text.toString()

  /** The user taps a text field. With [again], it is the app that starts the field it already has. */
  fun open(
    type: Int = PLAIN,
    startText: String = "",
    options: Int = 0,
    app: String = "com.example.chat",
    label: String? = null,
    again: Boolean = false,
  ) {
    show()
    rule.runOnIdle {
      field.inputType = type
      field.imeOptions = options
      field.setText(startText)
      field.setSelection(startText.length)
      val info = EditorInfo()
      val connection = field.onCreateInputConnection(info)!!
      info.packageName = app
      info.actionLabel = label
      val watched =
        object : InputConnectionWrapper(connection, false) {
          override fun performEditorAction(action: Int): Boolean = actions.add(action)

          override fun sendKeyEvent(event: KeyEvent) = true
        }
      keyboard.open(watched, info, again)
    }
    settle()
  }

  /** The keyboard goes away, and the field keeps its text. */
  fun close() {
    rule.runOnIdle { keyboard.close() }
    rule.waitForIdle()
  }

  private fun show() {
    if (isShown) return
    isShown = true
    rule.setContent {
      val scope = rememberCoroutineScope()
      val density = LocalDensity.current.density
      keyboard = remember { Keyboard(context, scope, phone, Brains(context, Gemini(context, google.api), Claude(context, anthropic.api)), phone.model) }
      window = LocalView.current.rootView
      CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) { KeyboardView(keyboard) }
    }
  }

  /** The key, button or line with this text or this name. */
  fun find(key: String): SemanticsNodeInteraction = rule.onNode(hasText(key) or hasContentDescription(key))

  fun tap(vararg keys: String) {
    for (key in keys) {
      find(key).performClick()
      settle()
    }
  }

  fun hold(key: String, millis: Long = 700) {
    find(key).performTouchInput {
      down(center)
      advanceEventTime(millis)
      up()
    }
    settle()
  }

  fun select(start: Int, end: Int) {
    rule.runOnIdle { field.setSelection(start, end) }
    settle()
  }

  /** The app itself changes the text. */
  fun change(newText: String) {
    rule.runOnIdle {
      field.setText(newText)
      field.setSelection(newText.length)
    }
    settle()
  }

  /** What the phone does after every change: the keyboard is told where the cursor is now. */
  fun settle() {
    rule.runOnIdle { keyboard.cursorMoved(field.selectionStart, field.selectionEnd) }
    rule.waitForIdle()
  }

  /** Waits for work that happens in the background, such as saving. */
  fun waitUntil(isDone: () -> Boolean) =
    rule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      isDone()
    }

  fun waitFor(key: String) = waitUntil { rule.onAllNodes(hasText(key) or hasContentDescription(key)).fetchSemanticsNodes().isNotEmpty() }

  fun waitForPart(text: String) = waitUntil { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

  class FakePhone : Keyboard.Phone {
    /** The phone's own AI. Most phones have none. */
    val model = FakeModel().apply { status = LocalModel.Status.Missing }

    /** What happens when another screen covers the text field, and when it is gone. */
    var onLeave: () -> Unit = {}
    var onReturn: () -> Unit = {}
    val felt = mutableListOf<Touch>()
    val opened = mutableListOf<String>()

    /** Other screens that the keyboard has sent the user to. */
    val started = mutableListOf<Intent>()

    override fun feel(touch: Touch, settings: KeyboardSettings) {
      felt += touch
    }

    /** What he has said, and how long each line takes. Zero as on a silent phone. */
    val said = mutableListOf<CypherLine>()
    var lineLength = 0L

    override fun say(line: CypherLine): Long {
      said += line
      return lineLength
    }

    override fun openSettings() {
      opened += "settings"
    }

    override fun openAiSettings() {
      opened += "AI settings"
    }

    override fun chooseKeyboard() {
      opened += "keyboards"
    }

    override fun askForMicrophone() {
      opened += "microphone"
    }

    /** False on a phone without an app for it. */
    var hasApps = true

    override fun start(screen: Intent) {
      if (!hasApps) throw ActivityNotFoundException()
      started += screen
    }

    override suspend fun <T : Any> inFront(work: suspend () -> T): T? {
      onLeave()
      model.isInFront = true
      return work().also {
        model.isInFront = false
        onReturn()
      }
    }
  }

  companion object {
    const val PLAIN = InputType.TYPE_CLASS_TEXT
    const val SENTENCES = PLAIN or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    const val PASSWORD = PLAIN or InputType.TYPE_TEXT_VARIATION_PASSWORD
  }
}
