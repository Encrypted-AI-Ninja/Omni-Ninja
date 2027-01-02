package com.example.files

import android.app.Application
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.PhoneKeyStore
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.debug.forgetSharedFolders
import com.example.grab.TextReader
import com.example.onPhone
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [AllFiles::class])
class DeskTest {

  @get:Rule val allFiles = AllFilesSwitch(isAllowed = true)
  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val storage = PhoneStorage(context)
  private val gemini = FakeBrain("Gemini") { BrainReply.Answer("1: Crew Golf") }
  private var inPictures: suspend () -> String? = { "" }
  private val desk = Desk(
    context, storage,
    Inspector(context, storage, Words(context, storage, TextReader { inPictures() }, PdfReader { "" }), screens = emptySet()) { 1_801_000_000_000 },
    SortingBrain(Brains(context, gemini, FakeBrain("Claude"), FakeBrain("OpenAi"))),
  ) { 1_801_000_000_000 }

  private val phone = Environment.getExternalStorageDirectory()
  private val downloads = File(phone, "Download")
  private val target = File(phone, "Documents/Omni Ninja")

  @Before
  fun allow() {
    forgetSharedFolders()
    downloads.mkdirs()
  }

  private fun file(name: String, bytes: ByteArray = bytes("some words")) = File(downloads, name).apply { writeBytes(bytes) }.path

  private val plan get() = (desk.stage.value as Stage.Ready).plan

  private fun tree(folder: File = target) = folder.walk().filter { it.isFile }.map { it.relativeTo(folder).path }.toSet()

  @Test
  fun `picked files become a plan, and nothing happens before SORT NOW`() {
    val all = listOf(file("20270102 aflac.pdf", bytes("%PDF-1.4")), file("20270103 dinosaur.png", Samples.png(20, 20)), file("20270103 song.wav", Samples.wav()))

    onPhone { desk.read(all) }

    assertEquals(setOf("2027-01-02_Aflac_Documents", "2027-01-03_Dinosaur_Photos", "Inbox-to-check_Audio"), plan.groups.map { it.folder }.toSet())
    assertFalse(target.exists())
    assertEquals(3, downloads.list()!!.size)
    assertNull(runBlocking { Journal(context).last() })
    assertEquals("nobody in the cloud was asked", 0, gemini.asked.size)
  }

  @Test
  fun `the whole way from the picked files to the folders and back`() {
    val all = listOf(file("20270102 aflac.pdf", bytes("%PDF-1.4")), file("20270103 dinosaur.pdf", Samples.png(20, 20)))
    onPhone { desk.read(all) }

    onPhone { desk.sort(isMove = true) }

    assertEquals(setOf("2027-01-02_Aflac_Documents/20270102 aflac.pdf", "2027-01-03_Dinosaur_Photos/20270103 dinosaur.png"), tree())
    assertEquals(emptySet<String>(), tree(downloads))
    val done = desk.stage.value as Stage.Done
    assertEquals("2 files moved.", summary(done))

    onPhone { desk.undo() }

    assertEquals(setOf("20270102 aflac.pdf", "20270103 dinosaur.pdf"), tree(downloads))
    assertEquals("2 files put back.", summary(desk.stage.value as Stage.Done))
    assertNull(desk.last.value)
  }

  @Test
  fun `copies first, and the originals go with a second tap`() {
    onPhone { desk.read(listOf(file("dinosaur.txt"))) }
    onPhone { desk.sort(isMove = false) }
    assertEquals(1, tree(downloads).size)

    onPhone { desk.clearOriginals() }

    assertEquals(emptySet<String>(), tree(downloads))
    assertEquals(1, tree().size)
  }

  @Test
  fun `more files come to the plan, no file twice, and changes by hand stay`() {
    val (a, b) = file("a.txt") to file("b.txt")
    onPhone { desk.read(listOf(a, a)) }
    desk.change { it.put(it.items, Projects.BUILT_IN.last()) }

    onPhone { desk.read(listOf(a, b)) }

    assertEquals(listOf("a.txt" to "Crew Golf", "b.txt" to null), plan.items.map { it.name to it.project })
  }

  @Test
  fun `files that can't be opened are counted`() {
    onPhone { desk.read(listOf(file("a.txt"), "content://nobody.is.here/1", File(downloads, "gone").path)) }
    assertEquals("I could not open 2 of the files.", (desk.stage.value as Stage.Ready).news)

    desk.clear()
    onPhone { desk.read(listOf("content://nobody.is.here/1")) }
    assertEquals(Stage.Empty to "I could not open 1 of the files.", desk.stage.value to desk.news.value)
  }

  @Test
  fun `a reader that breaks down on one file does not stop the others`() {
    inPictures = { error("broken") }
    onPhone { desk.read(listOf(file("a.png", Samples.png(20, 20)), file("b.txt"))) }
    assertEquals(listOf("b.txt"), plan.items.map { it.name })
  }

  @Test
  fun `a brain helps only when the user has switched it on`() {
    BrainKey(context, Brain.Gemini).let { key -> runBlocking { key.save("AIza-test-key-123") } }
    desk.asksBrain.isOn = true

    onPhone { desk.read(listOf(file("furry caddy.txt", bytes("A swing in the morning")))) }

    assertEquals(1, gemini.asked.size)
    assertEquals("Crew Golf", plan.items.single().project)
  }

