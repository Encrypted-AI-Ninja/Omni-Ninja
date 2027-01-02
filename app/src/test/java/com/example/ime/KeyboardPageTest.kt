package com.example.ime

import android.Manifest.permission.RECORD_AUDIO
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.ime.KeyboardSetup.State.Allowed
import com.example.ime.KeyboardSetup.State.InUse
import com.example.ime.KeyboardSetup.State.Off
import com.example.ui.CompanionViewModel
import com.example.ui.KeyboardCard
import com.example.ui.KeyboardPage
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** The keyboard's page in the app. The screen is extra tall, so that nothing has to scroll. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h12000dp-xhdpi")
class KeyboardPageTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val settings = SavedKeyboardSettings(app)

  @Before fun addSpellChecker() = PhoneSpellChecker.addTo(app)

  @After fun resetSpellChecker() = PhoneSpellChecker.reset()

  // --- Turning it on ---

  @Test
  fun `the page leads through both steps and notices when they are done`() {
    keyboardIs(Off)
    open()
    find("CHOOSE KEYBOARD").assertIsNotEnabled()

    find("OPEN ANDROID'S LIST").performClick()
    assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, shadowOf(app).nextStartedActivity.action)

    keyboardIs(Allowed)
    find("OPEN ANDROID'S LIST").assertDoesNotExist()
    find("CHOOSE KEYBOARD").assertIsEnabled()

    keyboardIs(InUse)
    find("CHOOSE KEYBOARD").assertDoesNotExist()
    find("NINJA SEEK IS YOUR KEYBOARD").assertExists()
  }

  @Test
  fun `a phone that hides its list of keyboards gets an explanation`() {
    keyboardIs(Off)
    open()
    shadowOf(app).checkActivities(true)

    find("OPEN ANDROID'S LIST").performClick()

    assertTrue(ShadowToast.getTextOfLatestToast().contains("Android's settings"))
  }

  @Test
  fun `the box to try the keyboard is there once it is in use`() {
    keyboardIs(Allowed)
    open()
    rule.onNodeWithTag(TRY_BOX).assertDoesNotExist()

    keyboardIs(InUse)

    rule.onNodeWithTag(TRY_BOX).performTextInput("Hello")
    rule.onNodeWithTag(TRY_BOX).assertTextContains("Hello")
  }

  @Test
  fun `the card on the Tactical tab says how far the keyboard is and leads to the page`() {
    keyboardIs(Off)
    rule.setContent { MyApplicationTheme { KeyboardCard() } }
    find("NOT TURNED ON YET").assertExists()

    keyboardIs(Allowed)
    find("ONE STEP TO GO").assertExists()

    keyboardIs(InUse)
    find("IN USE").assertExists()
    find("KEYBOARD SETTINGS").performClick()
    assertEquals(KeyboardSettingsActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
  }

  // --- Looks ---

  @Test
  fun `a theme and a letter color can be chosen`() {
    open()

    find("Cyber Neon").performClick()
    find("Red letters").performClick()

    find("Cyber Neon").assertIsSelected()
    find("Red letters").assertIsSelected()
    assertEquals(KeyboardTheme.CyberNeon, settings.now.theme)
    assertEquals(LetterColor.Red, settings.now.letterColor)
  }

  @Test
  fun `a letter color that nobody could read is explained`() {
    settings.change { it.copy(theme = KeyboardTheme.GhostLight) }
    open()
    find(UNREADABLE).assertDoesNotExist()

    find("Yellow letters").performClick()
    find(UNREADABLE).assertExists()

    find("Forged Steel").performClick()
    find(UNREADABLE).assertDoesNotExist()
  }

  @Test
  fun `the height and the background follow their sliders`() {
    open()

    rule.onNodeWithTag("slider_height").performSemanticsAction(SemanticsActions.SetProgress) { it(400f) }
    rule.onNodeWithTag("slider_background").performSemanticsAction(SemanticsActions.SetProgress) { it(55f) }

    find("Height: 400").assertExists()
    find("Background: 55% solid").assertExists()
    assertEquals(400 to 55, settings.now.run { height to solidity })
  }

  @Test
  fun `the keyboard can be raised, and the letters can be changed`() {
    open()

    rule.onNodeWithTag("slider_raised").performSemanticsAction(SemanticsActions.SetProgress) { it(80f) }
    rule.onNodeWithTag("font_EasyToRead").performClick()
    rule.onNodeWithTag("slider_key_text").performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
    rule.onNodeWithTag("slider_panel_text").performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
    rule.onNodeWithTag("haptics_HeavyForgeThud").performClick()

    find("Raised: 80").assertExists()
    rule.onNodeWithTag("font_EasyToRead").assertIsSelected()
    val wanted = KeyboardSettings(bottomOffsetDp = 80, font = KeyFont.EasyToRead, keyTextSize = 120, panelTextSize = 150, haptics = Haptics.HeavyForgeThud)
    assertEquals(wanted, settings.now)
  }

  // --- Switches ---

  @Test
  fun `every switch changes the keyboard`() {
    val switches =
      mapOf<String, (KeyboardSettings) -> Boolean>(
        "Brave" to { Browser.Brave in it.tallIn },
        "Firefox" to { Browser.Firefox in it.tallIn },
        "Chrome" to { Browser.Chrome in it.tallIn },
        "Capital letters" to KeyboardSettings::autoCapitals,
        "Fix typos by itself" to KeyboardSettings::autoCorrect,
        "Better spellings" to KeyboardSettings::suggestions,
        "Two spaces make a period" to KeyboardSettings::doubleSpacePeriod,
        "Swipe left to erase" to KeyboardSettings::swipePurge,
        "Key ticks" to KeyboardSettings::keySounds,
        "Forged steel" to KeyboardSettings::steelSounds,
        "Stars and explosions" to KeyboardSettings::cueSounds,
        "Clipboard history" to KeyboardSettings::keepsClips,
      )
    open()

    for ((name, isOn) in switches) {
      val before = settings.now
      find(name).run { if (isOn(before)) assertIsOn() else assertIsOff() }

      find(name).performClick()

      find(name).run { if (isOn(before)) assertIsOff() else assertIsOn() }
      assertEquals("$name did nothing", !isOn(before), isOn(settings.now))
      val others = switches - name
      assertEquals("$name changed more", others.map { it.value(before) }, others.map { it.value(settings.now) })
    }
  }

  @Test
  fun `a phone without a spell checker is told why there are no better spellings`() {
    PhoneSpellChecker.isSwitchedOn = false
    open()
    find(NO_SPELL_CHECKER, substring = true).assertExists()

    PhoneSpellChecker.isSwitchedOn = true
    leaveAndComeBack()

    find(NO_SPELL_CHECKER, substring = true).assertDoesNotExist()
    assertEquals("a talk with the spell checker was left open", 0, PhoneSpellChecker.open)
  }

  @Test
  fun `switching the clipboard history off erases it`() {
    runBlocking { Clips(app).add("my address") }
    open()

    find("Clipboard history").performClick()

    waitUntil { runBlocking { Clips(app).all.first() }.isEmpty() }
  }

  // --- Macros ---

  @Test
  fun `macros are saved while they are typed`() {
    openWithMacros()

    rule.onNodeWithTag("macro_key_0").performTextReplacement("H")
    rule.onNodeWithTag("macro_text_0").performTextReplacement("12 Home Street")

    waitUntil { macros().first() == Macro("h", "12 Home Street") }
    assertEquals(Macros.FIRST.drop(1), macros().drop(1))
  }

  @Test
  fun `saved macros can be changed later`() {
    runBlocking { Macros(app).save(listOf(Macro("a", "one"), Macro("b", "two"), Macro("c", "three"))) }
    openWithMacros()
    rule.onNodeWithTag("macro_text_1").assertTextContains("two")

    rule.onNodeWithTag("macro_text_1").performTextClearance()

    waitUntil { macros()[1] == Macro("b", "") }
  }

  @Test
  fun `a macro hangs on one letter`() {
    openWithMacros()
    val key = rule.onNodeWithTag("macro_key_0")

    key.performTextReplacement("ek")
    key.assertTextContains("k")
    // Typed in front of the letter that was there.
    key.performTextReplacement("xk")
    key.assertTextContains("x")
    // The keyboard hides itself with the number keys.
    key.performTextReplacement("x1")
    key.assertTextContains("x")
    key.performTextReplacement("é")

    waitUntil { macros().first().letter == "" }
  }

  @Test
  fun `two macros on the same letter are pointed out`() {
    openWithMacros()
    find(SAME_LETTER).assertDoesNotExist()

    rule.onNodeWithTag("macro_key_2").performTextReplacement(Macros.FIRST[0].letter)
    find(SAME_LETTER).assertExists()

    rule.onNodeWithTag("macro_key_0").performTextClearance()
    rule.onNodeWithTag("macro_key_2").performTextClearance()
    find(SAME_LETTER).assertDoesNotExist()
  }

  @Test
  fun `macros that Code Red has erased do not come back`() {
    runBlocking { Macros(app).save(List(3) { Macro("h", "my address $it") }) }
    openWithMacros()

    runBlocking { Vault(app).eraseAll() }

    waitUntil { rule.onAllNodes(hasText("my address", substring = true)).fetchSemanticsNodes().isEmpty() }
    rule.onNodeWithTag("macro_text_0").assertTextContains(Macros.FIRST[0].text)
    assertNull("nothing may be saved again", runBlocking { Macros(app).saved.first() })
  }

  @Test
  fun `a macro that was typed just before the page closes is saved`() {
    openWithMacros()
    val type = rule.onNodeWithTag("macro_text_0").fetchSemanticsNode().config[SemanticsActions.SetText].action!!

    rule.runOnUiThread {
      type(AnnotatedString("12 Home"))
      type(AnnotatedString("12 Home Street"))
      isOpen = false
    }

    waitUntil { macros().first().text == "12 Home Street" }
  }

  // --- AI CORE and voice ---

  // --- Logins ---

  @Test
  fun `the page says whose logins show up above the keys`() {
    open()
    find("NO PASSWORD MANAGER CHOSEN").assertExists()
    find("USE PROTON PASS").assertDoesNotExist()
  }

  @Test
  fun `Proton Pass can be chosen where it is installed`() {
    val app = ComponentName(PasswordManager.PROTON_PASS, "Main")
    shadowOf(this.app.packageManager).run {
      addActivityIfNotPresent(app)
      addIntentFilterForActivity(app, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }
    open()

    find("USE PROTON PASS").performClick()

    val window = shadowOf(this.app).nextStartedActivity
    assertEquals(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, window.action)
    assertEquals("package:proton.android.pass", window.dataString)
  }

  @Test
  @Config(sdk = [29])
  fun `an older phone is told that it can't show logins above the keys`() {
    open()
    find("NEEDS ANDROID 11").assertExists()
  }

  @Test
  fun `the microphone can be allowed before it is needed`() {
    shadowOf(app).denyPermissions(RECORD_AUDIO)
    open()

    find("ALLOW MICROPHONE").performClick()
    assertEquals(MicrophoneActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)

    shadowOf(app).grantPermissions(RECORD_AUDIO)
    leaveAndComeBack()
    find("ALLOW MICROPHONE").assertDoesNotExist()
    find("ALLOWED").assertExists()
  }

  @Test
  fun `offline mode can be switched here too`() {
    val offlineMode = SavedSwitch.offlineMode(app)
    offlineMode.isOn = true
    open()

    find("Offline mode").assertIsOn()
    find("Offline mode").performClick()

    find("Offline mode").assertIsOff()
    assertFalse(offlineMode.isOn)
  }

  @Test
  fun `who comes from AI CORE finds the key and offline mode on top`() {
    keyboardIs(InUse)
    open(isForAi = true)

    val order = listOf("Google Gemini", "Offline mode", "THEME AND SIZE").sortedBy { top(it) }

    assertEquals(listOf("Google Gemini", "Offline mode", "THEME AND SIZE"), order)
  }

  @Test
  fun `who comes for the settings finds the looks on top`() {
    keyboardIs(InUse)
    open()

    assertTrue(top("THEME AND SIZE") < top("Google Gemini"))
  }

  // --- Back to normal ---

  @Test
  fun `a reset brings back the looks and the switches, and nothing else is lost`() {
    settings.change { KeyboardSettings(KeyboardTheme.CyberNeon, LetterColor.Pink, 50, 400, tallIn = emptySet(), autoCorrect = true, haptics = Haptics.SilentStealth, bottomOffsetDp = 40, font = KeyFont.EasyToRead) }
    val mine = listOf(Macro("a", "one"), Macro("b", "two"), Macro("c", "three"))
    runBlocking {
      Macros(app).save(mine)
      Clips(app).add("my address")
    }
    open()

    find("RESET KEYBOARD").performClick()

    assertEquals(KeyboardSettings(), settings.now)
    assertEquals(mine, macros())
    assertEquals(listOf("my address"), runBlocking { Clips(app).all.first() })
  }

  private var isOpen by mutableStateOf(true)

  private fun open(isForAi: Boolean = false) {
    val viewModel = CompanionViewModel(app)
    rule.setContent { MyApplicationTheme { if (isOpen) KeyboardPage(viewModel, isForAi, onClose = {}) } }
  }

  private fun openWithMacros() {
    open()
    waitUntil { rule.onAllNodes(hasText(macros()[2].text)).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun macros() = runBlocking { Macros(app).all.first() }

  private fun top(text: String) = find(text).fetchSemanticsNode().boundsInRoot.top

  private fun find(name: String, substring: Boolean = false): SemanticsNodeInteraction =
    rule.onNode(hasText(name, substring) or hasContentDescription(name, substring))

  /** What the user does in Android's own windows. */
  private fun keyboardIs(state: KeyboardSetup.State) {
    val ninjaSeek = InputMethodInfo(app.packageName, NinjaSeekService::class.java.name, "Ninja Seek", null)
    val other = InputMethodInfo("com.android.inputmethod.latin", "com.android.inputmethod.latin.LatinIME", "Other", null)
    shadowOf(app.getSystemService(InputMethodManager::class.java))
      .setEnabledInputMethodInfoList(if (state == Off) listOf(other) else listOf(other, ninjaSeek))
    val resolver = app.contentResolver
    Settings.Secure.putString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD, (if (state == InUse) ninjaSeek else other).id)
    for (setting in listOf(Settings.Secure.ENABLED_INPUT_METHODS, Settings.Secure.DEFAULT_INPUT_METHOD)) {
      resolver.notifyChange(Settings.Secure.getUriFor(setting), null)
    }
    shadowOf(Looper.getMainLooper()).idle()
    rule.waitForIdle()
  }

  private fun leaveAndComeBack() {
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    rule.waitForIdle()
  }

  private fun waitUntil(isDone: () -> Boolean) =
    rule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      isDone()
    }

  private companion object {
    const val TRY_BOX = "keyboard_try_box"
    const val UNREADABLE = "Nobody could read this color on this theme, so the letters keep the theme's own."
    const val NO_SPELL_CHECKER = "This phone's spell checker is switched off"
    const val SAME_LETTER = "Two macros hang on the same letter. Only the first one works."
  }
}
