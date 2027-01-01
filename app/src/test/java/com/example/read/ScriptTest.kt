package com.example.read

import com.example.voice.Line
import com.example.voice.Talker.Cypher
import com.example.voice.Talker.Sugartaint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptTest {
  private val script = listOf(Line(Cypher, "Morning. What is in the letter?"), Line(Sugartaint, "They want a form by June 3."), Line(Cypher, "Then we send it on June 2."))

  @Test
  fun `a reply in the agreed form becomes a conversation`() {
    assertEquals(script, Script.read("CYPHER: Morning. What is in the letter?\nSUGARTAINT: They want a form by June 3.\nCYPHER: Then we send it on June 2."))
  }

  @Test
  fun `the usual ways in which AIs stray from the form do no harm`() {
    val replies =
      mapOf(
        "Markdown" to "**CYPHER:** Morning. What is in the letter?\n\n**SUGARTAINT:** They want a form by June 3.\n\n**CYPHER:** Then we send it on June 2.",
        "stars around the name only" to "**Cypher**: Morning. What is in the letter?\n**Sugartaint**: They want a form by June 3.\n**Cypher**: Then we send it on June 2.",
        "a title, a greeting and a fence" to "Here is your podcast!\n\n```\n# The Letter\nCypher: Morning. What is in the letter?\nSugartaint: They want a form by June 3.\nCypher: Then we send it on June 2.\n```",
        "a list" to "1. CYPHER: Morning. What is in the letter?\n2. SUGARTAINT: They want a form by June 3.\n3. CYPHER: Then we send it on June 2.",
        "dashes" to "- CYPHER: Morning. What is in the letter?\n- SUGARTAINT: They want a form by June 3.\n- CYPHER: Then we send it on June 2.",
        "stage directions" to "[intro music]\nCYPHER (smiling): Morning. What is in the letter?\nSUGARTAINT: [sighs] They want a form by June 3. *laughs*\nCYPHER: Then we send it on June 2. (Music fades)",
        "everything on one line" to "CYPHER: Morning. What is in the letter? SUGARTAINT: They want a form by June 3. CYPHER: Then we send it on June 2.",
        "broken lines" to "CYPHER:\nMorning.\nWhat is in the letter?\n\nSUGARTAINT: They want a form\nby June 3.\nCYPHER: Then we send it on June 2.",
        "brackets and wide colons" to "[CYPHER]： Morning. What is in the letter?\r\n[SUGARTAINT]： They want a form by June 3.\r\n[CYPHER]： Then we send it on June 2.",
        "an empty line of somebody" to "CYPHER: Morning. What is in the letter?\nSUGARTAINT:\nSUGARTAINT: They want a form by June 3.\nCYPHER: (pauses)\nCYPHER: Then we send it on June 2.",
      )

    for ((what, reply) in replies) assertEquals(what, script, Script.read(reply))
  }

  @Test
  fun `what is written in brackets for the listener stays`() {
    val lines = Script.read("CYPHER: It costs 40 dollars (about 10 percent).\nSUGARTAINT: My snake_case friend, that is 2 * 20.")!!

    assertEquals("It costs 40 dollars (about 10 percent).", lines[0].words)
    assertEquals("My snake_case friend, that is 2 * 20.", lines[1].words)
  }

  @Test
  fun `a reply without a conversation in it is none`() {
    for (reply in listOf("", "The letter wants a form by June 3.", "CYPHER: I am alone here.", "CYPHER: One.\nCYPHER: Two.", "HOST A: Hello.\nHOST B: Hello.", "Ask Cypher or Sugartaint: both know.")) {
      assertNull(reply, Script.read(reply))
    }
    val essay = "The letter is about your claim, and there is a lot to say about it. ".repeat(10)
    assertNull("most of it would be lost", Script.read("$essay\nCYPHER: So.\nSUGARTAINT: So."))
  }

  @Test
  fun `the words can be copied with the names in front`() {
    assertEquals("Cypher: Morning. What is in the letter?\nSugartaint: They want a form by June 3.\nCypher: Then we send it on June 2.", Script.write(script))
    assertEquals(script, Script.read(Script.write(script)))
  }

  @Test
  fun `a very long reply is read at once`() {
    val reply = (1..3_000).joinToString("\n") { if (it % 2 == 0) "SUGARTAINT: And that was line $it, with (a remark) and [a note] in it." else "**CYPHER:** Line $it, with more * stars ** than it needs." }
    val start = System.nanoTime()

    assertEquals(3_000, Script.read(reply)!!.size)

    assertTrue("took too long", System.nanoTime() - start < 3_000_000_000)
  }
}
