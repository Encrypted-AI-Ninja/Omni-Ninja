package com.example

import com.example.data.Scrubber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** All numbers, names and keys in here are made up. */
class ScrubberTest {

  /** What the AI would get to see. */
  private fun hide(text: String) = Scrubber().hide(text)

  @Test
  fun `social security numbers are hidden, with dashes, with spaces and without`() {
    assertEquals("SSN: [SSN-1].", hide("SSN: 123-45-6789."))
    assertEquals("my social is [SSN-1] ok", hide("my social is 123 45 6789 ok"))
    assertEquals("[SSN-1]", hide("123456789"))
  }

  @Test
  fun `numbers of claims, policies and cases are hidden, and the word before them stays`() {
    assertEquals("Claim number: [CLAIM-1]", hide("Claim number: WA-2024-00981"))
    assertEquals("about claim #[CLAIM-1] and policy [CLAIM-2]", hide("about claim #00918273 and policy AB1234567"))
    assertEquals("Case No. [CLAIM-1]", hide("Case No. 24-CV-0077"))
    assertEquals("member ID [CLAIM-1]", hide("member ID W12345678"))
  }

  @Test
  fun `addresses are hidden, in letters and when spoken`() {
    assertEquals("I live at [ADDRESS-1].", hide("I live at 1420 NE Maple Grove Avenue, Apt 4B, Springfield, OR 97000."))
    assertEquals("send it to [ADDRESS-1] please", hide("send it to 77 old mill road please"))
    assertEquals("[ADDRESS-1]", hide("PO Box 4411"))
    assertEquals("[ADDRESS-1]\n[ADDRESS-2]", hide("12 Elm St.\nSpringfield, WA 98000-1234"))
    assertEquals("write to [EMAIL-1]", hide("write to ninja.test+claims@example.com"))
  }

  @Test
  fun `keys and tokens are hidden`() {
    for (key in listOf("pst_AbC123dEf456", "sk-ant-api03-AbC_123-xYz", "AQ.Ab8RN6IxYz_12", "AIzaSyAbC-123_xyz4567", "ghp_AbC123dEf456ghI789")) {
      assertEquals("the key [KEY-1] works", hide("the key $key works"))
    }
  }

  @Test
  fun `everyday sentences stay as they are`() {
    for (text in
      listOf(
        "I slept 5 hours and took 2 pills at 10:30.",
        "We walked 3 blocks down the way to the store.",
        "In case you need 10 more minutes, call me.",
        "My claim was denied in 2024 after 90 days.",
        "Call 555-0100 or 1 (800) 555-0199.",
        "The policy says 30 days. I paid $1,250.00 on 03/14/2025.",
        "The ride takes 20 minutes, the drive is nice.",
        "pst, are you awake?",
      )) {
      assertEquals(text, hide(text))
      assertFalse(text, Scrubber.isSensitive(text))
    }
  }

  @Test
  fun `the same detail gets the same name, and the answer gets the real one back`() {
    val scrubber = Scrubber()

    val sent = scrubber.hide("Claim WA-2024-00981 for 123-45-6789. Again: claim WA-2024-00981.")

    assertEquals("Claim [CLAIM-1] for [SSN-1]. Again: claim [CLAIM-1].", sent)
    assertEquals(
      "Dear team, claim WA-2024-00981 (123-45-6789) is still open.",
      scrubber.restore("Dear team, claim [CLAIM-1] ([SSN-1]) is still open."),
    )
  }

  /** An AI does not always copy the brackets and the capitals. */
  @Test
  fun `a name that the AI changed a little still gets the real detail back`() {
    val scrubber = Scrubber()
    scrubber.hide("claim WA-2024-00981")

    assertEquals("Claim WA-2024-00981, **WA-2024-00981**", scrubber.restore("Claim [claim-1], **CLAIM-1**"))
    assertEquals("[CLAIM-7] is not ours", scrubber.restore("[CLAIM-7] is not ours"))
  }

  @Test
  fun `a text that already talks about a placeholder does not get mixed up`() {
    val scrubber = Scrubber()

    val sent = scrubber.hide("What does [SSN-1] mean? Mine is 123-45-6789.")

    assertEquals("What does [SSN-1] mean? Mine is [SSN-2].", sent)
    assertEquals("[SSN-1] is a placeholder for 123-45-6789", scrubber.restore("[SSN-1] is a placeholder for [SSN-2]"))
  }

  @Test
  fun `it knows a sensitive text when it sees one`() {
    assertTrue(Scrubber.isSensitive("123-45-6789"))
    assertTrue(Scrubber.isSensitive("sk-ant-api03-AbC_123-xYz"))
    assertFalse(Scrubber.isSensitive("good morning"))
  }
}
