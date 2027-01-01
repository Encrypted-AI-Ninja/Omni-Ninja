package com.example.avatar

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.FilePicker
import com.example.ui.ClipsCard
import com.example.ui.theme.MyApplicationTheme
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ActionClipsTest {
  @get:Rule val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val clips = ActionClips(context)

  private fun file(name: String, input: InputStream = ByteArrayInputStream(ByteArray(1_000) { 7 })) = Uri.parse("content://flow/$name").also { shadowOf(context.contentResolver).registerInputStream(it, input) }

  @Test
  fun `a clip is copied, and stays when the original is gone`() = runBlocking {
    assertNull(clips.add(file("Backflip.mp4"), now = 1))
    assertNull(clips.add(file("smoke.webp"), now = 2))

    assertEquals(listOf("Backflip", "smoke"), clips.all().map { it.name })
    assertEquals(listOf(true, false), clips.all().map { it.isFilm })
    assertEquals(1_000L, clips.all().first().file.length())
    clips.remove(clips.all().first())
    assertEquals(listOf("smoke"), clips.all().map { it.name })
  }

  @Test
  fun `a name can't lead out of the folder`() = runBlocking {
    assertNull(clips.add(file("..%2F..%2Fdatabases%2Fevil.mp4"), now = 1))

    assertTrue(clips.all().single().file.canonicalPath.startsWith(File(context.filesDir, "ninja_clips").canonicalPath))
  }

  @Test
  fun `what is no clip, what is broken and what is empty is refused, and leaves nothing behind`() = runBlocking {
    assertEquals(ActionClips.WRONG_KIND, clips.add(file("letter.pdf")))
    assertNotNull(clips.add(file("empty.mp4", ByteArrayInputStream(ByteArray(0)))))
    val broken =
      object : InputStream() {
        override fun read(): Int = throw IOException("gone")
      }
    assertNotNull(clips.add(file("broken.mp4", broken)))

    assertEquals(0, clips.all().size)
  }

  @Test
  fun `a clip that is too large is refused`() = runBlocking {
    val endless =
      object : InputStream() {
        override fun read() = 1

        override fun read(into: ByteArray, from: Int, count: Int) = count
      }
    assertEquals(ActionClips.TOO_BIG, clips.add(file("film.mp4", endless)))
    assertFalse(File(context.filesDir, "ninja_clip_draft").exists())
  }

  @Test
  @Config(sdk = [30])
  fun `an older phone takes moving pictures, and says why it takes no films`() = runBlocking {
    assertEquals(ActionClips.TOO_OLD, clips.add(file("film.mp4")))
    assertNull(clips.add(file("smoke.gif")))
    assertEquals(1, clips.all().size)
  }

  @Test
  fun `in the Dojo one can add a clip and take it away again with two taps`() {
    rule.setContent { MyApplicationTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides FilePicker(file("Backflip.mp4"))) { ClipsCard() } } }
    rule.onNodeWithTag("clip_add").performClick()
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Backflip")).fetchSemanticsNodes().isNotEmpty() }

    rule.onNodeWithTag("clip_remove").performClick()
    rule.onNodeWithTag("clip_remove").assertTextContains("REALLY?")
    assertEquals(1, clips.all().size)
    rule.onNodeWithTag("clip_remove").performClick()
    rule.waitUntil(5_000) { clips.all().isEmpty() }
  }

  @Test
  fun `a wrong file says what fits`() {
    rule.setContent { MyApplicationTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides FilePicker(file("letter.pdf"))) { ClipsCard() } } }
    rule.onNodeWithTag("clip_add").performClick()

    rule.waitUntil(5_000) { rule.onAllNodes(hasText("no clip I can play", substring = true)).fetchSemanticsNodes().isNotEmpty() }
  }
}
