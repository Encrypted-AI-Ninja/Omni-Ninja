package com.example.paper

import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Only what does not need Android's own PDF writer. That one is tested on the phone: see OnPhoneTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperTest {
  @Test
  fun `no line is cut in two, and none gets lost`() {
    val bottoms = List(100) { (it + 1) * 15 }
    val pages = PdfMaker.pages(bottoms, 684)

    assertEquals((0..99).toList(), pages.flatten())
    for (page in pages) assertTrue(bottoms[page.last] - (bottoms.getOrNull(page.first - 1) ?: 0) <= 684)
    assertEquals(3, pages.size)
  }

  @Test
  fun `a line that is higher than a page gets one of its own`() {
    assertEquals(listOf(0..0, 1..1, 2..2), PdfMaker.pages(listOf(10, 900, 910), 684))
    assertEquals(emptyList<IntRange>(), PdfMaker.pages(emptyList(), 684))
  }

  @Test
  fun `the date stands in front of the name, and nothing in it confuses a folder`() {
    val day = GregorianCalendar(2027, 0, 31, 14, 5).time

    assertEquals("2027-01-31_1405_Claim letter no. 2.pdf", PdfMaker.nameOf("Claim/letter: no. 2?", day))
    assertEquals("2027-01-31_1405_Document.pdf", PdfMaker.nameOf(" /// ", day))
    assertEquals("2027-01-31_1405_${"x".repeat(60)}.pdf", PdfMaker.nameOf("x".repeat(200), day))
  }

  // --- What other apps share ---

  private fun share(text: String?, subject: String? = null) = Sheet.of(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject))

  @Test
  fun `the address of a page is a page, and a text with an address in it is a text`() {
    assertEquals(Sheet.Page("example.com", "https://example.com/claims"), share("https://example.com/claims"))
    assertEquals(Sheet.Page("My claims", "https://example.com/claims"), share("My claims https://example.com/claims"))
    assertEquals(Sheet.Page("From the browser", "https://example.com"), share("https://example.com", "From the browser"))

    val mail = "Hi,\nplease look at https://example.com/form\nand send it back."
    assertEquals(Sheet.Words("Hi,", mail), share(mail))
  }

  @Test
  fun `nothing in it is nothing`() {
    assertNull(share(null))
    assertNull(share("  \n "))
    assertNull(Sheet.of(Intent(Intent.ACTION_SEND_MULTIPLE)))
  }

  @Test
  fun `a page's address is only ever one of the web`() {
    val sheet = share("file:///data/data/com.example/files/vault")

    assertTrue("$sheet", sheet is Sheet.Words)
    assertTrue(share("javascript:alert(1)") is Sheet.Words)
  }

  @Test
  fun `another app can't have the app's own files put on paper`() {
    fun pictures(vararg addresses: String) =
      Sheet.of(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(addresses.map(Uri::parse))), without = BuildConfig.APPLICATION_ID)
    val real = "content://media/external/images/media/12"

    assertEquals(Sheet.Pictures("Pictures", listOf(Uri.parse(real))), pictures("file:///data/data/com.example/files/vault", real))
    assertNull(pictures("file:///data/data/com.example/files/vault"))
    assertNull(pictures("content://${BuildConfig.APPLICATION_ID}.debugdrop/drop/1_settings.txt"))
  }
}
