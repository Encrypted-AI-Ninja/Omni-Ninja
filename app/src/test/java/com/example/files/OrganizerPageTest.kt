package com.example.files

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.PhoneKeyStore
import com.example.data.Brains
import com.example.debug.forgetSharedFolders
import com.example.grab.ManyDownloadsFirst
import com.example.grab.TextReader
import com.example.ui.OrganizerPage
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Extra tall, so that nothing has to scroll. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h6000dp-xhdpi", shadows = [AllFiles::class])
class OrganizerPageTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val allFiles = AllFilesSwitch()
  @get:Rule(order = 2) val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val storage = PhoneStorage(context)
  private val desk = Desk(
    context, storage, Inspector(context, storage, Words(context, storage, TextReader { "" }, PdfReader { "" }), screens = emptySet()) { 1_801_000_000_000 },
    SortingBrain(Brains(context, FakeBrain("Gemini"), FakeBrain("Claude"), FakeBrain("OpenAi"))),
  )
  private val downloads = File(Environment.getExternalStorageDirectory(), "Download")
  private val target = File(Environment.getExternalStorageDirectory(), "Documents/Omni Ninja")
  private val phone = Answers()
  private val wish = mutableStateOf<Wish?>(null)
  private var isClosed = false

  @Before
  fun setUp() {
    Desk.use(desk)
    forgetSharedFolders()
    downloads.mkdirs()
    for ((name, bytes) in mapOf(
      "20270102 aflac claim.pdf" to bytes("%PDF-1.4"),
      "20270103 dinosaur.pdf" to Samples.png(20, 20),
      "20270103 holiday at the sea with a very long name that nobody will ever read to its end.png" to Samples.png(20, 20),
      "20270103 song.wav" to Samples.wav(),
    )) File(downloads, name).writeBytes(bytes)
  }

  @After
  fun cleanUp() = Desk.use(null)

  /** Android's pickers and questions, in which the user has already answered. */
  private class Answers : ActivityResultRegistryOwner {
    var files = emptyList<Uri>()
    var folder: Uri? = null
    var place: Uri? = null
    val asked = mutableListOf<String>()

    override val activityResultRegistry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
        asked += contract.javaClass.simpleName
        dispatchResult(
          requestCode,
          when (contract) {
            is ManyDownloadsFirst, is ActivityResultContracts.PickMultipleVisualMedia -> files
            is ActivityResultContracts.OpenDocumentTree -> folder
            is ActivityResultContracts.CreateDocument -> place
            is ActivityResultContracts.RequestPermission -> false
            else -> error("unknown question")
          },
        )
      }
    }
  }

  private fun open() {
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides phone) {
        MyApplicationTheme { OrganizerPage(desk, wish.value, { wish.value = null }, { isClosed = true }) }
      }
    }
  }

  /** What Android does when the app starts its service. */
  private fun work() {
    var intent: Intent? = null
    rule.waitUntil(10_000) {
      shadowOf(Looper.getMainLooper()).idle()
      intent = shadowOf(context).nextStartedService
      intent != null
    }
    val service = Robolectric.buildService(ForensicOrganizerWorker::class.java, intent).create().startCommand(0, 1)
    waitUntil { shadowOf(service.get()).isStoppedBySelf }
  }

  private fun waitUntil(isTrue: () -> Boolean) = rule.waitUntil(20_000) {
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
    isTrue()
  }

  private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

  private fun tap(tag: String) {
    waitUntil { count(tag) > 0 }
    rule.onAllNodesWithTag(tag).onFirst().performClick()
    rule.waitForIdle()
  }

  private fun says(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  private fun tree(folder: File) = folder.walk().filter { it.isFile }.map { it.relativeTo(folder).path }.toSet()

  private fun takeDownloads() {
    open()
    tap("organizer_downloads")
    work()
    waitUntil { count("plan_count") > 0 }
  }

  /** The button of one file, by the name that it will have. */
  private fun change(name: String) {
    rule.onNode(SemanticsMatcher("changes $name") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Change $name") == true }).performClick()
    rule.waitForIdle()
  }

  @Test
  fun `everything in Downloads becomes a plan, and one tap sorts it`() {
    takeDownloads()
    assertTrue(says("4 FILES, 4 FOLDERS"))
    assertTrue(says("This is a PNG picture, not a PDF."))
    assertFalse("nothing happened yet", target.exists())
    rule.onNodeWithTag("organizer_sort").assertTextContains("SORT NOW: COPY 4 FILES")

    tap("organizer_sort")
    work()

    waitUntil { says("4 files copied.") }
    assertEquals(4, tree(target).size)
    assertEquals(4, tree(downloads).size)
    assertEquals("asked for notifications, got a no, and worked anyway", listOf("RequestPermission"), phone.asked)
  }

  @Test
  fun `picked files, and files that another app shares, become a plan, too`() {
    val cloud = PhoneStorageTest.Cloud.add(context, File(context.cacheDir, "cloud").apply { mkdirs() })
    File(cloud.root, "dinosaur.txt").writeText("roar")
    File(cloud.root, "raccoon.txt").writeText("hole in one")
    fun uri(name: String) = Uri.parse(cloud.rootAddress + "%2F$name")
    phone.files = listOf(uri("dinosaur.txt"))
    wish.value = Wish.Pick
    open()
    work()
    waitUntil { says("1 FILE, 1 FOLDER") }

    wish.value = Wish.Take(listOf(uri("raccoon.txt")))
    work()

    waitUntil { says("2 FILES, 2 FOLDERS") }
    assertEquals(listOf("ManyDownloadsFirst"), phone.asked)
    assertEquals("what was picked can be read after a restart", listOf(uri("dinosaur.txt")), context.contentResolver.persistedUriPermissions.map { it.uri })
  }

  @Test
  fun `a share without any file is no plan`() {
    wish.value = Wish.Take(emptyList())
    open()
    rule.waitForIdle()
    assertEquals(null, shadowOf(context).nextStartedService)
    assertEquals(1, count("organizer_files"))
  }

  @Test
  fun `a file goes where the user wants it, under the name that the user wants`() {
    takeDownloads()
    change("20270103 song.wav")
    rule.onNodeWithTag("item_name").performTextReplacement("roar.wav")
    rule.onNodeWithTag("item_day").performTextReplacement("2026-12-2")
    assertEquals("nothing moves while the user writes", 1, count("item_day"))
    rule.onNodeWithTag("item_day").performTextReplacement("2026-12-24")
    tap("item_save")
    tap("place_Dinosaur")

    tap("organizer_sort")
    work()

    waitUntil { says("4 files copied.") }
    assertTrue("2026-12-24_Dinosaur_Audio/roar.wav" in tree(target))
  }

  @Test
  fun `a private file is offered private places only, until the user says that it is none`() {
    takeDownloads()
    change("20270102 aflac claim.pdf")
    assertEquals(0, count("place_Dinosaur"))
    assertEquals(1, count("place_Medical"))

    tap("item_not_private")
    change("20270102 aflac claim.pdf")

    assertEquals(1, count("place_Dinosaur"))
  }

  @Test
  fun `a whole group goes somewhere else with two taps`() {
    File(downloads, "20270104 another song.wav").writeBytes(Samples.wav())
    takeDownloads()
    rule.onNode(hasTestTag("group_move") and hasAnyAncestor(hasTestTag("group_Inbox-to-check_Audio"))).performClick()
    tap("place_Crew-Golf")
    assertEquals(2, desk.plan().items.count { it.project == "Crew Golf" })
  }

  private fun Desk.plan() = (stage.value as Stage.Ready).plan

  @Test
  fun `moving says what it does, and can be undone`() {
    val before = tree(downloads)
    takeDownloads()
    tap("plan_move")
    assertEquals(1, count("plan_move_note"))
    rule.onNodeWithTag("organizer_sort").assertTextContains("SORT NOW: MOVE 4 FILES")
    tap("organizer_sort")
    work()
    waitUntil { says("4 files moved.") }
    assertEquals(emptySet<String>(), tree(downloads))

    tap("organizer_undo")
    assertEquals("the first tap only asks", null, shadowOf(context).nextStartedService)
    tap("organizer_undo_yes")
    work()

    waitUntil { says("4 files put back.") }
    assertEquals(before, tree(downloads))
    assertEquals(emptySet<String>(), tree(target))
  }

  @Test
  fun `after copying, the originals go with two more taps`() {
    takeDownloads()
    tap("organizer_sort")
    work()
    tap("organizer_clear")
    assertEquals(4, tree(downloads).size)
    tap("organizer_clear_yes")
    work()
    waitUntil { tree(downloads).isEmpty() }
    assertEquals(4, tree(target).size)
  }

  @Test
  fun `without a folder nothing can be sorted, and the screen says what is missing`() {
    AllFiles.isAllowed = false
    val cloud = PhoneStorageTest.Cloud.add(context, File(context.cacheDir, "Sorted things").apply { mkdirs() })
    phone.files = listOf(Uri.parse("content://com.android.externalstorage.documents/document/1"))
    phone.folder = Uri.parse(cloud.tree)
    runBlocking { desk.read(listOf(File(downloads, "20270103 song.wav").path)) }
    open()
    rule.onNodeWithTag("organizer_sort").assertIsNotEnabled().assertTextContains("PICK A FOLDER FIRST")

    tap("organizer_pick_target")

    waitUntil { says("Sorted things.") }
    rule.onNodeWithTag("organizer_sort").assertIsEnabled()
    assertTrue("for good", context.contentResolver.persistedUriPermissions.any { it.uri == phone.folder && it.isWritePermission })
  }

  @Test
  fun `a sorting that was interrupted can go on`() {
    val songs = List(3) { File(downloads, "$it.wav").apply { writeBytes(Samples.wav()) } }
    val run = Run(target.path, isMove = false, 1_800_000_000_000, songs.map { Errand(it.path, it.name, it.length(), "Inbox-to-check_Audio", it.name) })
    runBlocking { Journal(context).open(run)!!.close() }
    open()
    waitUntil { says("0 of 3 files are done. Nothing is lost.") }

    tap("organizer_go_on")
    work()

    waitUntil { says("3 files copied.") }
    assertEquals(3, tree(target).size)
  }

  /** It took minutes to read all the files. */
  @Test
  fun `leaving the screen keeps the plan, and throwing it away takes two taps`() {
    takeDownloads()
    tap("organizer_back")
    assertTrue(isClosed)
    assertEquals(4, desk.plan().items.size)

    tap("plan_away")
    assertEquals(4, desk.plan().items.size)
    tap("plan_away_yes")

    assertEquals(0, count("plan_count"))
    assertEquals(4, tree(downloads).size)
  }

  // --- Quarantine ---

  @Test
  fun `a file with a secret is locked up, and its original goes with two taps`() {
    val key = File(downloads, "notes.txt").apply { writeText("pst_abcdefgh12345") }
    takeDownloads()
    assertTrue(says("SECRETS: 1 FILE"))
    assertTrue(says("It holds a secret key."))
    tap("organizer_sort")
    work()
    waitUntil { count("quarantine") == 1 }
    assertTrue(key.exists())

    tap("quarantine_original")
    assertTrue(key.exists())
    tap("quarantine_original_yes")

    waitUntil { !key.exists() && count("quarantine_original") == 0 }
  }

  @Test
  fun `a locked file can be taken out again or deleted`() {
    val (a, b) = List(2) { File(downloads, "$it.txt").apply { writeText("pst_abcdefgh1234$it") } }
    runBlocking { for (file in listOf(a, b)) desk.quarantine.lock(file.path, file.name, Secrets.KEY) }
    val cloud = PhoneStorageTest.Cloud.add(context, File(context.cacheDir, "cloud").apply { mkdirs() })
    val out = File(cloud.root, "out.txt").apply { createNewFile() }
    phone.place = Uri.parse(cloud.rootAddress + "%2Fout.txt")
    open()
    tap("quarantine_restore")
    waitUntil { out.readText() == "pst_abcdefgh12341" && runBlocking { desk.quarantine.all.first() }.size == 1 }

    tap("quarantine_delete")
    assertEquals(1, runBlocking { desk.quarantine.all.first() }.size)
    tap("quarantine_delete_yes")

    waitUntil { count("quarantine") == 0 }
  }

  @Test
  fun `what is no secret goes the ordinary way`() {
    File(downloads, "notes.txt").writeText("pst_abcdefgh12345")
    takeDownloads()
    tap("plan_no_secret")
    assertEquals(0, count("plan_secrets"))
    assertEquals(5, desk.plan().chosen.size)
  }

  // --- Projects ---

  @Test
  fun `a project is made, changed and deleted`() {
    open()
    tap("project_new")
    rule.onNodeWithTag("project_name").performTextReplacement("Medical")
    rule.onNodeWithTag("project_words").performTextReplacement("tomato, bean")
    tap("project_save")
    waitUntil { says("You already have a project with that name.") }
    rule.onNodeWithTag("project_name").performTextReplacement("Garden")
    tap("project_save")
    waitUntil { count("project_Garden") == 1 }
    assertEquals(listOf("tomato", "bean"), runBlocking { desk.projects.now() }.last().words)

    tap("project_Garden")
    tap("project_private")
    tap("project_save")
    waitUntil { runBlocking { desk.projects.now() }.last().isSensitive && count("project_name") == 0 }

    tap("project_Garden")
    tap("project_delete")
    tap("project_delete_yes")
    waitUntil { count("project_Garden") == 0 }
  }

  // --- Sending ---

  @Test
  fun `a finished folder goes to the drive as one zip`() {
    File(target, "2027-01-03_Medical_Documents").apply { mkdirs() }.let { File(it, "a.txt").writeText("x") }
    open()
    tap("send_2027-01-03_Medical_Documents")
    assertEquals("it is private, and the screen says so", 1, count("send_private"))
    tap("send_zip")
    work()
    waitUntil { count("send_ready") == 1 }

    tap("send_to_ProtonDrive")

    val sent = shadowOf(context).nextStartedActivity.let { it.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: it }
    assertEquals("application/zip", sent.type)
    assertEquals("2027-01-03_Medical_Documents.zip", sent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!.lastPathSegment)
    assertTrue(sent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  // --- Large letters on a narrow phone ---

  @Test
  @Config(fontScale = 2f, qualifiers = "w320dp-h12000dp-xhdpi")
  fun `nothing is cut off with letters of double size on a narrow phone`() {
    File(downloads, "notes.txt").writeText("pst_abcdefgh12345")
    File(target, "2027-01-03_Blood-Eagle-Viking_Screenshots").apply { mkdirs() }.let { File(it, "a.txt").writeText("x") }
    open()
    waitUntil { count("send_2027-01-03_Blood-Eagle-Viking_Screenshots") == 1 }
    tap("send_2027-01-03_Blood-Eagle-Viking_Screenshots")
    tap("project_Blood-Eagle-Viking")
    checkTexts("the first page")
    tap("organizer_downloads")
    work()
    waitUntil { count("plan_count") == 1 }
    tap("plan_move")
    change("20270102 aflac claim.pdf")
    checkTexts("the plan")
    tap("organizer_sort")
    work()
    waitUntil { count("organizer_summary") == 1 }
    tap("organizer_undo")
    waitUntil { count("quarantine") == 1 }
    checkTexts("the end")
  }

  private fun checkTexts(screen: String) {
    val width = rule.activity.resources.displayMetrics.widthPixels
    val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and !hasSetTextAction() and !hasText(""), useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue(nodes.size > 10)
    val bad = nodes.mapNotNull { node ->
      val results = mutableListOf<TextLayoutResult>()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
      val layout = results.singleOrNull() ?: return@mapNotNull null
      val box = node.boundsInRoot
      when {
        layout.didOverflowHeight || (0 until layout.lineCount).any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1 } -> "is cut off"
        box.left < 0 || box.right > width -> "sticks out"
        else -> null
      }?.let { "$screen: ${layout.layoutInput.text} $it" }
    }
    assertEquals("", bad.joinToString("\n"))
  }
}
