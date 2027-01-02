package com.example.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is learned from the way in which the user corrects a dictated text. */
class LessonTest {
  private val lesson = Lesson()
  private var text = ""

  // --- Mishearings ---

  @Test
  fun `a word that was typed over is a lesson`() {
    dictate("the spiral stole my sandwich")

    assertEquals(listOf("spiral > squirrel"), correct("the squirrel stole my sandwich"))
  }

  @Test
  fun `a name can be one word, two words or more`() {
    dictate("ask cal vara about the claim and let sugar taint read it with the sci for voice")

    assertEquals(
      listOf("cal vara > Kalvara", "sugar taint > Sugartaint", "sci for > Cypher"),
      correct("ask Kalvara about the claim and let Sugartaint read it with the Cypher voice"),
    )
  }

  @Test
  fun `two wrong words side by side are two lessons`() {
    dictate("give the spiral bacon")
    assertEquals(listOf("spiral > squirrel", "bacon > beacon"), correct("give the squirrel beacon"))
  }

  @Test
  fun `the same wrong word twice in a text counts twice`() {
    dictate("the spiral saw the other spiral today")

    assertEquals(listOf("spiral > squirrel", "spiral > squirrel"), correct("the squirrel saw the other squirrel today"))
  }

  @Test
  fun `words that were typed right behind the correction do not get into it`() {
    dictate("I saw the spiral")

    assertEquals(listOf("spiral > squirrel"), correct("I saw the squirrel in the garden"))
  }

  @Test
  fun `only the words around it are kept for the context, the nearest first`() {
    dictate("our park mascot is a spiral with a green hat")

    val found = findings("our park mascot is a squirrel with a green hat").single() as Finding.Correction

    assertEquals(listOf("a", "with", "is", "a", "mascot", "green", "park", "hat", "our"), found.around)
    assertFalse(found.isStart)
  }

  @Test
  fun `a correction at the start of a sentence says so`() {
    dictate("Hello there. Spiral is here")
    assertTrue((findings("Hello there. Squirrel is here").single() as Finding.Correction).isStart)
  }

  // --- What is no lesson ---

  @Test
  fun `capitals, commas and full stops teach nothing`() {
    dictate("hello jim the barn is red")
    assertEquals(emptyList<String>(), correct("Hello, Jim! The barn is red."))
  }

  @Test
  fun `another word with another sound is a change of mind`() {
    dictate("it was a big dog and a good day")
    assertEquals(emptyList<String>(), correct("it was a large dog and a great day"))
  }

  @Test
  fun `another ending is grammar`() {
    dictate("he want two mascot and keep make hats")
    assertEquals(emptyList<String>(), correct("he wanted two mascots and keeps making hats"))
  }

  @Test
  fun `little words teach nothing`() {
    dictate("put it in there box by than")
    assertEquals(emptyList<String>(), correct("put it on their box by then"))
  }

  @Test
  fun `numbers are nobody's business`() {
    dictate("the claim is 4471 and the room is for tea")
    assertEquals(emptyList<String>(), correct("the claim is 4417 and the room is 40"))
  }

  @Test
  fun `new sentences and deleted ones teach nothing about words`() {
    dictate("the barn is red and the hay is dry")

    assertEquals(emptyList<String>(), correct("Good morning everybody. the barn is red and the hay is dry and that is good"))
    assertEquals(emptyList<String>(), correct("the barn is red"))
  }

  @Test
  fun `a text that was written anew teaches nothing`() {
    dictate("the spiral ate all of my corn and the barn is a mess")
    assertEquals(emptyList<String>(), correct("a squirrel eats your horn while this yarn was no mass"))
  }

  @Test
  fun `what was typed by hand is no lesson when it changes`() {
    text = "my spiral notebook"
    dictate(" is full")
    assertEquals(emptyList<String>(), correct("my squirrel notebook is full"))
  }

  // --- Over time ---

  @Test
  fun `looking twice gives the same answer, and half a word gives none that lasts`() {
    dictate("the spiral stole my sandwich")

    assertEquals(emptyList<String>(), correct("the stole my sandwich"))
    assertEquals(listOf("spiral > squirel"), correct("the squirel stole my sandwich"))
    assertEquals(listOf("spiral > squirrel"), correct("the squirrel stole my sandwich"))
    assertEquals(listOf("spiral > squirrel"), correct("the squirrel stole my sandwich"))
  }

  @Test
  fun `a sentence that comes later does not disturb the one before it`() {
    dictate("the spiral ran")
    text = "the squirrel ran home. "
    dictate("cal vara called")

    assertEquals(listOf("spiral > squirrel", "cal vara > Kalvara"), correct("the squirrel ran home. Kalvara called"))
  }

  @Test
  fun `a sentence can go into the middle of a text`() {
    text = "first line. last line."
    dictate("the spiral sat. ", at = 12)

    assertEquals("first line. the spiral sat. last line.", text)
    assertEquals(listOf("spiral > squirrel"), correct("first line. the squirrel sat. last line."))
  }

