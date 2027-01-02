package com.example.files

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Vault
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SorterTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val disk = TemporaryFolder()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val storage = Shaky(PhoneStorage(context))
  private val journal = Journal(context)
  private val quarantine = Quarantine(context, storage)
  private val sorter = Sorter(storage, journal, quarantine, context.filesDir.path)
  private lateinit var downloads: File
  private lateinit var target: File

  @Before
  fun makeFolders() {
    downloads = disk.newFolder("Download")
    target = File(disk.root, "Documents/Omni Ninja")
    target.mkdirs()
  }

  private fun file(name: String, content: String = "content of $name") = File(downloads, name).apply { writeText(content) }

  private fun errand(file: File, folder: String = "2027-01-02_Dinosaur_Photos", newName: String = file.name, secret: String? = null) =
    Errand(file.path, file.name, file.length(), if (secret != null) "" else folder, newName, secret)

  private fun run(vararg errands: Errand, isMove: Boolean = false) = Run(target.path, isMove, 1_000, errands.toList())

  private fun sort(run: Run) = runBlocking { sorter.sort(run) }

  private fun undo(run: Run) = runBlocking { sorter.undo(run) }

  /** All files below a folder, with their contents. */
  private fun tree(folder: File = target) = folder.walk().filter { it.isFile }.associate { it.relativeTo(folder).path to it.readText() }

  @Test
  fun `files are copied into their folders, and the originals stay`() {
    val (a, b) = file("a.png") to file("b.pdf")
    val shares = mutableListOf<Progress>()

    val end = runBlocking { sorter.sort(run(errand(a), errand(b, "2027-01-02_Aflac_Documents", "b corrected.pdf"))) { shares += it } }

    assertNull(end.problem)
    assertEquals(mapOf("2027-01-02_Dinosaur_Photos/a.png" to "content of a.png", "2027-01-02_Aflac_Documents/b corrected.pdf" to "content of b.pdf"), tree())
    assertEquals(2, tree(downloads).size)
    assertTrue(end.run.errands.all { it.step == Step.Copied && !it.isOriginalGone })
    assertTrue(shares.zipWithNext().all { (one, next) -> next.share >= one.share } && shares.last().share <= 1f)
    assertTrue(runBlocking { journal.last() }!!.isDone)
  }

  @Test
  fun `moving takes the original away after the copy was compared`() {
    val a = file("a.png")

    val end = sort(run(errand(a), isMove = true))

    assertEquals(mapOf("2027-01-02_Dinosaur_Photos/a.png" to "content of a.png"), tree())
    assertFalse(a.exists())
    assertTrue(end.run.errands.single().isOriginalGone)
  }

  /** An unclear file goes into the inbox, and from there into the inbox again. */
  @Test
  fun `a file that already lies in the folder it is sorted into is never taken away`() {
    val inbox = File(target, "Inbox-to-check_Documents").apply { mkdirs() }
    val a = File(inbox, "a.pdf").apply { writeText("the only one") }
    val again = errand(a, inbox.name)

    val moved = sort(run(again, isMove = true))
    assertEquals("the only one", a.readText())
    assertTrue(moved.run.errands.single().problem!!, "already" in moved.run.errands.single().problem!!)

    val copied = sort(run(again))
    sort(copied.run.copy(isMove = true))
    assertEquals("the only one", a.readText())
    undo(copied.run)
    assertEquals("the only one", a.readText())
  }

  @Test
  fun `a real duplicate still goes when its twin is somewhere else`() {
    val a = file("a.png")
    File(target, "2027-01-02_Dinosaur_Photos").mkdirs()
    a.copyTo(File(target, "2027-01-02_Dinosaur_Photos/a.png"))

    sort(run(errand(a), isMove = true))

    assertFalse(a.exists())
    assertEquals(setOf("2027-01-02_Dinosaur_Photos/a.png"), tree().keys)
  }

  /** A download or a large transfer that is still on its way. */
  @Test
  fun `an original that grows while it is copied stays`() {
    val a = file("a.mp4", "first half")
    storage.onRead = { address -> if (address.endsWith("Photos/a.mp4")) a.appendText(", second half") }

    val end = sort(run(errand(a), isMove = true))

    assertEquals("first half, second half", a.readText().take(23))
    assertTrue(end.run.errands.single().problem!!, "has changed" in end.run.errands.single().problem!!)
  }

  @Test
  fun `an original that the app can't see any more does not count as gone`() {
    val a = file("a.png")
    val end = sort(run(errand(a)))
    storage.hides = a.path

    val later = sort(end.run.copy(isMove = true))

    assertFalse(later.run.errands.single().isOriginalGone)
    assertEquals(Sorter.UNSEEN, later.run.errands.single().problem)
  }

  /** The worst that can happen. */
  @Test
  fun `a copy that is not the same never costs the original`() {
    val a = file("a.png", "a long and important text")
    storage.damages = true

    val end = sort(run(errand(a), isMove = true))

    assertTrue(a.exists())
    assertEquals(Step.Failed, end.run.errands.single().step)
    assertEquals("the bad copy is gone", emptyMap<String, String>(), tree())
  }

  @Test
  fun `a full disk in the middle of a file leaves no half copies, and the others still go`() {
    val (a, b) = file("a.png", "x".repeat(600_000)) to file("b.png")
    storage.room = 300_000

    val end = sort(run(errand(a), errand(b), isMove = true))

    assertEquals(listOf(Step.Failed, Step.Copied), end.run.errands.map { it.step })
    assertEquals("I could not copy it. The original is untouched.", end.run.errands[0].problem)
    assertEquals(setOf("2027-01-02_Dinosaur_Photos/b.png"), tree().keys)
    assertTrue(a.exists())
  }

  @Test
  fun `nothing starts if it can't all fit`() {
    val a = file("a.png", "x".repeat(1_000))
    storage.free = Sorter.RESERVE + 500

    val end = sort(run(errand(a)))

    assertTrue(end.problem!!, end.problem!!.startsWith("There is not enough room. This needs 1 KB, and 500 bytes are free."))
    assertEquals(emptyMap<String, String>(), tree())
    assertNull("and no journal says that something was done", runBlocking { journal.last() })
  }

  /** Each original makes room for the next, so moving needs room for the largest file only. */
  @Test
  fun `moving needs less room than copying`() {
    val files = List(5) { errand(file("$it.png", "x".repeat(1_000))) }.toTypedArray()
    storage.free = Sorter.RESERVE + 1_500

    assertNotNull(sort(run(*files)).problem)
    assertNull(sort(run(*files, isMove = true)).problem)
    assertEquals(5, tree().size)
  }

  @Test
  fun `a file that is there already is never overwritten`() {
    val folder = File(target, "2027-01-02_Dinosaur_Photos").apply { mkdirs() }
    File(folder, "a.png").writeText("an older picture")
    val (one, two) = file("a.png") to File(disk.newFolder(), "A.PNG").apply { writeText("from another folder") }

    sort(run(errand(one), errand(two)))

    assertEquals(mapOf("a.png" to "an older picture", "a (2).png" to "content of a.png", "A (3).PNG" to "from another folder"), tree(folder))
  }

  /** Sorting the same downloads twice must not double everything. */
  @Test
  fun `the very same file is not copied twice, and undoing does not take the older one`() {
    val a = file("a.png")
    sort(run(errand(a)))

    val end = sort(run(errand(a)))

    assertEquals(Step.There, end.run.errands.single().step)
    assertEquals(1, tree().size)
    assertNull(undo(end.run).problem)
    assertEquals(1, tree().size)
    assertTrue(a.exists())
  }

  @Test
  fun `a file of the same name and size but with other content is kept apart`() {
    File(target, "2027-01-02_Dinosaur_Photos").apply { mkdirs() }.let { File(it, "a.png").writeText("AAAA") }

    sort(run(errand(file("a.png", "BBBB")), isMove = true))

    assertEquals(setOf("AAAA", "BBBB"), tree().values.toSet())
  }

  @Test
  fun `a file that is gone in the meantime is reported, and the rest goes on`() {
    val (a, b) = file("a.png") to file("b.png")
    val run = run(errand(a), errand(b))
    a.delete()

    val end = sort(run)

    assertEquals(listOf(Step.Failed, Step.Copied), end.run.errands.map { it.step })
    assertNull(end.problem)
  }

  @Test
  fun `an original that Android protects stays, and the user hears about it`() {
    val a = file("a.png")
    storage.isProtected = true

    val end = sort(run(errand(a), isMove = true))

    assertTrue(a.exists())
    assertEquals(Sorter.STAYS, end.run.errands.single().problem)
    assertTrue(end.run.errands.single().isSafe)
  }

  @Test
  fun `a folder that is gone stops everything before anything is touched`() {
    storage.isClosed = true

    val end = sort(run(errand(file("a.png")), isMove = true))

    assertEquals("I can't get into the folder any more. Please pick it again.", end.problem)
    assertEquals(1, tree(downloads).size)
  }

  @Test
  fun `without a journal nothing is touched`() {
    val a = file("a.png")
    keyStore.failOnce()

    val end = sort(run(errand(a), isMove = true))

    assertNotNull(end.problem)
    assertTrue(a.exists())
    assertEquals(emptyMap<String, String>(), tree())
  }

  // --- Undoing ---

  @Test
  fun `undoing copies takes them away, with the empty folders`() {
    val a = file("a.png")
    val end = sort(run(errand(a), errand(file("b.png"), "2027-01-03_Dinosaur_Photos")))

    assertNull(undo(end.run).problem)

    assertEquals(emptyList<String>(), target.list()!!.toList())
    assertEquals(2, tree(downloads).size)
    assertNull("there is nothing left to undo", runBlocking { journal.last() })
  }

  @Test
  fun `undoing a move brings every file back to where it was, under its old name`() {
    val (a, b) = file("a.pdf") to file("b.png")
    val before = tree(downloads)
    val end = sort(run(errand(a, newName = "a.png"), errand(b), isMove = true))
    assertEquals(emptyMap<String, String>(), tree(downloads))

    assertNull(undo(end.run).problem)

    assertEquals(before, tree(downloads))
    assertEquals(emptyMap<String, String>(), tree())
  }

  /** Without it, a letter from May would belong to today the next time. */
  @Test
  fun `a copy has the time of its original, and so has an original that comes back`() {
    val a = file("a.pdf").apply { setLastModified(1_600_000_000_000) }

    val end = sort(run(errand(a), isMove = true))

    val copy = File(target, "2027-01-02_Dinosaur_Photos/a.pdf")
    assertEquals(1_600_000_000_000, copy.lastModified())
    copy.setLastModified(1_700_000_000_000)
    undo(runBlocking { Journal(context).last() }!!)
    assertEquals(1_600_000_000_000, a.lastModified())
    assertEquals(1_600_000_000_000, end.run.errands.single().time)
  }

  @Test
  fun `undoing a move does not overwrite a new file at the old place`() {
    val a = file("a.png")
    val end = sort(run(errand(a), isMove = true))
    file("a.png", "a new download")

    undo(end.run)

    assertEquals(mapOf("a.png" to "a new download", "a (2).png" to "content of a.png"), tree(downloads))
  }

  @Test
  fun `what the user has changed since then is left alone`() {
    val (a, b) = file("a.txt") to file("b.txt")
    val end = sort(run(errand(a), errand(b), isMove = true))
    File(target, "2027-01-02_Dinosaur_Photos/a.txt").appendText(" and more")

    val undone = undo(end.run)

    assertEquals("1 file stays where I put them. The reasons are in the list.", undone.problem)
    assertEquals(mapOf("2027-01-02_Dinosaur_Photos/a.txt" to "content of a.txt and more"), tree())
    assertEquals(setOf("b.txt"), tree(downloads).keys)
  }

  @Test
  fun `if the user has deleted the original, undoing does not take the last copy`() {
    val a = file("a.png")
    val end = sort(run(errand(a)))
    a.delete()

    undo(end.run)

    assertEquals(listOf("content of a.png"), (tree() + tree(downloads)).values.toList())
  }

  @Test
  fun `undoing keeps the last copy if another file has the old name by now`() {
    val a = file("statement.pdf", "June")
    val end = sort(run(errand(a, "2027-01-02_Aflac_Documents")))
    a.writeText("July, and much longer")

    undo(end.run)

    assertEquals("July, and much longer", a.readText())
    assertTrue("June is lost", disk.root.walk().any { it.isFile && it.readText() == "June" })
  }

  @Test
  fun `undoing says so if it can't get into the folder, and keeps the way back`() {
    val a = file("a.png")
    val end = sort(run(errand(a), isMove = true))
    storage.isClosed = true
    val refused = undo(end.run)
    assertTrue(refused.problem!!, "pick that folder again" in refused.problem!!)
    assertNotNull(runBlocking { journal.last() })

    storage.isClosed = false
    assertNull(undo(end.run).problem)
    assertEquals("content of a.png", a.readText())
  }

  /** After a dead battery, the journal can be behind: the copy is whole, and the original has gone already. */
  @Test
  fun `a copy without its original is never taken for half a one`() {
    val whole = File(target, "2027-01-02_Dinosaur_Photos").apply { mkdirs() }.resolve("a.png").apply { writeText("all of it") }
    val behind = Errand(File(downloads, "a.png").path, "a.png", 9, "2027-01-02_Dinosaur_Photos", "a.png", null).copy(step = Step.Copying, to = whole.path)

    for (end in listOf(sort(run(behind, isMove = true)), undo(run(behind, isMove = true)))) {
      assertEquals("all of it", whole.readText())
      assertTrue(end.run.errands.single().problem!!, "What I have of it" in end.run.errands.single().problem!!)
    }
    sorter.dropHalves(run(behind))
    assertTrue(whole.exists())
  }

  @Test
  fun `if the old place is closed, the files come back into a folder of their own`() {
    val end = sort(run(errand(file("a.png")), isMove = true))
    storage.takesNothingBack = true

    undo(end.run)

    assertEquals(mapOf("${Sorter.BACK}/a.png" to "content of a.png"), tree())
  }

  // --- Later: take the originals away ---

  @Test
  fun `originals can be taken away later, after both files were compared again`() {
    val (a, b, c) = listOf(file("a.txt"), file("b.txt"), file("c.txt"))
    val end = sort(run(errand(a), errand(b), errand(c)))
    b.appendText(" with new words")
    File(target, "2027-01-02_Dinosaur_Photos/c.txt").writeText("damaged")

    val later = sort(end.run.copy(isMove = true))

    assertEquals(listOf(false, true, true), listOf(a, b, c).map { it.exists() })
    assertEquals(listOf(null, "The original has changed since then, so I left it alone.", "The copy has changed since then, so I left the original alone."), later.run.errands.map { it.problem })
  }

  // --- Interrupted ---

  @Test
  fun `cancelling in the middle leaves no half copy, and it can go on later`() {
    val files = List(3) { file("$it.png", "$it".repeat(300_000)) }
    val scope = CoroutineScope(Dispatchers.Default)
    storage.onWrite = { address -> if (address.endsWith("1.png")) scope.cancel() }

    val job = scope.async { sorter.sort(run(*files.map { errand(it) }.toTypedArray(), isMove = true)) }
    runBlocking { try { job.await() } catch (_: CancellationException) {} ; job.join() }

    assertEquals(setOf("2027-01-02_Dinosaur_Photos/0.png"), tree().keys)
    assertEquals(setOf("1.png", "2.png"), tree(downloads).keys)
    val left = runBlocking { journal.last() }!!
    assertFalse(left.isDone)
    storage.onWrite = {}
    assertTrue(sort(left).run.isDone)
    assertEquals(3, tree().size)
    assertEquals(0, tree(downloads).size)
  }

  /** The phone goes out. Nobody gets to clean up, and only the journal knows. */
  @Test
  fun `after a crash the half copy goes, and everything is there exactly once`() {
    val files = List(4) { file("$it.png", "$it".repeat(300_000)) }
    storage.crashesAt = "2.png"
    try {
      sort(run(*files.map { errand(it) }.toTypedArray(), isMove = true))
      throw AssertionError("no crash")
    } catch (_: Crash) {
    }
    assertEquals("half of it lies there", 3, tree().size)
    storage.crashesAt = null

    val left = runBlocking { Journal(context).last() }!!
    assertEquals(listOf(Step.Copied, Step.Copied, Step.Copying, Step.Waiting), left.errands.map { it.step })
    assertTrue(sort(left).run.isDone)

    assertEquals(files.associate { "2027-01-02_Dinosaur_Photos/${it.name}" to it.name.take(1).repeat(300_000) }, tree())
    assertEquals(0, tree(downloads).size)
  }

  @Test
  fun `after a crash it can be undone just as well`() {
    val files = List(4) { file("$it.png", "$it".repeat(300_000)) }
    val before = tree(downloads)
    storage.crashesAt = "2.png"
    try { sort(run(*files.map { errand(it) }.toTypedArray(), isMove = true)) } catch (_: Crash) {}
    storage.crashesAt = null

    assertNull(undo(runBlocking { journal.last() }!!).problem)

    assertEquals(before, tree(downloads))
    assertEquals(emptyMap<String, String>(), tree())
  }

  /** The original went, and the phone went out before that was written down. */
  @Test
  fun `a crash right after the original went loses nothing`() {
    val a = file("a.png")
    val end = sort(run(errand(a)))
    a.delete()

    val later = sort(end.run.copy(isMove = true, isDone = false))

    assertTrue(later.run.errands.single().isOriginalGone)
    assertNull(undo(later.run).problem)
    assertEquals(mapOf("a.png" to "content of a.png"), tree(downloads))
  }

  // --- The journal ---

  @Test
  fun `the journal can't be read on the disk, and a new one takes the place of the old`() {
    sort(run(errand(file("holiday in the forest.png"))))
    sort(run(errand(file("b.png"))))

    val files = File(context.filesDir, "vault_files").listFiles()!!
    assertEquals(1, files.size)
    assertFalse(files[0].readText(Charsets.ISO_8859_1).contains("b.png"))
    assertFalse(context.getSharedPreferences(Vault.FILE, Context.MODE_PRIVATE).all.toString().contains("b.png"))
  }

  @Test
  fun `a journal that is damaged or cut off counts as far as it goes`() {
    val run = run(*List(300) { errand(file("$it.png")) }.toTypedArray())
    sort(run)
    val onDisk = File(context.filesDir, "vault_files").listFiles()!!.single()
    val whole = onDisk.readBytes()

    onDisk.writeBytes(whole.copyOf(whole.size - 10))
    assertEquals(300, runBlocking { journal.last() }!!.errands.size)
    onDisk.writeBytes(whole.copyOf(50))
    assertNull(runBlocking { journal.last() })
    onDisk.writeBytes(ByteArray(0))
    assertNull(runBlocking { journal.last() })
  }

  // --- Secrets ---

  @Test
  fun `a file with a secret is locked up, and its original waits for the user`() {
    val a = file("key.txt", "pst_abcdefgh12345")

    val end = sort(run(errand(a, secret = Secrets.KEY), isMove = true))

    assertEquals(Step.Locked, end.run.errands.single().step)
    assertTrue("even when moving", a.exists())
    assertEquals("nothing of it is in the new folders", emptyMap<String, String>(), tree())
    val locked = runBlocking { quarantine.all.first() }.single()
    assertEquals(listOf("key.txt", Secrets.KEY, a.path), listOf(locked.name, locked.why, locked.from))
    for (file in File(context.filesDir, "vault_files").listFiles()!!) assertFalse(file.readText(Charsets.ISO_8859_1).contains("pst_"))
  }

  @Test
  fun `undoing leaves the vault alone`() {
    val end = sort(run(errand(file("key.txt"), secret = Secrets.KEY), errand(file("a.png"))))

    assertNull(undo(end.run).problem)

    assertEquals(1, runBlocking { quarantine.all.first() }.size)
  }

  @Test
  fun `a large file goes through in small pieces`() {
    val big = File(downloads, "big.mp4")
    java.io.RandomAccessFile(big, "rw").use { it.setLength(20_000_000) }

    val end = sort(run(errand(big), isMove = true))

    assertNull(end.problem)
    assertEquals(20_000_000, File(target, "2027-01-02_Dinosaur_Photos/big.mp4").length())
    assertFalse(big.exists())
    assertTrue("${storage.largestPiece} bytes at once", storage.largestPiece in 1..1_000_000)
  }

  private class Crash : Error()

  /** The real files of this computer, with everything that can go wrong on a phone. */
  private class Shaky(private val real: Storage) : Storage by real {
    var damages = false
    var room = Long.MAX_VALUE
    var free: Long? = null
    var isProtected = false
    var isClosed = false
    var takesNothingBack = false
    var crashesAt: String? = null
    var onWrite: (String) -> Unit = {}
    var onRead: (String) -> Unit = {}
    var hides: String? = null
    var largestPiece = 0

    override fun room(target: String) = free

    override fun about(address: String) = if (address == hides) null else real.about(address)

    override fun isGone(address: String) = address != hides && real.isGone(address)

    override fun read(address: String) = real.read(address).also { onRead(address) }

    override fun mayDelete(address: String) = !isProtected && real.mayDelete(address)

    override fun list(folder: String) = if (isClosed) throw IOException("closed") else real.list(folder)

    override fun again(address: String, name: String) = if (takesNothingBack) null else real.again(address, name)

    override fun write(address: String): OutputStream {
      var count = 0L
      return object : FilterOutputStream(real.write(address)) {
        override fun write(bytes: ByteArray, from: Int, size: Int) {
          onWrite(address)
          largestPiece = maxOf(largestPiece, bytes.size)
          count += size
          if (count > room) throw IOException("No space left on device")
          if (damages) bytes[from] = 0
          out.write(bytes, from, size)
          if (crashesAt?.let(address::endsWith) == true) throw Crash()
        }
      }
    }
  }
}
