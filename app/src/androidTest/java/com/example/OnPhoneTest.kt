package com.example

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.example.avatar.NinjaArt
import com.example.avatar.NinjaFrame
import com.example.avatar.NinjaStyle
import com.example.avatar.Shot
import com.example.data.Vault
import com.example.data.VaultFiles
import com.example.paper.PdfMaker
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What only a real Android can show: its key store, its graphics, its keyboards and its menus. */
@RunWith(AndroidJUnit4::class)
class OnPhoneTest {
  @get:Rule val popups = SystemPopups()

  private val app: Context = ApplicationProvider.getApplicationContext()
  private val phone: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

  @Test
  fun theAppIsCalledOmniNinja() {
    assertEquals("Omni Ninja", app.applicationInfo.loadLabel(app.packageManager).toString())
    // Not with a scenario: that one waits until nothing moves any more, and the ninja never stands still.
    app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    popups.waitUntil("the header says OMNI NINJA", 180) { phone.hasObject(By.textContains("OMNI NINJA")) }
  }

  @Test
  fun theVaultEncryptsWithTheKeyStoreOfThisPhone() = runBlocking {
    val vault = Vault(app)
    val secret = "not-a-real-key-${System.nanoTime()}"
    try {
      assertTrue(vault.write(NAME, secret))

      assertEquals(secret, Vault(app).read(NAME))
      assertTrue("the key is in the phone's key store", vault.protection() != null)
      val leaks = File(app.applicationInfo.dataDir).walk().filter { it.isFile && it.length() < 20_000_000 }.filter { secret in it.readBytes().toString(Charsets.ISO_8859_1) }.toList()
      assertEquals("nobody finds it on the disk", emptyList<File>(), leaks)
    } finally {
      vault.remove(NAME)
    }
  }

  @Test
  fun aLargeFileInTheVaultIsUnreadableOnTheDisk() {
    val files = VaultFiles(app)
    val key = files.newKey()
    val sound = ByteArray(300_000) { (it % 7).toByte() }
    try {
      files.Writer("on_phone_test", key).use { it.write(sound) }

      val back = ByteArrayOutputStream().also { out -> files.read("on_phone_test", key, out::write) }.toByteArray()
      assertArrayEquals(sound, back)
      val raw = File(app.filesDir, "vault_files/on_phone_test").readBytes()
      assertFalse(String(sound, 0, 200, Charsets.ISO_8859_1) in String(raw, Charsets.ISO_8859_1))
    } finally {
      files.delete("on_phone_test")
    }
  }

