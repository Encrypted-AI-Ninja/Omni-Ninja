package com.example.ime

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethod
import android.view.inputmethod.InputMethodInfo
import android.widget.EditText
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.QuietMainThread
import com.example.data.SavedSwitch
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The keyboard as Android starts it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class NinjaSeekServiceTest {

  @get:Rule val quietMainThread = QuietMainThread()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val controller = Robolectric.buildService(NinjaSeekService::class.java)
  private lateinit var android: InputMethod
  private val service
    get() = controller.get()

  @After
  fun stopKeyboard() {
    if (service.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) controller.destroy()
  }

  @Test
  fun `Android finds the keyboard under its name`() {
    val found =
      context.packageManager
        .queryIntentServices(Intent(InputMethod.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
        .single()

    val keyboard = InputMethodInfo(context, found)

    assertEquals("Ninja Seek", keyboard.loadLabel(context.packageManager).toString())
    assertEquals("android.permission.BIND_INPUT_METHOD", found.serviceInfo.permission)
    assertEquals(1, keyboard.subtypeCount)
    assertTrue("not offered for passwords", keyboard.getSubtypeAt(0).isAsciiCapable)
  }

  @Test
  fun `the keyboard types into the field that was tapped`() {
    startKeyboard()
    val name = tapField()
    press("h", "i")

    val city = tapField()
    press("y")

    assertEquals("hi", name.text.toString())
    assertEquals("y", city.text.toString())
  }

  @Test
  fun `the screen shield hides the keyboard from screenshots too`() {
    startKeyboard()
    tapField()
    fun isShielded() = service.window.window!!.attributes.flags and FLAG_SECURE != 0
    assertFalse(isShielded())

    SavedSwitch.screenShield(context).isOn = true
    shadowOf(Looper.getMainLooper()).idle()

    assertTrue(isShielded())
  }

  @Test
  fun `the keyboard is ready for logins, and forgets them when another field is tapped`() {
    startKeyboard()
    tapField(PASSWORD)
    val abilities = UiVersions.newStylesBuilder().addStyle(InlineSuggestionUi.newStyleBuilder().build()).build()
    assertEquals(1, service.onCreateInlineSuggestionsRequest(abilities)!!.inlinePresentationSpecs.size)

    val keyboard = ReflectionHelpers.getField<Keyboard>(service, "keyboard")
    keyboard.logins.show(listOf({ done -> done(View(context)) }))
    assertEquals(1, keyboard.logins.chips.size)
    tapField(PLAIN)
    assertEquals(0, keyboard.logins.chips.size)
  }

  @Test
  fun `the keyboard rests while it is hidden and wakes up for the next field`() {
    startKeyboard()
    tapField()
    assertEquals(Lifecycle.State.RESUMED, service.lifecycle.currentState)

    service.hideWindow()
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(Lifecycle.State.CREATED, service.lifecycle.currentState)

    val field = tapField(PASSWORD)
    press("x")
    assertEquals("x", field.text.toString())

    controller.destroy()
    assertEquals(Lifecycle.State.DESTROYED, service.lifecycle.currentState)
  }

  /** Android lays nothing out if the keyboard comes back just as it was. */
  @Test
  fun `the ninja knows where the keyboard begins, each time it opens`() {
    startKeyboard()
    tapField()
    assertNotNull(KeyboardRim.top.value)

    service.hideWindow()
    shadowOf(Looper.getMainLooper()).idle()
    assertNull(KeyboardRim.top.value)

    service.onWindowShown()
    val rim = ReflectionHelpers.getField<View>(service, "keys")
    assertTrue(rim.height > 0)
    tapField()
    assertNotNull(KeyboardRim.top.value)
  }

  @Test
  fun `the gear opens the keyboard's page`() {
    startKeyboard()
    tapField()

    press("More tools")
    press("Keyboard settings")

    val page = shadowOf(context).nextStartedActivity
    assertEquals(KeyboardSettingsActivity::class.java.name, page.component?.className)
    assertTrue("only an activity may leave this out", page.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
  }

  @Test
  @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
  fun `the keyboard never covers the whole screen`() {
    startKeyboard()
    tapField()

    assertFalse(service.onEvaluateFullscreenMode())
  }

  /** What Android does when Ninja Seek becomes the phone's keyboard. */
  private fun startKeyboard() {
    PhoneSpellChecker.addTo(context)
    controller.create()
    android = service.onCreateInputMethodInterface()
    // The test phone cannot do this the usual way.
    ReflectionHelpers.callInstanceMethod<Any?>(service.window, "setToken", ClassParameter.from(IBinder::class.java, Binder()))
  }

  private fun tapField(type: Int = PLAIN): EditText {
    val field = EditText(context).apply { inputType = type }
    val info = EditorInfo()
    val connection = field.onCreateInputConnection(info)!!
    info.packageName = "com.example.chat"
    android.startInput(connection, info)
    service.showWindow(true)
    shadowOf(Looper.getMainLooper()).idle()
    return field
  }

  /** Presses the keys with these letters, or the buttons with these names. */
  private fun press(vararg keys: String) {
    for (key in keys) {
      val node =
        nodes().single {
          val names = it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
          key in names + it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text }
        }
      node.config[SemanticsActions.OnClick].action!!()
      shadowOf(Looper.getMainLooper()).idle()
    }
  }

  private fun nodes(): List<SemanticsNode> =
    service.window.window!!.decorView.all().filterIsInstance<ViewRootForTest>().single().semanticsOwner
      .getAllSemanticsNodes(mergingEnabled = true)

  private fun View.all(): Sequence<View> =
    sequenceOf(this) + if (this is ViewGroup) (0 until childCount).asSequence().flatMap { getChildAt(it).all() } else emptySequence()
}