  @Test
  fun `a word that was marked and said once more is a lesson`() {
    dictate("the spiral stole my sandwich")
    dictate("squirrel", at = 4, removed = 6)

    assertEquals("the squirrel stole my sandwich", text)
    assertEquals(listOf("spiral > squirrel"), correct(text))
  }

  @Test
  fun `a word that was deleted and said once more is a lesson`() {
    dictate("the spiral stole my sandwich")
    text = "the  stole my sandwich"
    dictate("squirrel", at = 4)

    assertEquals(listOf("spiral > squirrel"), correct(text))
  }

  @Test
  fun `a new sentence in the place of an old one is no lesson about the old one`() {
    dictate("the spiral stole my sandwich")
    dictate("we need a new fence and cal vara has to pay", at = 0, removed = text.length)

    assertEquals(listOf("cal vara > Kalvara"), correct("we need a new fence and Kalvara has to pay"))
  }

  @Test
  fun `forgetting leaves nothing to learn from`() {
    dictate("the spiral ran")
    lesson.forget()

    assertTrue(lesson.isEmpty)
    assertEquals(emptyList<String>(), correct("the squirrel ran"))
  }

  // --- What the dictionary has put in ---

  @Test
  fun `a replacement that is turned back was wrong`() {
    dictate("a squirrel staircase", fixed = SPIRAL)

    assertEquals(listOf("back ${SPIRAL.id}"), correct("a spiral staircase"))
    assertEquals(emptyList<String>(), correct("a squirrel staircase"))
  }

  @Test
  fun `a replacement that becomes a third word was wrong, and the third word is right`() {
    dictate("read the squirrel again", fixed = SPIRAL)
    assertEquals(listOf("back ${SPIRAL.id}", "spiral > scroll"), correct("read the scroll again"))
  }

  @Test
  fun `in the end, a replacement that stands was right, and a word that was left alone was meant`() {
    dictate("the squirrel stole it", fixed = SPIRAL)
    dictate(" from the spiral staircase")

    val end = lesson.summary("the squirrel stole it from the spiral staircase", Book(listOf(SPIRAL)))

    assertEquals(listOf("used ${SPIRAL.id}", "kept ${SPIRAL.id}"), end.map { it.key })
  }

  // --- Noise ---

  @Test
  fun `a whole sentence that is thrown out may be noise`() {
    dictate("call the office today")
    dictate(" drop the weapon right now")

    assertEquals(listOf("out: drop the weapon right now"), correct("call the office today"))
    assertEquals("half of it is still there", emptyList<String>(), correct("call the office today drop the"))
  }

  @Test
  fun `a field that is empty, a word or two and a long story are no noise`() {
    dictate("call the office today")
    assertEquals(emptyList<String>(), correct(""))

    dictate(" okay then")
    dictate(" and here comes a long story about a dog a cat and a very old barn")
    assertEquals(emptyList<String>(), correct("call the office today"))
  }

  // --- Sounds ---

  @Test
  fun `what sounds alike is alike`() {
    val alike = listOf("spiral" to "squirrel", "cal vara" to "kalvara", "calvera" to "kalvara", "sci for" to "cypher", "rack coon" to "raccoon", "sick" to "seek", "pro ton male" to "proton mail", "hole" to "whole", "knight" to "night", "fone" to "phone", "ninja sick" to "ninja seek", "dino soar" to "dinosaur")
    val different = listOf("big" to "large", "good" to "great", "home" to "house", "happy" to "glad", "car" to "truck", "monday" to "friday", "yes" to "no", "buy" to "sell", "coffee" to "water")

    assertEquals(emptyList<Any>(), alike.filterNot { (a, b) -> Sound.isAlike(a, b) })
    assertEquals(emptyList<Any>(), different.filter { (a, b) -> Sound.isAlike(a, b) })
  }

  @Test
  fun `other alphabets are compared letter by letter`() {
    assertTrue(Sound.isAlike("белка", "белки"))
    assertFalse(Sound.isAlike("белка", "собака"))
  }

  // --- How it is done ---

  private fun dictate(words: String, at: Int = text.length, removed: Int = 0, fixed: Entry? = null) {
    val fixes = fixed?.let { listOf(Fix(it, it.heard, words.indexOf(it.meant), words.indexOf(it.meant) + it.meant.length)) }.orEmpty()
    lesson.hear(text, at, removed, words, fixes)
    text = text.replaceRange(at, at + removed, words)
  }

  private fun findings(now: String): List<Finding> {
    text = now
    return lesson.findings(now)
  }

  private fun correct(now: String) = findings(now).map {
    when (it) {
      is Finding.Correction -> "${it.heard} > ${it.meant}"
      is Finding.TakenBack -> "back ${it.id}"
      is Finding.Removed -> "out: ${it.line}"
      else -> it.key
    }
  }

  private companion object {
    val SPIRAL = Entry("spiral", "squirrel", context = "stole", byHand = 2)
  }
}