  @Test
  fun sixPagesOfWordsBecomeAPdf() {
    val out = ByteArrayOutputStream()
    PdfMaker.write((1..260).joinToString("\n") { "Line $it of a long letter" }, "Letter", out)
    val file = File(app.cacheDir, "on_phone.pdf").apply { writeBytes(out.toByteArray()) }

    PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
      assertTrue("${pdf.pageCount} pages", pdf.pageCount in 5..8)
      pdf.openPage(pdf.pageCount - 1).use { page ->
        val picture = Bitmap.createBitmap(612, 792, Bitmap.Config.ARGB_8888)
        page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        assertTrue("the last page has words on it", picture.count { Color.alpha(it) > 200 } > 200)
      }
    }
    file.delete()
  }

  @Test
  fun eachPictureGetsAPageOfItsOwn() {
    val out = ByteArrayOutputStream()
    assertEquals(3, PdfMaker.write(generateSequence { Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888) }.take(3), out))
    assertEquals("%PDF-", out.toByteArray().decodeToString(0, 5))
    assertEquals(0, PdfMaker.write(emptySequence(), ByteArrayOutputStream()))
  }

  /** Android keeps the pictures of all pages until the file is written. As they come from the camera, they would not fit into the memory. */
  @Test
  fun manyLargePhotosFitIntoOnePdf() {
    val photos = generateSequence { Bitmap.createBitmap(2_000, 1_500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) } }.take(25)
    val file = File(app.cacheDir, "many.pdf")
    assertEquals(25, file.outputStream().use { PdfMaker.write(photos, it) })

    PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(25, it.pageCount) }
    file.delete()
  }

  /** With Android's own graphics, which draw nets of a picture differently than the tests on the computer. */
  @Test
  fun bothNinjasAreDrawnOnARealScreen() {
    for (style in NinjaStyle.entries) {
      val art = runBlocking { NinjaArt.load(app, style, Shot.Bust) }
      ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
        lateinit var frame: NinjaFrame
        scenario.onActivity { activity ->
          frame = NinjaFrame(activity).apply { figure.art = art; setBackgroundColor(Color.WHITE) }
          activity.setContentView(FrameLayout(activity).apply { addView(frame, 400, 486) })
        }
        popups.waitUntil("$style has a place on the screen", 60) { frame.isLaidOut && frame.width == 400 }
        popups.waitUntil("$style is drawn", 60) {
          scenario.onActivity { frame.update(0.05f, null) }
          // His red scarf and his dark clothes.
          val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
          screen.count { Color.red(it) > 90 && Color.red(it) > Color.green(it) * 2 } > 800 && screen.count { Color.red(it) < 60 && Color.green(it) < 60 && Color.blue(it) < 70 } > 8_000
        }
      }
    }
  }

  private fun Bitmap.count(isSo: (Int) -> Boolean) = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.count(isSo)

  @Test
  fun omniNinjaIsInTheMenuForHighlightedText() {
    val offers = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"), 0)
    val own = offers.single { it.activityInfo.packageName == app.packageName }

    assertTrue(own.activityInfo.exported)
    assertTrue(own.loadLabel(app.packageManager).startsWith("Omni Ninja"))
  }

  @Test
  fun ninjaSeekTypesIntoAnotherField() {
    val own = ComponentName(app, "com.example.ime.NinjaSeekService").flattenToShortString()
    val before = phone.executeShellCommand("settings get secure default_input_method").trim()
    phone.executeShellCommand("ime enable $own")
    phone.executeShellCommand("ime set $own")
    try {
      ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
        lateinit var field: EditText
        scenario.onActivity { activity ->
          field = EditText(activity)
          activity.setContentView(field, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
          field.requestFocus()
          activity.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
        }
        val keys = By.pkg(app.packageName).text("q")
        // It lives in the same process as the field. Who keeps asking for it on a slow phone never lets it draw itself.
        var asked = 0L
        popups.waitUntil("the keyboard is there", 300) {
          if (SystemClock.uptimeMillis() - asked > 40_000) {
            asked = SystemClock.uptimeMillis()
            scenario.onActivity { field.requestFocus(); it.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0) }
          }
          phone.hasObject(keys)
        }
        phone.findObject(keys).click()

        val typed = AtomicReference("")
        popups.waitUntil("the letter is in the field", 60) {
          scenario.onActivity { typed.set(field.text.toString()) }
          typed.get().equals("q", ignoreCase = true)
        }
      }
    } finally {
      if (before.isNotEmpty() && before != "null") phone.executeShellCommand("ime set $before")
      phone.executeShellCommand("ime disable $own")
    }
  }

  /**
   * Android's picker belongs to another app, and on virtual phones it often hangs. So it is never opened here: whoever asks for it gets
   * a file at once. What is tested is this app's own way to it and back.
   */
  @Test
  fun aPickedFileComesBackWithoutAndroidsPicker() {
    val file = File(app.cacheDir, "picked.txt").apply { writeText("Claim 42 is due on Friday.") }
    val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    // Blocks every picker and answers in its place.
    val picker =
      object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent) = answer.takeIf { intent.action in PICKERS }
      }
    instrumentation.addMonitor(picker)
    try {
      ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
        val picked = AtomicReference<Uri?>()
        scenario.onActivity { activity ->
          (activity as ComponentActivity).activityResultRegistry
            .register("test", androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { picked.set(it) }
            .launch(arrayOf("text/plain"))
        }
        popups.waitUntil("the file came back", 30) { picked.get() != null }
        assertEquals("Claim 42 is due on Friday.", app.contentResolver.openInputStream(picked.get()!!)!!.use { it.readBytes().decodeToString() })
      }
    } finally {
      instrumentation.removeMonitor(picker)
      file.delete()
    }
  }

  private companion object {
    const val NAME = "on_phone_test"
    val PICKERS = setOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT, Intent.ACTION_PICK, "android.provider.action.PICK_IMAGES")
  }
}
