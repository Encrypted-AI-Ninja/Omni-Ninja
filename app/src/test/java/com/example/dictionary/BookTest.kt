package com.example.dictionary

import com.example.dictionary.BookFormat.Reading
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The dictionary as data: its limits, its file, and what happens when two devices have changed it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookTest {

  // --- Two devices ---

  @Test
  fun `two books become one, and the newer version of an entry counts`() {
    val phone = Book(listOf(entry("spiral", changed = 10, byHand = 1), entry("only here", changed = 5)))
    val computer = Book(listOf(entry("spiral", changed = 20, byHand = 7), entry("only there", changed = 6)))

    val both = phone.mergedWith(computer)

    assertEquals(setOf("spiral", "only here", "only there"), both.entries.map { it.heard }.toSet())
    assertEquals(7, both.entries.find { it.heard == "spiral" }!!.byHand)
    assertTrue(both.saysTheSameAs(computer.mergedWith(phone)))
    assertTrue("nothing new comes of a second time", both.saysTheSameAs(both.mergedWith(computer)))
  }

  @Test
  fun `what was deleted on one side does not come back from the other`() {
    val old = Book(listOf(entry("spiral", changed = 10)))
    val deleted = old.without(old.entries.single().id, now = 20)

    assertEquals(emptyList<Entry>(), deleted.mergedWith(old).entries)
    assertEquals(emptyList<Entry>(), old.mergedWith(deleted).entries)
    assertFalse("the words themselves are forgotten", "spiral" in BookFormat.write(deleted))
  }

  @Test
  fun `an entry that was added again after that stays`() {
    val old = Book(listOf(entry("spiral", changed = 10)))
    val deleted = old.without(old.entries.single().id, now = 20)
    val again = Book(listOf(entry("spiral", changed = 30)))

    assertEquals(listOf("spiral"), deleted.mergedWith(again).entries.map { it.heard })
    assertEquals(emptyList<Gone>(), deleted.mergedWith(again).gone)
  }

  @Test
  fun `clearing holds on the other side, too, except for newer words`() {
    val other = Book(listOf(entry("old", changed = 10), entry("new", changed = 30)), noise = Book.FIRST.noise)
    val cleared = Book(listOf(entry("old", changed = 10)), noise = Book.FIRST.noise).cleared(now = 20)

    val both = cleared.mergedWith(other)

    assertEquals(listOf("new"), both.entries.map { it.heard })
    assertEquals(Book.FIRST.noise.toSet(), both.noise.toSet())
  }

  @Test
  fun `noise lines are shared like words`() {
    val off = Book.FIRST.with(NoiseLine("stop resisting", isOn = false, changed = 9))
    val deleted = Book.FIRST.without(NoiseLine.idOf("stay tuned for more"), now = 9)

    val both = Book.FIRST.mergedWith(off).mergedWith(deleted)

    assertEquals(false, both.noise.find { it.line == "stop resisting" }!!.isOn)
    assertNull(both.noise.find { it.line == "stay tuned for more" })
    assertEquals(Book.FIRST.noise.size - 1, both.noise.size)
  }

  @Test
  fun `what stays on this phone stays there after a merge`() {
    val phone = Book(listOf(entry("spiral", changed = 10).copy(staysHere = true)))
    val computer = Book(listOf(entry("spiral", changed = 20)))

    assertTrue(phone.mergedWith(computer).entries.single().staysHere)
  }

  // --- What others may see ---

  @Test
  fun `numbers, addresses and keys are not for others`() {
    val book = Book(
      listOf(
        entry("spiral"),
        entry("my number").copy(meant = "123-45-6789"),
        entry("my mail").copy(meant = "somebody@example.com"),
        entry("my key").copy(meant = "sk-ant-notarealkey123"),
        entry("the boy").copy(staysHere = true),
      ),
      noise = listOf(NoiseLine("call me at somebody@example.com"), NoiseLine("stop resisting")),
      suspects = listOf(Suspect(NoiseLine.idOf("good night"), 1, 1)),
    )

    val file = BookFormat.write(book.shareable, forThisPhone = false)

    assertEquals(listOf("spiral"), book.shareable.entries.map { it.heard })
    for (secret in listOf("6789", "example.com", "sk-ant", "the boy", "suspects", "stays_here")) assertFalse(secret, secret in file)
  }

  // --- Limits ---

  @Test
  fun `a full book lets go of what is worth the least`() {
    val typed = entry("typed", changed = 1).copy(isTyped = true)
    val trusted = entry("trusted", changed = 2, byHand = 2)
    val many = (1..Book.MOST_ENTRIES).map { entry("word number ${"x".repeat(it % 50)} ${letters(it)}", changed = 10L + it) }

    val full = (many + typed + trusted).fold(Book()) { book, one -> book.with(one) }

    assertEquals(Book.MOST_ENTRIES, full.entries.size)
    assertNotNull(full.find(typed.id))
    assertNotNull(full.find(trusted.id))
    assertNull("the oldest one that nobody trusts yet", full.find(many.first().id))
  }

  @Test
  fun `noise, deletions and suspects have limits, too`() {
    val full = Book(
      noise = (1..500).map { NoiseLine("line ${letters(it)}", changed = it.toLong()) },
      gone = (1..5_000).map { Gone(Entry.idOf("a", letters(it)), it.toLong()) },
      suspects = (1..5_000).map { Suspect(Entry.idOf("a", letters(it)), 1, it.toLong()) },
    ).mergedWith(Book())

    assertEquals(listOf(Book.MOST_NOISE, Book.MOST_GONE, Book.MOST_SUSPECTS), listOf(full.noise.size, full.gone.size, full.suspects.size))
    assertEquals(5_000L, full.gone.maxOf { it.changed })
  }

  // --- The format ---

  @Test
  fun `a book comes out of its text as it went in`() {
    val book = Book(
      listOf(Entry("cal vara", "Kalvara \"🦆\"", "claim money", true, true, 3, 2, 1, 4, true, 50, 60)),
      listOf(NoiseLine("stop resisting", false, 7)),
      listOf(Gone(Entry.idOf("x", "y"), 8)),
      listOf(Suspect(NoiseLine.idOf("good night all"), 2, 9)),
      cleared = 5,
    )

    assertEquals(book, good(BookFormat.write(book)))
  }

  @Test
  fun `something else, half a file and a newer version are told apart`() {
    val whole = BookFormat.write(Book(listOf(entry("spiral"))), forThisPhone = false)

    assertEquals(Reading.Damaged, BookFormat.read(""))
    assertEquals(Reading.Damaged, BookFormat.read("[]"))
    assertEquals(Reading.Damaged, BookFormat.read("""{"entries": []}"""))
    assertEquals(Reading.Damaged, BookFormat.read(whole.take(whole.length / 2)))
    assertEquals(Reading.Damaged, BookFormat.read(" ".repeat(BookFormat.BIGGEST + 1)))
    assertEquals(Reading.TooNew, BookFormat.read("""{"format": "living_voice_dictionary", "version": 2, "entries": "who knows"}"""))
  }

  @Test
  fun `bad entries are left out and the good ones stay`() {
    val text = """{"format": "living_voice_dictionary", "version": 1, "cleared": -5, "extra": {"a": 1}, "entries": [
      "nonsense", {"heard": "only half"}, {"heard": null, "meant": "x"}, {"heard": "...", "meant": "x"}, {"heard": "same", "meant": "same"},
      {"heard": "${"very ".repeat(40)}long", "meant": "x"}, {"heard": "x", "meant": "${"y".repeat(300)}"},
      {"heard": " The  SPIRAL! ", "meant": "the\u0000\n squirrel", "by_hand": -3, "undone": 99999999999, "changed": 9999999999999, "anywhere": "true"}],
      "noise": [7, {"line": "Stop  resisting!"}], "gone": [{"id": "not an id", "changed": 1}]}"""

    val book = good(text, now = 1_000)

    assertEquals(Entry("the spiral", "the squirrel", isAnywhere = true, undone = book.entries.single().undone, changed = 1_000), book.entries.single())
    assertTrue(book.entries.single().undone in 0..100_000)
    assertEquals(listOf(NoiseLine("stop resisting")), book.noise)
    assertEquals(emptyList<Gone>(), book.gone)
    assertEquals(0, book.cleared)
  }

  /** The same file is read by the tests of the server for the computer. */
  @Test
  fun `the phone and the computer read the same file in the same way`() {
    val file = listOf("..", ".").map { File(it, "tools/voice_dictionary_mcp/test_dictionary.json") }.first { it.exists() }.readText()
    val book = good(file)

    assertEquals(10, book.entries.size)
    val ids = Regex("\"test_ids\": \\{([^}]*)\\}").find(file)!!.groupValues[1]
    for (entry in book.entries) assertTrue("${entry.heard} is ${entry.id}", "\"${entry.heard}\": \"${entry.id}\"" in ids)
    val fixer = Fixer(book)
    val sentences = Regex("\"(.*)\": \"(.*)\"").findAll(Regex("\"test_sentences\": \\{([^}]*)\\}").find(file)!!.groupValues[1]).map { it.groupValues[1] to it.groupValues[2] }.toList()
    assertTrue(sentences.size >= 6)
    for ((heard, right) in sentences) assertEquals(right, fixer.fix(heard).text)
  }

  private fun good(text: String, now: Long = System.currentTimeMillis()) = (BookFormat.read(text, now) as Reading.Good).book

  private fun entry(heard: String, changed: Long = 1, byHand: Int = 0) = Entry(heard, "right", changed = changed, byHand = byHand)

  /** Numbers as letters, so that nothing in them looks private. */
  private fun letters(number: Int) = number.toString().map { 'a' + (it - '0') }.joinToString("")
}
