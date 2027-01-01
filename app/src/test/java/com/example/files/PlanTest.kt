package com.example.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {

  private val medical = Projects.BUILT_IN.first { it.name == "Medical" }
  private val aflac = Projects.BUILT_IN.first { it.name == "Aflac" }
  private val viking = Projects.BUILT_IN.first { it.name == "Blood Eagle Viking" }
  private val golf = Projects.BUILT_IN.first { it.name == "Crew Golf" }

  private val scan = Item("/a", "scan.pdf", 1_000, FileKind.Documents, "2027-01-02", project = "Medical", isPrivate = true)
  private val render = Item("/b", "render.png", 2_000, FileKind.Photos, "2027-01-03", project = "Blood Eagle Viking")
  private val shot = Item("/c", "shot.png", 3_000, FileKind.Screenshots, "2027-01-03", project = "Blood Eagle Viking")
  private val odd = Item("/d", "odd.png", 4_000, FileKind.Photos, "2026-05-06")
  private val odd2 = Item("/e", "odd2.png", -1, FileKind.Photos, "2026-07-08")
  private val both = Item("/f", "both.pdf", 5_000, FileKind.Documents, "2026-07-08", isPrivate = true)
  private val key = Item("/g", "key.txt", 60, FileKind.Documents, "2027-01-03", project = "Crew Golf", secret = Secrets.KEY)
  private val plan = Plan(listOf(scan, render, shot, odd, odd2, both, key), Projects.BUILT_IN)

  private fun Plan.item(name: String) = items.first { it.name == name }

  @Test
  fun `each folder is for one day, one project and one kind, and what has to be checked comes first`() {
    assertEquals(
      listOf(
        "Inbox-to-check-Private_Documents", "Inbox-to-check_Photos", "2027-01-03_Blood-Eagle-Viking_Photos", "2027-01-03_Blood-Eagle-Viking_Screenshots", "2027-01-02_Medical_Documents",
      ),
      plan.groups.map { it.folder },
    )
    assertEquals("the inbox is one place and not one for each day", 2, plan.groups[1].items.size)
    assertEquals(listOf("Inbox to check, private, Documents", "Inbox to check, Photos", "Blood Eagle Viking, Photos"), plan.groups.take(3).map { it.title })
    assertEquals(listOf(key), plan.secrets)
  }

  @Test
  fun `files are moved by hand, one or many at once`() {
    val sorted = plan.put(listOf(odd, odd2), golf)
    assertEquals(listOf("2026-05-06_Crew-Golf_Photos", "2026-07-08_Crew-Golf_Photos"), sorted.groups.map { it.folder }.filter { "Golf" in it }.sorted())
    assertNull("and back to the inbox", sorted.put(listOf(sorted.item("odd.png")), null).item("odd.png").project)
  }

  @Test
  fun `a private file can be moved to private places only, until the user says that it is not private`() {
    assertEquals("Medical", plan.put(listOf(scan, odd), viking).item("scan.pdf").project)
    assertEquals("the others go", "Blood Eagle Viking", plan.put(listOf(scan, odd), viking).item("odd.png").project)
    assertEquals("Aflac", plan.put(listOf(scan), aflac).item("scan.pdf").project)
    val inInbox = plan.put(listOf(scan), null)
    assertEquals("Inbox-to-check-Private_Documents", inInbox.folderOf(inInbox.item("scan.pdf")))

    val free = plan.isNotPrivate(scan)
    assertEquals("Inbox-to-check_Documents", free.folderOf(free.item("scan.pdf")))
    assertEquals("Blood Eagle Viking", free.put(listOf(free.item("scan.pdf")), viking).item("scan.pdf").project)
  }

  /** Whatever somebody builds on top of this later. */
  @Test
  fun `a plan with a private file in an ordinary folder is refused`() {
    assertThrows(IllegalStateException::class.java) { Plan(listOf(scan.copy(project = "Dinosaur")), Projects.BUILT_IN) }
  }

  @Test
  fun `a project that is gone leaves its files in the inbox`() {
    val later = Plan(listOf(render, scan), Projects.BUILT_IN - viking - medical)
    assertEquals(listOf("Inbox-to-check-Private_Documents", "Inbox-to-check_Photos"), later.groups.map { it.folder })
  }

  @Test
  fun `files that are left out do not count, and come back`() {
    val fewer = plan.leaveOut(listOf(render, key))
    assertFalse(fewer.errands().any { it.from == "/b" || it.from == "/g" })
    assertEquals(13_000, fewer.bytes)
    assertEquals(7, fewer.leaveOut(fewer.leftOut, isOut = false).errands().size)
  }

  @Test
  fun `name, day and the kind of a picture can be changed, and nothing else about the kind`() {
    assertEquals("best of.png", plan.rename(odd, "best of.png").item("odd.png").newName)
    assertEquals("a name can't leave its folder", "_.._secret.png", plan.rename(odd, "/../secret.png").item("odd.png").newName)
    assertTrue(plan.date(render, "2020-02-03").groups.any { it.folder == "2020-02-03_Blood-Eagle-Viking_Photos" })
    assertEquals(FileKind.Screenshots, plan.switchPicture(odd).item("odd.png").kind)
    assertEquals(FileKind.Documents, plan.switchPicture(scan).item("scan.pdf").kind)
  }

  @Test
  fun `a file with a secret goes to the vault, unless the user says that it is none`() {
    val errand = plan.errands().first { it.from == "/g" }
    assertEquals(Secrets.KEY to "", errand.secret to errand.folder)
    assertEquals("2027-01-03_Crew-Golf_Documents", plan.isNoSecret(key).errands().first { it.from == "/g" }.folder)
  }

  @Test
  fun `names that a phone can't take are tidied`() {
    assertEquals("a_b_c.pdf", tidyName("a/b:c.pdf"))
    assertEquals("file", tidyName("..."))
    assertEquals("hidden.txt", tidyName(".hidden.txt"))
    val long = tidyName("x".repeat(300) + ".pdf")
    assertTrue(long.length <= 130 && long.endsWith(".pdf"))
  }

  @Test
  fun `a taken name gets a number`() {
    assertEquals("letter.pdf", freeName("letter.pdf", emptyList()))
    assertEquals("letter (2).pdf", freeName("letter.pdf", listOf("LETTER.PDF")))
    assertEquals("letter (3).pdf", freeName("letter.pdf", listOf("letter.pdf", "letter (2).pdf")))
    assertEquals("Invoice No. 5 (2)", freeName("Invoice No. 5", listOf("Invoice No. 5")))
  }
}
