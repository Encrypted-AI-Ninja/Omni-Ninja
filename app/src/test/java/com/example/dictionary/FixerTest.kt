package com.example.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the dictionary does to a sentence before it is written down. */
class FixerTest {

  @Test
  fun `a trusted entry is put in, whole words only`() {
    val fixer = fixerOf(anywhere("cal vara", "Kalvara"), anywhere("sick", "Seek"))

    assertEquals("call Kalvara about my claim", fixer.fix("call cal vara about my claim").text)
    assertEquals("cal varas, and a sickness", fixer.fix("cal varas, and a sickness").text)
  }

  @Test
  fun `capitals and signs around it stay`() {
    val fixer = fixerOf(anywhere("sugar taint", "Sugartaint"), anywhere("spiral", "squirrel"))

    assertEquals("Squirrel! The (squirrel), and \"SQUIRREL\".", fixer.fix("Spiral! The (spiral), and \"SPIRAL\".").text)
    assertEquals("Ask Sugartaint, please.", fixer.fix("Ask sugar taint, please.").text)
    assertEquals("Sugartaint's answer? No, Sugartaint.", fixer.fix("Sugartaint's answer? No, sugar-taint.").text)
  }

  @Test
  fun `a phrase does not reach into the next sentence`() {
    assertEquals("We have sugar. Taint it not.", fixerOf(anywhere("sugar taint", "Sugartaint")).fix("We have sugar. Taint it not.").text)
  }

  @Test
  fun `one correction is not enough, and neither is an AI alone`() {
    fun result(entry: Entry) = fixerOf(entry.copy(isAnywhere = true)).fix("spiral").text

    assertEquals("spiral", result(Entry("spiral", "squirrel", byHand = 1)))
    assertEquals("squirrel", result(Entry("spiral", "squirrel", byHand = 2)))
    assertEquals("squirrel", result(Entry("spiral", "squirrel", byHand = 1, byAi = 1)))
    assertEquals("spiral", result(Entry("spiral", "squirrel", byAi = 2)))
    assertEquals("squirrel", result(Entry("spiral", "squirrel", byAi = 3)))
    assertEquals("squirrel", result(Entry("spiral", "squirrel", isTyped = true)))
  }

  @Test
  fun `taking it back counts against it`() {
    fun result(entry: Entry) = fixerOf(entry.copy(isAnywhere = true)).fix("spiral").text

    assertEquals("spiral", result(Entry("spiral", "squirrel", byHand = 2, undone = 1)))
    assertEquals("squirrel", result(Entry("spiral", "squirrel", byHand = 4, undone = 1)))
    assertEquals("the user typed it in, so once is forgiven", "squirrel", result(Entry("spiral", "squirrel", isTyped = true, undone = 1)))
    assertEquals("spiral", result(Entry("spiral", "squirrel", isTyped = true, undone = 2)))
  }

  @Test
  fun `a word that can be right is only replaced where its neighbours fit`() {
    val fixer = fixerOf(Entry("spiral", "squirrel", context = "mascot tree", byHand = 2))

    assertEquals("our mascots are a squirrel and a duck", fixer.fix("our mascots are a spiral and a duck").text)
    assertEquals("a spiral staircase", fixer.fix("a spiral staircase").text)
    assertEquals("too far away", "the tree is here and then there was this old spiral", fixer.fix("the tree is here and then there was this old spiral").text)
    assertEquals("the sentence before it counts, too", "and a squirrel", fixer.fix("and a spiral", before = "I saw a tree ").text)
  }

  @Test
  fun `a word all by itself goes by the kind of field`() {
    val fixer = fixerOf(Entry("spiral", "squirrel", context = "search", byHand = 2))

    assertEquals("squirrel", fixer.fix("spiral", kind = "search").text)
    assertEquals("spiral", fixer.fix("spiral", kind = "chat").text)
    assertEquals("spiral binding", fixer.fix("spiral binding", kind = "search").text)
  }

  @Test
  fun `the longer phrase wins, and then the one that fits`() {
    val fixer = fixerOf(
      anywhere("ninja", "Ninja"),
      anywhere("ninja sick", "Ninja Seek"),
      Entry("spiral", "scroll", context = "read", byHand = 2),
      Entry("spiral", "squirrel", isAnywhere = true, byHand = 9),
    )

    assertEquals("the Ninja Seek keyboard and a Ninja", fixer.fix("the ninja sick keyboard and a ninja").text)
    assertEquals("read the scroll", fixer.fix("read the spiral").text)
    assertEquals("feed the squirrel", fixer.fix("feed the spiral").text)
  }

  @Test
  fun `nothing is put in twice`() {
    val fixer = fixerOf(anywhere("sugar", "sugar taint"), anywhere("kalvara", "Kalvara"))

    assertEquals("ask sugar taint", fixer.fix("ask sugar").text)
    assertEquals("ask sugar taint", fixer.fix("ask sugar taint").text)
    assertEquals("Kalvara and Kalvara", fixer.fix("kalvara and Kalvara").text)
    assertEquals(1, fixer.fix("kalvara and Kalvara").fixes.size)
  }

  @Test
  fun `it says what it has changed and where`() {
    val fixed = fixerOf(anywhere("cal vara", "Kalvara"), anywhere("spiral", "squirrel")).fix("Cal vara and the spiral.")

    assertEquals("Kalvara and the squirrel.", fixed.text)
    assertEquals(listOf("Cal vara" to "Kalvara", "spiral" to "squirrel"), fixed.fixes.map { it.heard to fixed.text.substring(it.start, it.end) })
  }

  @Test
  fun `curly apostrophes and accents are no obstacle`() {
    val fixer = fixerOf(anywhere("don's bar", "Don's Barn"), anywhere("cafe ole", "café olé"))

    assertEquals("at Don's Barn with café olé", fixer.fix("at don’s bar with cafe ole").text)
  }

  // --- Noise ---

  @Test
  fun `only a sentence that is nothing but noise is noise`() {
    val fixer = Fixer(Book.FIRST)

    assertEquals(listOf("get on the ground"), fixer.noiseIn("Get on the ground!"))
    assertEquals(listOf("stop resisting", "get on the ground"), fixer.noiseIn("stop resisting get on the ground stop resisting"))
    assertNull(fixer.noiseIn("I said get on the ground"))
    assertNull(fixer.noiseIn("get on the ground floor"))
    assertNull(fixer.noiseIn("get on the"))
    assertNull(fixer.noiseIn(""))
  }

  @Test
  fun `a line that is switched off is written down`() {
    assertNull(Fixer(Book(noise = listOf(NoiseLine("stop resisting", isOn = false)))).noiseIn("stop resisting"))
  }

  private fun fixerOf(vararg entries: Entry) = Fixer(Book(entries.toList()))

  private fun anywhere(heard: String, meant: String) = Entry(heard, meant, isAnywhere = true, byHand = 2)
}