  @Test
  fun `stopping while it reads brings back what was there before`() {
    onPhone { desk.read(listOf(file("a.txt"))) }
    val before = plan.items
    onPhone {
      val reading = async { desk.read(listOf(file("b.png", Samples.png(20, 20)))) }
      inPictures = { reading.cancel(); "" }
      try { reading.await() } catch (_: CancellationException) {}
    }
    assertEquals(before, plan.items)
  }

  @Test
  fun `new and changed projects reach the open plan`() {
    onPhone { desk.read(listOf(file("tomato.txt"), file("dinosaur.txt"), file("aflac.txt"))) }
    onPhone {
      desk.projects.save(Project("Garden", listOf("tomato"), isSensitive = false))
      desk.projects.delete(Projects.BUILT_IN.first { it.name == "Dinosaur" })
      val aflac = Projects.BUILT_IN.first { it.name == "Aflac" }
      desk.projects.save(aflac.copy(isSensitive = false), aflac)
      desk.projectsChanged()
    }
    assertEquals("the private file is not pulled into the open", listOf(null, null, null), plan.items.map { it.project })
    assertTrue(plan.items.last().isPrivate)

    onPhone { desk.readAgain() }

    assertEquals(listOf("Garden", null, "Aflac"), plan.items.map { it.project })
  }

  @Test
  fun `a secret is locked up, and the plan says it before`() {
    onPhone { desk.read(listOf(file("notes.txt", bytes("pst_abcdefgh12345")))) }
    assertEquals(1, plan.secrets.size)

    onPhone { desk.sort(isMove = true) }

    assertEquals("0 files moved. 1 file locked up.", summary(desk.stage.value as Stage.Done))
    assertEquals(1, runBlocking { desk.quarantine.all.first() }.size)
    assertEquals(1, tree(downloads).size)
  }

  @Test
  fun `if nothing could start, the plan is still there and says why`() {
    onPhone { desk.read(listOf(file("a.txt"))) }
    keyStore.failOnce()
    onPhone { desk.sort(isMove = true) }
    assertNotNull((desk.stage.value as Stage.Ready).news)
    assertEquals(1, tree(downloads).size)
  }

  @Test
  fun `without a folder to sort into nothing happens`() {
    AllFiles.isAllowed = false
    onPhone { desk.read(listOf(file("a.txt"))) }
    onPhone { desk.sort(isMove = true) }
    assertTrue(desk.stage.value is Stage.Ready)
    assertEquals(1, tree(downloads).size)
  }

  @Test
  fun `a later start of the app finds the last sorting`() {
    onPhone { desk.read(listOf(file("dinosaur.txt"))); desk.sort(isMove = false) }
    val later = Desk(context)
    onPhone { later.lookBack() }
    assertEquals(1, later.last.value!!.errands.size)
    onPhone { later.forgetLast() }
    assertNull(later.last.value)
  }

  // --- Sending ---

  @Test
  fun `finished folders are found by their names, and private ones are marked`() {
    for (name in listOf("2027-01-02_Medical_Documents", "2027-01-03_Crew-Golf_Photos", "2026-01-03_My-Old-Project_Videos", "Inbox-to-check_Photos", "Inbox-to-check-Private_Documents", "holiday")) File(target, name).mkdirs()
    File(target, "loose_Photos").writeText("a file, not a folder")

    val all = onPhone { desk.folders() }

    assertEquals(
      listOf(
        "Inbox to check, Photos" to false, "Inbox to check, private, Documents" to true, "Crew Golf, Photos, January 3, 2027" to false, "Medical, Documents, January 2, 2027" to true,
        "My Old Project, Videos, January 3, 2026" to true,
      ),
      all.map { it.title to it.isPrivate },
    )
  }

  @Test
  fun `a folder becomes one zip with its name, and everything in it lies in that folder`() {
    val folder = File(target, "2027-01-03_Crew-Golf_Photos").apply { mkdirs() }
    File(folder, "a.png").writeBytes(Samples.png(30, 30))
    File(folder, "b.txt").writeText("x".repeat(100_000))

    onPhone { desk.pack(desk.folders().single()) }

    val zip = desk.parcel.value!!
    assertEquals("2027-01-03_Crew-Golf_Photos.zip", zip.name)
    ZipFile(zip.file).use { assertEquals(listOf("2027-01-03_Crew-Golf_Photos/a.png", "2027-01-03_Crew-Golf_Photos/b.txt"), it.entries().toList().map { entry -> entry.name }.sorted()) }
    assertEquals(Stage.Empty, desk.stage.value)
  }

  @Test
  fun `an empty folder is not sent`() {
    File(target, "2027-01-03_Crew-Golf_Photos").mkdirs()
    onPhone { desk.pack(desk.folders().single()) }
    assertNull(desk.parcel.value)
    assertEquals("That folder is empty.", desk.news.value)
  }

  @Test
  fun `the files of a folder can be handed over one by one, and nothing outside of it`() {
    val folder = File(target, "2027-01-03_Crew-Golf_Photos").apply { mkdirs() }
    File(folder, "a.png").writeBytes(Samples.png(30, 30))

    val files = onPhone { desk.filesOf(desk.folders().single()) }

    assertEquals("content://${context.packageName}.debugdrop/sorted/2027-01-03_Crew-Golf_Photos/a.png", files.single().uri.toString())
    assertEquals("image/png", files.single().type)
  }
}
