package com.example.ime

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.PersistableBundle
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.PhoneKeyStore
import com.example.data.GeminiKey
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.ui.CompanionViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class ClipsTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val composeTestRule = createComposeRule()

  private val phone by lazy { OpenKeyboard(composeTestRule) }
  private val clipboard by lazy { phone.context.getSystemService(ClipboardManager::class.java) }
  private val clips by lazy { Clips(phone.context) }

  private val saved: List<String>
    get() = runBlocking { clips.all.first() }

  @Test
  fun `a copied text can be typed again with one tap`() {
    phone.open(PLAIN)
    copy("42 Ninja Street")

    phone.tap("Clipboard", "42 Ninja Street")
    phone.tap("x")

    assertEquals("42 Ninja Streetx", phone.text)
  }

  @Test
  fun `the newest text is on top, and nothing is there twice`() {
    phone.open(PLAIN)

    copy("one", "two", "three", "one")

    assertEquals(listOf("one", "three", "two"), saved)
  }

  @Test
  fun `only the last twenty are kept`() {
    phone.open(PLAIN)

    copy(*Array(23) { "text $it" })

    assertEquals(List(20) { "text ${22 - it}" }, saved)
  }

  @Test
  fun `spaces, pictures and endless texts are not kept`() {
    phone.open(PLAIN)

    copy("real", "  \n", "x".repeat(50_000))
    composeTestRule.runOnIdle { clipboard.setPrimaryClip(ClipData.newRawUri("picture", Uri.parse("content://pictures/1"))) }
    settle()

    assertEquals(listOf("real"), saved)
  }

  @Test
  fun `nothing is kept from passwords and private tabs`() {
    phone.open(PASSWORD)
    copy("secret 1")
    phone.open(PLAIN, options = PRIVATE_TAB)
    copy("secret 2")

    assertEquals(emptyList<String>(), saved)
  }

  @Test
  fun `a text that its app marks as sensitive is not kept`() {
    phone.open(PLAIN)
    val clip = ClipData.newPlainText("", "from the password manager")
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }

    composeTestRule.runOnIdle { clipboard.setPrimaryClip(clip) }
    settle()

    assertEquals(emptyList<String>(), saved)
  }

  @Test
  fun `nothing is kept while the keyboard is hidden or the history is switched off`() {
    phone.open(PLAIN)
    phone.hold("1")
    copy("while hidden")
    phone.hold("2")
    phone.settings.change { it.copy(keepsClips = false) }
    copy("while off")

    assertEquals(emptyList<String>(), saved)
    phone.tap("Clipboard")
    phone.find(Clips.OFF).assertExists()
  }

  @Test
  fun `a locked phone shows no clips and no macros, and keeps nothing`() {
    runBlocking { clips.add("home address") }
    lock(true)
    phone.open(PLAIN)

    copy("while locked")
    phone.hold("e")
    phone.tap("Clipboard")

    phone.find("home address").assertDoesNotExist()
    phone.find(Clips.LOCKED).assertExists()
    assertEquals("e", phone.text)
    assertEquals(listOf("home address"), saved)

    lock(false)
    phone.open(PLAIN)
    phone.tap("Clipboard", "home address")
    assertEquals("home address", phone.text)
  }

  @Test
  fun `one text can be thrown away, and all of them with two taps`() {
    runBlocking { for (text in listOf("one", "two", "three")) clips.add(text) }
    phone.open(PLAIN)
    phone.tap("Clipboard")

    phone.tap("Delete two")
    settle()
    assertEquals(listOf("three", "one"), saved)

    phone.tap("CLEAR ALL")
    settle()
    assertEquals(2, saved.size)
    phone.tap("TAP AGAIN TO CLEAR")
    settle()
    assertEquals(emptyList<String>(), saved)
    phone.find(Clips.NOTHING_YET).assertExists()
  }

  @Test
  fun `the clipboard button also leads back to the keys, and so does the next field`() {
    phone.open(PLAIN)

    phone.tap("Clipboard")
    phone.find("q").assertDoesNotExist()
    phone.tap("Clipboard")
    phone.find("q").assertExists()

    phone.tap("Clipboard")
    phone.open(PLAIN)
    phone.find("q").assertExists()
  }

  @Test
  fun `the texts are saved in the vault only`() {
    phone.open(PLAIN)

    copy("42 Ninja Street")

    val file = phone.context.getSharedPreferences(Vault.FILE, Context.MODE_PRIVATE).all.toString()
    assertFalse(file, "Ninja" in file)
    assertEquals(listOf("42 Ninja Street"), saved)
  }

  @Test
  fun `a Gemini key that is saved in the app disappears from the history`() {
    phone.open(PLAIN)
    copy("before", FAKE_KEY)
    SavedSwitch.offlineMode(phone.context).isOn = true // So that nobody asks Google about the key.
    val app = CompanionViewModel(phone.context)

    app.saveGeminiKey(" $FAKE_KEY\n")
    composeTestRule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      runBlocking { GeminiKey(phone.context).isSaved.first() } && saved.size == 1
    }

    assertEquals(listOf("before"), saved)
  }

  private fun copy(vararg texts: String) {
    for (text in texts) {
      composeTestRule.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("", text)) }
      settle()
    }
  }

  /** Saving happens in the background. */
  private fun settle() {
    Thread.sleep(60)
    composeTestRule.waitForIdle()
  }

  private fun lock(isLocked: Boolean) =
    shadowOf(phone.context.getSystemService(KeyguardManager::class.java)).setIsDeviceLocked(isLocked)

  private companion object {
    const val PRIVATE_TAB = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    const val FAKE_KEY = "AIzaNotARealKey0123456789"
  }
}
