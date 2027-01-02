package com.example.read

import android.content.Intent
import android.text.SpannableString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PickedTest {
  @Test
  fun `highlighted text comes along, also with its colors`() {
    val picked = Picked.of(highlighted(SpannableString("  Dear customer.\n")), isAwaited = true)

    assertEquals("Dear customer.", picked.words)
    assertTrue(picked.mayReplace)
    assertEquals("the spaces around it belong to the app's text", "  Hi.\n", picked.inPlace("Hi."))
  }

  @Test
  fun `only a text that the app lets go of can be replaced`() {
    assertFalse("read only", Picked.of(highlighted("Words").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true), isAwaited = true).mayReplace)
    assertFalse("nobody waits for the result", Picked.of(highlighted("Words"), isAwaited = false).mayReplace)
    assertFalse("shared", Picked.of(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Words"), isAwaited = true).mayReplace)
    assertFalse("empty", Picked.of(highlighted(" "), isAwaited = true).mayReplace)
    // Android hands over no more than this, so the end of the text may be missing. It would be gone after REPLACE.
    assertFalse("cut off", Picked.of(highlighted("a".repeat(100_000)), isAwaited = true).mayReplace)
    assertTrue(Picked.of(highlighted("a".repeat(100_000)), isAwaited = true).isCutOff)
    assertTrue(Picked.of(highlighted("a".repeat(99_999)), isAwaited = true).mayReplace)
  }

  @Test
  fun `a browser that shares only the address of a page is found out`() {
    fun share(words: String) = Picked.of(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, words), isAwaited = false)

    assertTrue(share("https://example.com/letter?id=1").isOnlyAddress)
    assertTrue(share("How to appeal a denial https://example.com/letter").isOnlyAddress)
    assertFalse(share("\"The words that I marked on the page.\"\nhttps://example.com/letter#:~:text=The").isOnlyAddress)
    assertFalse(share("Send it to https://example.com by June 3.").isOnlyAddress)
    assertFalse(share("Dear customer.").isOnlyAddress)
  }

  @Test
  fun `an app that sends nothing does no harm`() {
    for (intent in listOf(Intent(), Intent(Intent.ACTION_PROCESS_TEXT), Intent(Intent.ACTION_SEND), Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, 7))) {
      assertEquals("", Picked.of(intent, isAwaited = true).words)
    }
  }

  private fun highlighted(words: CharSequence) = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, words)
}
