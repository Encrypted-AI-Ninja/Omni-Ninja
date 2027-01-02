package com.example.claims

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.FilePicker
import com.example.PhoneKeyStore
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A narrow phone with the largest letters, which is how somebody with tired eyes uses it. Extra tall, so that nothing has to scroll. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h9000dp-xhdpi", fontScale = 2f, sdk = [36])
class LifePagesTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val gemini = FakeBrain("Gemini")
  private val claude = FakeBrain("Claude")
  private val model = LifeModel(application, Brains(application, gemini, claude, FakeBrain("Vector")))
  private val today = Day.today()
  private var isClosed = false

  @Before fun setUp() = shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

  /** What this page still works on in the background must not reach into the next test. */
  @After fun end() = model.viewModelScope.cancel()

  private fun open(page: LifePage, id: String? = null, vararg files: Uri?) {
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides FilePicker(*files)) {
        MyApplicationTheme { LifePages(model, Place(page, id)) { isClosed = true } }
      }
    }
  }

  private fun waitUntil(what: String, isDone: () -> Boolean) = try {
    rule.waitUntil(15_000) {
      shadowOf(Looper.getMainLooper()).idle()
      isDone()
    }
  } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
    throw AssertionError("waited in vain for $what. On the screen: ${texts()}", e)
  }

  private fun texts() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString("") }

  private fun waitFor(text: String) = waitUntil(text) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

  private fun tap(tag: String) {
    waitUntil(tag) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    rule.onAllNodesWithTag(tag).onFirst().performClick()
    rule.waitForIdle()
  }

  private fun type(tag: String, text: String) {
    waitUntil(tag) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag(tag).performTextClearance()
    rule.onNodeWithTag(tag).performTextInput(text)
  }

  private fun entries() = runBlocking { Ledger(application).months.first() }.flatMap { it.entries }
  private fun bills() = runBlocking { Bills(application).all.first() }
  private fun claims() = runBlocking { Claims(application).all.first() }
  private fun calls() = runBlocking { Calls(application).all.first() }

  // --- Money ---

  @Test
  fun `a payment is written down, found again, changed and deleted`() {
    open(LifePage.Money)
    waitFor("Nothing here yet")
    tap("money_add")
    checkPage("new payment")
    type("entry_amount", "45 dollars and 20 cents")
    type("entry_what", "City Gym")
    type("entry_day", "yesterday")
    tap("entry_save")

    waitFor("$45.20 out")
    checkPage("money")
    assertEquals(listOf("City Gym", -4_520L, today - 1, Kind.Bill), entries().single().run { listOf(what, cents, day, kind) })

    tap("entry")
    waitFor("From: You")
    checkPage("payment")
    tap("entry_way_1")
    tap("entry_save")
    waitFor("$45.20 in")
    assertEquals(4_520L, entries().single().cents)

    tap("entry")
    tap("entry_delete")
    assertEquals("deletes without asking", 1, entries().size)
    tap("entry_delete_yes")
    waitFor("Nothing here yet")
    assertEquals(0, entries().size)
  }

  @Test
  fun `a payment without an amount or with a day that is none can't be saved`() {
    open(LifePage.Entry)
    waitFor("NEW PAYMENT")
    fun canSave() = SemanticsProperties.Disabled !in rule.onNodeWithTag("entry_save").fetchSemanticsNode().config
    assertEquals(false, canSave())
    type("entry_amount", "45")
    assertEquals(true, canSave())
    type("entry_day", "someday")
    assertEquals(false, canSave())
    waitFor("I don't know that day")
  }

  private val csv = "Date,Description,Amount\n03/25/2025,CITY GYM WITH A VERY LONG NAME THAT GOES ON AND ON,-45.00\n03/26/2025,PAYROLL,\"1,900.00\"\n,Total,855.00\n"

  private fun file(content: String): Uri = Uri.parse("content://bank/statement").also { shadowOf(application.contentResolver).registerInputStreamSupplier(it) { content.byteInputStream() } }

  @Test
  fun `a statement is brought in, checked, corrected and saved`() {
    open(LifePage.Money, null, file(csv))
    tap("money_import")
    checkPage("before a statement")
    tap("import_pick")
    waitFor("I found 2 payments")
    checkPage("check of a statement")
    tap("column_what")
    checkPage("correction of a column")
    tap("column_what")
    tap("line_1")
    tap("turn_0")
    waitFor("$45.00 in")
    tap("import_save")

    waitFor("One payment was added")
    checkPage("after a statement")
    assertEquals(listOf(4_500L), entries().map { it.cents })
    tap("import_close")
    waitFor("MY MONEY")
  }

  @Test
  fun `what was confirmed from a notification is not counted twice by the statement`() {
    runBlocking { Ledger(application).addAnyway(Found(Day.of(2026, 3, 24)!!, "To City Gym", -4_500), Kind.Other, "Bank", isChecked = true) }
    val file = Uri.parse("content://bank/statement")
    shadowOf(application.contentResolver).registerInputStreamSupplier(file) { "Date,Description,Amount\n03/25/2026,CITY GYM,-45.00\n03/26/2026,PAYROLL,900.00\n".byteInputStream() }
    open(LifePage.Import, null, file)
    tap("import_pick")

    waitFor("You have this one already: To City Gym")
    checkPage("twins")
    tap("import_save")
    waitUntil("the new one") { entries().size == 2 }
    assertEquals(setOf("To City Gym", "PAYROLL"), entries().map { it.what }.toSet())
  }

  @Test
  fun `search and kinds narrow the list and add it up`() {
    runBlocking { Ledger(application).add(listOf(Found(today, "City Gym", -4_500), Found(today - 40, "Pharmacy", -1_250), Found(today, "PAYROLL", 90_000)), "x") }
    open(LifePage.Money)
    waitFor("$900.00 came in. $45.00 went out.")

    type("money_search", "gym")
    waitFor("1 found")
    waitFor("Together $0.00 in and $45.00 out.")
    checkPage("search")
    rule.onNodeWithTag("money_search").performTextClearance()
    tap("money_kind_${1 + Kind.Medical.ordinal}")
    waitFor("Together $0.00 in and $12.50 out.")
  }

  @Test
  fun `five thousand payments open and can be searched without a long wait`() {
    runBlocking { Ledger(application).add(List(5_000) { Found(today - it / 5, "Shop number $it", -(it + 1L)) }, "x") }
    val begin = System.nanoTime()
    open(LifePage.Money)
    waitFor("Shop number 0")
    type("money_search", "4321")
    waitFor("1 found")
    val took = (System.nanoTime() - begin) / 1_000_000
    assertTrue("took $took ms", took < 15_000)
  }

  @Test
  fun `a payment from a notification counts after a tap`() {
    runBlocking {
      Ledger(application).addAnyway(Found(today, "From Alex", 12_000), Kind.Other, "Pay app", isChecked = false)
      Ledger(application).add(listOf(Found(today, "ZELLE ALEX", 12_000)), "may.csv")
    }
    open(LifePage.Money)
    waitFor("PLEASE CHECK: 1")
    waitFor("Probably it is the same payment")
    waitFor("$120.00 came in")
    checkPage("please check")

    tap("check_yes")

    waitFor("$240.00 came in")
    assertTrue(entries().all { it.isChecked })
  }

  @Test
  fun `the list goes into a file that the user picks, and can be deleted after a question`() {
    val out = ByteArrayOutputStream()
    val place = Uri.parse("content://downloads/money.csv").also { shadowOf(application.contentResolver).registerOutputStreamSupplier(it) { out } }
    runBlocking { Ledger(application).add(listOf(Found(today, "City Gym", -4_500)), "x") }
    open(LifePage.Money, null, place)

    tap("money_export")
    waitFor("The file is saved")
    assertTrue(out.toString(), "City Gym,Bill,-45.00" in out.toString())

    tap("money_clear")
    checkPage("question before deleting")
    tap("money_clear_no")
    assertEquals(1, entries().size)
    tap("money_clear")
    tap("money_clear_yes")
    waitFor("Nothing here yet")
  }

  @Test
  fun `listening is off at first, and the user ticks the apps`() {
    runBlocking { PaymentApps(application).offer("com.example.pay") }
    open(LifePage.Listening)
    waitFor("Listen for payments")
    assertEquals(0, rule.onAllNodesWithTag("app_com.example.pay").fetchSemanticsNodes().size)

    tap("switch_hear_payments")
    waitFor("Android has to allow it")
    checkPage("listening")
    tap("app_com.example.pay")

    waitUntil("the tick") { runBlocking { PaymentApps(application).all.first() } == mapOf("com.example.pay" to true) }
    assertTrue(Payments.switch(application).isOn)
    Payments.wipe(application)
  }

  // --- Bills ---

  @Test
  fun `a bill is written down, paid and deleted`() {
    open(LifePage.Bills)
    waitFor("No bills yet")
    tap("bill_add")
    checkPage("new bill")
    type("bill_name", "Power")
    type("bill_amount", "120.33")
    type("bill_day", "tomorrow")
    tap("bill_before_4")
    tap("bill_save")

    waitFor("Due tomorrow")
    checkPage("bills")
    assertEquals(Bill(bills().single().id, "Power", 12_033, Rhythm.Month, today + 1, daysBefore = 14), bills().single())
    tap("bill_paid")
    waitFor("Power is paid.")
    assertEquals(today + 1, bills().single().paid)

    tap("bill_change")
    checkPage("bill")
    tap("bill_delete")
    tap("bill_delete_yes")
    waitFor("No bills yet")
  }

  @Test
  fun `a missed bill asks whether it is paid`() {
    runBlocking { Bills(application).save(Bill("a", "Rent", 90_000, Rhythm.Month, today - 1)) }
    open(LifePage.Bills, "a")
    waitFor("Was due yesterday. Did you pay it?")
    checkPage("missed bill")

    tap("bill_paid")

    waitUntil("the next month") { rule.onAllNodes(hasText("Did you pay it?", substring = true)).fetchSemanticsNodes().isEmpty() }
    assertEquals(today - 1, bills().single().paid)
  }

  @Test
  fun `what comes every month is offered, and refused once for all`() {
    runBlocking { Ledger(application).add(listOf(65, 35, 5).map { Found(today - it, "CITY GYM", -4_500) } + listOf(66, 36, 6).map { Found(today - it, "TV", -999) }, "x") }
    open(LifePage.Bills)
    waitFor("ARE THESE BILLS, TOO?")
    checkPage("offers")

    tap("offer_no")
    waitUntil("one offer less") { rule.onAllNodesWithTag("offer_no").fetchSemanticsNodes().size == 1 }
    tap("offer_yes")

    // The day on the bank's list is not the day it is due, so the user is asked for that one.
    waitFor("Your bank took it on")
    checkPage("offer")
    assertEquals(0, bills().size)
    rule.onNodeWithTag("bill_save").assertIsNotEnabled()
    type("bill_day", (today + 5).short)
    tap("bill_save")
    waitUntil("the bill") { bills().size == 1 }
    assertEquals("Tv" to today + 5, bills().single().let { it.name to it.first })
  }

  /** The app can stay open for days. */
  @Test
  fun `the day goes on while a page is open`() {
    val zone = TimeZone.getDefault()
    val owner = object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry(this)
    }
    var shown: Day? = null
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"))
      rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
      rule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { shown = rememberToday() } }
      val before = Day.today()
      waitUntil("the first day") { shown == before }

      rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
      TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT-14"))
      assertTrue(Day.today() > before)
      rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
      waitUntil("the next day") { shown == Day.today() }
    } finally {
      TimeZone.setDefault(zone)
    }
  }

  @Test
  fun `without the permission for notifications the page says so`() {
    shadowOf(application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    runBlocking { Bills(application).save(Bill("a", "Rent", 90_000, Rhythm.Month, today + 9)) }
    open(LifePage.Bills)

    waitFor("Android does not let me show you reminders yet")
    checkPage("bills without permission")
  }

  // --- Claims ---

  @Test
  fun `a claim with Social Security is started, and after the letter the last day is worked out from its date`() {
    open(LifePage.Claims)
    waitFor("No claims yet")
    tap("claim_add")
    checkPage("new claim")
    tap("template_SocialSecurity")
    type("claim_name", "SSDI")
    tap("claim_start")
    waitFor("Collect what they ask for")
    checkPage("claim")

    val letter = claims().single().steps.indexOfFirst { it.key == "letter" }
    rule.onAllNodesWithTag("step")[letter].performClick()
    waitFor("UNTIL WHEN?")
    checkPage("question for the date on the letter")
    type("letter_date", "yesterday")
    waitFor("Send it by ${(today + 59).long}.")
    waitFor("If your letter names a day, that one counts")
    checkPage("last day for the appeal")
    tap("last_day_take")

    waitFor("in 59 days")
    assertEquals(today + 59, claims().single().steps.single { it.after != null }.day)
    tap("life_back")
    waitFor("MY CLAIMS")
    checkPage("claims")
    tap("life_back")
    assertTrue(isClosed)
  }

  @Test
  fun `status, number, steps, notes and history of a claim can be changed`() {
    runBlocking { Claims(application).save(ClaimTemplate.Empty.claim("My back", today).copy(id = "c")) }
    open(LifePage.Claims, "c")
    waitFor("WHERE IT STANDS")
    tap("status_change")
    checkPage("status")
    tap("status_Denied")
    tap("contact_edit")
    checkPage("contact")
    tap("office_1")
    type("contact_number", "AB-123")
    type("contact_phone", "555 0100")
    tap("contact_save")
    waitFor("Claim number: AB-123")
    tap("step_add")
    checkPage("new step")
    type("step_name", "Send the appeal")
    type("step_day", "in 9 days")
    tap("step_save")
    waitFor("in 9 days.")
    type("event_text", "Maria called me")
    tap("event_add")
    waitFor("Maria called me")
    type("claim_notes", "Her line is open until five")
    tap("notes_save")

    waitUntil("the notes") { claims().single().notes.isNotEmpty() }
    val claim = claims().single()
    assertEquals(listOf(Status.Denied, "Travelers", "AB-123", "555 0100", "Her line is open until five"), listOf(claim.status, claim.office, claim.number, claim.phone, claim.notes))
    assertEquals(listOf("Send the appeal" to today + 9), claim.steps.map { it.name to it.day })
    assertEquals(listOf("Claim begun", "Now: Denied", "Maria called me"), claim.history.map { it.text })

    tap("claim_call")
    val call = shadowOf(application).nextStartedActivity
    assertEquals("calls by itself", Intent.ACTION_DIAL, call.action)
    assertEquals("tel:555%200100", call.dataString)
  }

  @Test
  fun `a claim that is gone says so, and deleting one asks first`() {
    runBlocking { Claims(application).save(ClaimTemplate.Empty.claim("My back", today).copy(id = "c")) }
    open(LifePage.Claims, "c")
    tap("claim_delete")
    assertEquals(1, claims().size)
    tap("claim_delete_yes")

    waitFor("No claims yet")
  }

  // --- Calls ---

  private fun copy(text: String) = application.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("x", text))

  @Test
  fun `a pasted call is read by the chosen brain, and its deadline goes into the claim`() {
    runBlocking {
      BrainKey(application, Brain.Gemini).save("AIza-test")
      BrainKey(application, Brain.Claude).save("sk-ant-test")
      Claims(application).save(ClaimTemplate.Empty.claim("My back", today).copy(id = "c"))
    }
    claude.respond = { BrainReply.Answer("WHO: Maria\nDEADLINE: ${today + 9} | Send the doctor's form\nPROMISE: - | Call back\nTODO: - | Ask the doctor\nNUMBER: claim 77") }
    copy("This is Maria from the claims office.\nSend the form in nine days.")
    open(LifePage.Calls)
    waitFor("No calls yet")
    tap("call_help")
    checkPage("help for calls")
    tap("call_paste")
    waitFor("Shall an AI look")
    assertEquals("sent without a tap", 0, gemini.asked.size + claude.asked.size)
    waitUntil("the brains") { rule.onAllNodesWithTag("call_brain_2").fetchSemanticsNodes().isNotEmpty() }
    checkPage("call")
    tap("call_brain_2")
    tap("call_read")

    waitFor("WHAT SUGARTAINT FOUND")
    checkPage("findings")
    assertEquals(0, gemini.asked.size)
    tap("add_deadline_0")
    waitFor("It is in your claim now.")
    tap("add_promise_0")
    waitUntil("both steps") { claims().single().steps.size == 2 }

    assertEquals(listOf("Send the doctor's form" to today + 9, "They promised: Call back" to null), claims().single().steps.map { it.name to it.day })
    assertEquals("c", calls().single().claim)
  }

  @Test
  fun `another day for the call takes away what was counted from the wrong one`() {
    val note = CallNote.make("This is Maria. Send the form by Friday.", "Maria", today)!!
    runBlocking {
      Calls(application).add(note)
      Calls(application).change(note.id) { it.copy(findings = Findings.of("DEADLINE: ${today + 3} | Send the form", "Cypher", today)) }
    }
    open(LifePage.Call, note.id)
    tap("call_day_edit")
    waitFor("counted from the other day")
    type("call_day", (today - 7).short)
    tap("call_day_save")

    waitUntil("the new day") { calls().single().day == today - 7 }
    assertNull(calls().single().findings)
  }

  @Test
  fun `a problem with the AI is told, and the call stays`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test") }
    gemini.respond = { BrainReply.Problem("The AI is asleep.") }
    copy("Hello there")
    open(LifePage.Calls)
    tap("call_paste")
    tap("call_read")

    waitFor("The AI is asleep.")
    assertNull(calls().single().findings)
  }

  @Test
  fun `an empty clipboard says what to do`() {
    open(LifePage.Calls)
    tap("call_paste")

    waitFor("Copy it first")
    assertEquals(0, calls().size)
  }

  @Test
  fun `a shared text is kept only after a tap, and then opens`() {
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Hello from a call").putExtra(Intent.EXTRA_SUBJECT, "Call with Maria")
    rule.setContent { MyApplicationTheme { SharePage(model, share) { isClosed = true } } }
    waitFor("Hello from a call")
    checkPage("share")
    assertEquals(0, calls().size)

    tap("share_keep")

    waitUntil("the end") { isClosed }
    assertEquals("Call with Maria", calls().single().title)
    val next = shadowOf(application).nextStartedActivity
    assertEquals(Place(LifePage.Calls, calls().single().id), LifeActivity.placeIn(next))
  }

  @Test
  fun `a shared file is read, and one without a text says so`() {
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, file("Hello from a file"))
    rule.setContent { MyApplicationTheme { SharePage(model, share) { } } }

    waitFor("Hello from a file")
  }

  @Test
  fun `nothing shared says so`() {
    rule.setContent { MyApplicationTheme { SharePage(model, Intent(Intent.ACTION_SEND)) { } } }

    waitFor("There is no text in what you sent me")
  }

  // --- The cards on the tabs ---

  @Test
  fun `the cards show what is real, and the other cards say that they are not`() {
    runBlocking {
      Ledger(application).add(listOf(Found(today, "City Gym", -4_500)), "x")
      Bills(application).save(Bill("a", "Rent", 90_000, Rhythm.Month, today + 2))
      Claims(application).save(ClaimTemplate.Empty.claim("My back", today).with(Step("s", "Send the form", today + 9)))
    }
    rule.setContent { MyApplicationTheme { CompanionApp() } }
    rule.onNodeWithTag("btn_call_consent", useUnmergedTree = true).assertDoesNotExist()
    rule.onNode(hasText("Vault")).performClick()

    waitFor("$0.00 came in, $45.00 went out.")
    waitFor("Rent: $900.00")
    waitFor("Next: Send the form.")
    waitFor("No bank is connected to this app.")
    waitFor("This is not the real price")
    checkPage("Vault tab")
    val all = texts().joinToString("\n")
    for (untrue in listOf("SNIPER", "banking APIs", "Real-time", "Yield", "FROZEN", "Proton VPN Premium")) assertTrue(untrue, untrue !in all)

    tap("card_bills")
    assertEquals(Place(LifePage.Bills), LifeActivity.placeIn(shadowOf(application).nextStartedActivity))
    rule.onNode(hasText("Ops")).performClick()
    waitFor("CALL NOTES")
    waitFor("its notes are made up")
  }

  @Test
  fun `a place survives as text`() {
    for (place in listOf(Place(LifePage.Money), Place(LifePage.Claim, "a-b|c"))) assertEquals(place, Place.of(place.toString()))
    assertNull(Place.of("Nowhere"))
    assertEquals("an odd intent leads to the money", Place(LifePage.Money), LifeActivity.placeIn(Intent().putExtra("page", "x")))
  }

  /** No text is cut off, nothing sticks out of its button, and every control is large enough for a thumb. */
  private fun checkPage(page: String) {
    rule.waitForIdle()
    val troubles = mutableListOf<String>()
    val width = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.TestTag)).fetchSemanticsNodes().first().root!!.semanticsOwner.rootSemanticsNode.size.width
    for (node in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
      val layout = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.singleOrNull() ?: continue
      val text = layout.layoutInput.text.take(40)
      if (layout.didOverflowHeight || layout.multiParagraph.maxIntrinsicWidth > layout.size.width && layout.lineCount == 1 && SemanticsActions.SetText !in node.config) troubles += "$text is cut off"
      if (node.boundsInRoot.right > width + 1 || node.boundsInRoot.left < -1) troubles += "$text leaves the screen"
      val control = generateSequence(node.parent) { it.parent }.firstOrNull { it.isControl }
      if (control != null && (node.boundsInRoot.right > control.boundsInRoot.right + 1 || node.boundsInRoot.bottom > control.boundsInRoot.bottom + 1)) troubles += "$text sticks out"
    }
    for (node in rule.onAllNodes(SemanticsMatcher("is a control") { it.isControl }).fetchSemanticsNodes()) {
      val height = node.touchBoundsInRoot.height / node.layoutInfo.density.density
      if (height < 47.5f) troubles += "${node.config.getOrNull(SemanticsProperties.TestTag)} is only $height high"
    }
    assertEquals(page, "", troubles.joinToString("\n"))
  }

  private val SemanticsNode.isControl get() = config.getOrNull(SemanticsProperties.Role) in listOf(Role.Button, Role.Checkbox, Role.RadioButton, Role.Switch)
}
