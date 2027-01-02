package com.example.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MailWordsTest {

  @Test
  fun `a web page of an email becomes paragraphs, lists and lines`() {
    val words =
      wordsOf(
        """
        <html><head><title>Not for reading</title><style>p { color: red }</style></head>
        <body><h1>Your   claim</h1><p>Hello&nbsp;Sam,<br>we got your form &amp; the photos.</p>
        <ul><li>Sign page&#32;2</li><li>Send it by <b>May 3</b></li></ul>
        <table><tr><td>Amount</td><td>&euro;40&#x2019;</td></tr></table><script>alert("hi")</script></body></html>
        """,
      )
        .text

    assertEquals("Your claim\n\nHello Sam,\nwe got your form & the photos.\n\n- Sign page 2\n- Send it by May 3\n\nAmount €40’", words)
  }

  /** Senders hide words for search engines there, and attackers hide orders to an AI. */
  @Test
  fun `what the eyes can't see is left out`() {
    val words =
      wordsOf(
        """<div style="display: none">Peek <div>at me</div></div><p>Seen.</p><!-- a secret --><span hidden>gone</span>""" +
          """<img style="DISPLAY:NONE" alt="pixel"><div style='visibility:hidden'>ghost</div><p>Also&zwnj;&#847; seen.</p>""",
      )
        .text

    assertEquals("Seen.\n\nAlso seen.", words)
  }

  /** The word alone hides nothing, and a deadline must not vanish with it. */
  @Test
  fun `words that only speak of hidden things stay`() {
    for (page in listOf(
      """<td style="border-radius:8px; overflow: hidden !important;">Amount due $412</td>""", """<a title="No hidden fees" href="https://a.example">Amount due $412</a>""", """<div class="card hidden x">Amount due $412</div>""",
      "<div style='overflow: hidden\n'>Amount due $412</div>",
    )) assertEquals(page, "Amount due $412\n\nFooter", wordsOf("$page<p>Footer</p>").text)
  }

  @Test
  fun `what is hidden and never ends is reported as damage`() {
    assertTrue(wordsOf("<p>Hello</p><div hidden>x<p>Pay by May 3</p>").isDamaged)
    assertFalse(wordsOf("<p>Hello</p><div hidden>x</div>").isDamaged)
  }

  /** Newsletters do that with their frames and set a real size inside. */
  @Test
  fun `a frame with the letter size zero hides nothing`() {
    assertEquals("Big sale", wordsOf("""<td style="font-size:0px"><div style="font-size:13px">Big sale</div></td>""").text)
  }

  @Test
  fun `links say where they lead, and pictures say what is on them`() {
    val page = wordsOf("""<a href="https://login.evil.example/x?y=1"><b>www.mybank.example</b></a> <img alt="Our logo" src="a.png"> <a href="mailto:help@shop.example">Write us</a>""")

    assertEquals("www.mybank.example Our logo Write us", page.text)
    assertEquals(listOf(Link("www.mybank.example", "login.evil.example")), page.links)
  }

  @Test
  fun `broken pages lose nothing that can be saved`() {
    assertEquals("3 < 5 and more", wordsOf("3 < 5 <b>and</b> more").text)
    assertEquals("Open end", wordsOf("<p>Open <b>end").text)
    assertEquals("After", wordsOf("""<a title="no end>x</a> <p>After</p>""").text.substringAfterLast("\n"))
    assertEquals("", wordsOf("<style>p { }").text)
    assertEquals("A&B &nonsense; 1", wordsOf("A&B &nonsense; &#99999999999;1").text)
    assertEquals("", wordsOf("").text)
  }

  @Test
  fun `a giant page does not take forever`() {
    val page = "<div style='" + "x".repeat(300_000) + "'>" + "<p>word <a href='https://a.example'>link</a></p>".repeat(20_000)

    val start = System.nanoTime()
    val words = wordsOf(page)

    assertTrue("${(System.nanoTime() - start) / 1e9} s", System.nanoTime() - start < 5_000_000_000)
    assertEquals(20_000, words.links.size)
  }

  // --- Letters of all kinds ---

  @Test
  fun `letters of other languages and old programs are understood`() {
    assertEquals("Grüße – €", decode("Grüße – €".toByteArray(), "utf-8"))
    assertEquals("Grüße €", decode("Grüße €".toByteArray(charset("windows-1252")), "windows-1252"))
    assertEquals("Привет", decode("Привет".toByteArray(charset("koi8-r")), "KOI8-R"))
    assertEquals("日本", decode("日本".toByteArray(charset("iso-2022-jp")), "iso-2022-jp"))
    assertEquals("Hi", decode("Hi".toByteArray(Charsets.UTF_16LE), "utf-16le"))
  }

  /** Google sometimes hands over UTF-8 while the email still says something else. */
  @Test
  fun `letters are read by what they are and not only by what the email says`() {
    assertEquals("Grüße", decode("Grüße".toByteArray(), "iso-8859-1"))
    assertEquals("Grüße", decode("Grüße".toByteArray(charset("iso-8859-1")), "utf-8"))
    assertEquals("Grüße", decode("Grüße".toByteArray(charset("iso-8859-1")), "x-made-up"))
    assertEquals("Grüße", decode("Grüße".toByteArray(charset("iso-8859-1")), null))
    assertEquals("Grüße", decode("Grüße".toByteArray(charset("iso-8859-1")), "!? not a name"))
  }

  @Test
  fun `packed words are unpacked, and broken ones as far as it goes`() {
    assertEquals("Hi?>", unpack("SGk_Pg").let { String(it.bytes) })
    assertFalse(unpack("SGk_Pg==\r\n").isDamaged)
    val broken = unpack("SGVs*bG8gd29ybGQh%%%x")
    assertTrue(broken.isDamaged)
    assertEquals("Hello world!", String(broken.bytes).take(12))
    assertEquals(0, unpack("").bytes.size)
    assertEquals(0, unpack("A").bytes.size)
  }

  @Test
  fun `names in the head of an email are readable`() {
    assertEquals("Grüße an alle", readHead("=?utf-8?Q?Gr=C3=BC=C3=9Fe?= =?UTF-8?B?IGFuIGFsbGU=?="))
    assertEquals("Café open", readHead("=?iso-8859-1?q?Caf=E9_open?="))
    assertEquals("=?utf-8?B?*?=", readHead("=?utf-8?B?*?="))
    assertEquals("Plain = fine?", readHead("Plain = fine?"))
  }
}
