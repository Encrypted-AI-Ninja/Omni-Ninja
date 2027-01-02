package com.example.mail

import android.app.Application
import android.app.PendingIntent
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.FakeBrain
import com.example.FilePicker
import com.example.PhoneKeyStore
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.Saved
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.grab.Catches
import com.example.grab.TextReader
import com.example.ui.GhostTips
import com.example.ui.Look
import com.example.ui.Wear
import com.example.ui.theme.MyApplicationTheme
import com.example.voice.FakePhoneVoice
import com.example.voice.FakePlayer
import com.example.voice.Speaker
import com.example.voice.Voices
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class MailPageTest {
  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val cypher = FakeBrain("Gemini") { BrainReply.Answer(GOOD_ANSWER) }
  private val vector = FakeBrain("Vector") { BrainReply.Answer(GOOD_ANSWER) }
  private val google = FakeGmail()
  private val door = FakeDoor()
  private val voice = FakePhoneVoice()
  private val mail by lazy { MailViewModel(context, Brains(context, cypher, FakeBrain("Claude"), vector), Gmail(context, door, google.http)) }
  private var onPicture: String? = "Dear Sam, please sign page two of the claim."

  @Before
  fun setUp() {
    TextReader.use { onPicture }
    Voices.use(Voices(context, Speaker(context) { FakePlayer(it) }, voice))
    GhostTips.use(GhostTips(context))
  }

  @After
  fun tearDown() {
    FakePlayer.holds = false
    TextReader.use(null)
    Voices.use(null)
    GhostTips.use(null)
    Catches(context).dropAll()
  }

  // --- A screenshot ---

  @Test
  fun `from a screenshot to plain words, out loud and as a list`() {
    saveKeys()
    mail.desk.open(screenshot(context))
    show(isGmail = false)
    waitForText("please sign page two")

    tap("mail_brain_OpenAi")
    tap("mail_explain")
    waitForTag("mail_digest")
    assertEquals(0, cypher.asked.size)
    for (text in listOf("Your claim is open.", "Send page 2, signed.", "May 3, in five days", "LOOKS HONEST")) rule.onNodeWithText(text).assertExists()

    tap("mail_read_digest")
    rule.waitUntil(5_000) { voice.read.isNotEmpty() }
    assertTrue(voice.read.toString(), voice.read.first().startsWith("In short: Your claim is open."))

    tap("mail_copy")
    assertTrue("Sign page 2." in context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)

    rule.onAllNodesWithTag("mail_todo")[0].performScrollTo().performClick()
    tap("mail_keep")
    waitForText("KEPT")
    rule.setContent2(scrolls = true) { MailCard() }
    waitForText("FROM YOUR EMAILS")
    assertEquals(listOf(ToggleableState.On, ToggleableState.Off), rule.onAllNodesWithTag("mail_todo").fetchSemanticsNodes().map { it.config[SemanticsProperties.ToggleableState] })
    tap("mail_clear_done")
    waitUntil { rule.onAllNodesWithTag("mail_todo").fetchSemanticsNodes().size == 1 }
  }

  @Test
  fun `an endless email opens without a crash`() {
    mail.desk.open(Letter(from = "Shop", subject = "News", text = (1..8_000).joinToString("\n") { "Line $it" }))
    show(isGmail = false)
    tap("mail_show_all")
    waitForText("SHOW LESS")
    rule.onNodeWithText("Line 1").assertExists()
  }

  @Test
  fun `nothing is read out during a call, and the voice stops when the page is left`() {
    val audio = context.getSystemService(AudioManager::class.java)
    val owner = object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry(this)
    }
    mail.desk.open(Letter(text = "Dear Sam, please sign page two of the claim."))
    rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
    rule.setContent2(scrolls = false) { CompositionLocalProvider(LocalLifecycleOwner provides owner) { MailPage(mail, isGmail = false) {} } }

    audio.mode = AudioManager.MODE_IN_CALL
    tap("mail_read_words")
    waitForTag("mail_on_call")
    assertEquals(0, voice.read.size)

    audio.mode = AudioManager.MODE_NORMAL
    FakePlayer.holds = true
    tap("mail_read_words")
    waitForText("STOP READING")
    rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
    waitForText("READ IT TO ME")
  }

  @Test
  fun `a picture without words asks before it goes out`() {
    saveKeys()
    onPicture = ""
    mail.desk.open(screenshot(context))
    show(isGmail = false)
    waitForText(MailDesk.NO_WORDS)
    rule.onNodeWithTag("mail_explain").assertDoesNotExist()
    rule.onNodeWithText("the whole picture goes out", substring = true).assertExists()
    assertEquals(0, cypher.asked.size + vector.asked.size)

    tap("mail_send_picture")
    waitForTag("mail_digest")
    assertEquals("image/jpeg", (cypher.asked + vector.asked).single().file!!.type)
  }

  @Test
  fun `a scam comes with advice that no AI can leave out`() {
    saveKeys()
    cypher.respond = { BrainReply.Answer("<summary>Your account is locked. Tap https://evil.example/login</summary><scam>yes</scam><sign>It threatens you.</sign>") }
    mail.desk.open(Letter(text = "Your account is locked, click now"))
    show(isGmail = false)
    tap("mail_explain")
    waitForText("LOOKS LIKE A SCAM")

    rule.onNodeWithText(Digest.ADVICE).assertExists()
    rule.onNodeWithText("- It threatens you.").assertExists()
    rule.onNodeWithText("evil.example", substring = true).assertDoesNotExist()
  }

  @Test
  fun `without any key the page says where keys go`() {
    mail.desk.open(Letter(text = "Hello"))
    show(isGmail = false)
    waitForText("no key for an AI yet")
  }

  // --- The ways to get here ---

  @Test
  fun `the card takes a picked picture to the page`() {
    val picture = screenshot(context)
    rule.setContent2(FilePicker(picture), scrolls = true) { MailCard() }
    tap("mail_pick")

    val started = shadowOf(context).nextStartedActivity
    assertEquals(MailActivity::class.java.name, started.component!!.className)
    assertEquals(picture, IntentCompat.getParcelableExtra(started, Intent.EXTRA_STREAM, Uri::class.java))
  }

  @Test
  fun `the last snip is offered only when there is one`() {
    rule.setContent2(scrolls = true) { MailCard() }
    rule.onNodeWithTag("mail_snip").assertDoesNotExist()
    rule.onNodeWithTag("mail_snip_words").assertDoesNotExist()

    Catches(context).add("Dear Sam, here are some words.")
    waitForTag("mail_snip_words")
    tap("mail_snip_words")
    val started = shadowOf(context).nextStartedActivity
    ActivityScenario.launch<MailActivity>(started).use { screen -> waitUntil { screen.letter()?.text == "Dear Sam, here are some words." } }
  }

  @Test
  fun `another app shares a screenshot into the page`() {
    val picture = screenshot(context)
    val share = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, picture)
    assertTrue(context.packageManager.queryIntentActivities(Intent(share).setPackage(context.packageName), 0).any { it.activityInfo.name == MailActivity::class.java.name })

    ActivityScenario.launch<MailActivity>(share.setClass(context, MailActivity::class.java)).use { screen ->
      waitUntil { screen.letter() != null }
      screen.recreate()
      assertEquals("a turn of the phone keeps it", onPicture, screen.letter()!!.text)
    }
  }

  /** Every app may start this screen. Nobody gets a look at the app's own files that way. */
  @Test
  fun `an address of a file is not opened`() {
    val share = Intent(context, MailActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/data/secret.png"))
    ActivityScenario.launch<MailActivity>(share).use { screen -> screen.onActivity { assertTrue(it.desk().isEmpty && !it.desk().isLooking) } }
  }

  // --- Gmail ---

  @Test
  fun `the set-up shows what Google needs, and remembers the step`() {
    // The well-known SHA-1 of "abc".
    signAs("abc")
    show(isGmail = true)
    waitForText("Step 1 of 4")
    tap("gmail_step_next")
    waitForText("Step 2 of 4")
    rule.onNodeWithTag("gmail_package").assertExists()
    assertEquals(context.packageName, text("gmail_package"))
    assertEquals("A9:99:3E:36:47:06:81:6A:BA:3E:25:71:78:50:C2:6C:9C:D0:D8:9D", text("gmail_fingerprint"))
    tap("gmail_copy_package")
    assertEquals(context.packageName, context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
    tap("gmail_more")
    rule.onNodeWithText("after seven days the right ends", substring = true).assertExists()
    tap("gmail_step_next")
    tap("gmail_step_next")

    rule.setContent2(scrolls = true) { GmailSetup(mail.box) }
    rule.onNodeWithText("Step 4 of 4").assertExists()
    assertEquals(0, google.requests.size)
    assertEquals(emptyList<String>(), door.log)
  }

  @Test
  @Config(sdk = [26])
  fun `older phones know the fingerprint too`() {
    @Suppress("DEPRECATION")
    shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).signatures = arrayOf(Signature("abc".toByteArray()))

    assertEquals("A9:99:3E:36:47:06:81:6A:BA:3E:25:71:78:50:C2:6C:9C:D0:D8:9D", AppId.fingerprint(context))
  }

  @Test
  fun `connecting goes through Google's own window and then shows the emails`() {
    val window = PendingIntent.getActivity(context, 0, Intent("google"), PendingIntent.FLAG_IMMUTABLE)
    door.answer = { GoogleDoor.Answer.Asks(window) }
    google.count = 25
    Saved.number(context, "gmail_setup_step", 0).value = 3
    saveKeys()
    show(isGmail = true, GoogleWindow(ActivityResult(-1, Intent())))
    waitForTag("gmail_connect")
    tap("gmail_connect")
    waitForText("sam@mail.example")
    waitForText("Email 1")

    scrollTo("gmail_older")
    rule.onNodeWithTag("gmail_older").performClick()
    waitUntil { mail.box.mails?.size == 25 }

    rule.onNodeWithTag("gmail_list").performScrollToNode(hasText("Email 2"))
    rule.onNodeWithText("Email 2").performClick()
    waitForText("Words of email 2")
    tap("mail_explain")
    waitForTag("mail_digest")

    rule.onNodeWithTag("mail_back").performClick()
    waitForTag("gmail_list")
    assertNull(mail.desk.letter)
  }

  @Test
  fun `searching and disconnecting`() {
    runBlocking { Vault(context).write("gmail_address", "sam@mail.example") }
    show(isGmail = true)
    waitForText("Email 1")

    google.count = 0
    rule.onNodeWithTag("gmail_search_input").performTextInput("tax")
    rule.onNodeWithTag("gmail_search").performScrollTo().performClick()
    waitForText("I found nothing for \"tax\".")

    rule.onNodeWithTag("gmail_disconnect").performScrollTo().performClick()
    waitForText(Mailbox.GONE)
    waitForTag("gmail_setup")
    assertEquals("close sam@mail.example", door.log.last())
  }

  @Test
  fun `offline the page says why there is nothing`() {
    SavedSwitch.offlineMode(context).isOn = true
    runBlocking { Vault(context).write("gmail_address", "sam@mail.example") }
    show(isGmail = true)
    waitForText("Offline mode is on, so nothing was fetched")
    assertEquals(0, google.requests.size)
  }

  // --- Huge letters on a narrow phone ---

  @Test
  @Config(qualifiers = "w320dp-h12000dp-xhdpi", fontScale = 2f)
  fun `nothing of an email is cut off with huge letters`() {
    saveKeys()
    cypher.respond = { BrainReply.Answer("$GOOD_ANSWER<sign>Something looks odd about it.</sign>") }
    runBlocking { mail.todos.keep(listOf(Todo("Sign the claim form on page two", isDone = true))) }
    mail.desk.open(screenshot(context))
    show(isGmail = false)
    waitForText("please sign page two")
    tap("mail_explain")
    waitForTag("mail_digest")
    checkTexts("the email")

    Catches(context).add("Some words")
    rule.setContent2(scrolls = true) { MailCard() }
    waitForText("FROM YOUR EMAILS")
    checkTexts("the card")
  }

  @Test
  @Config(qualifiers = "w320dp-h12000dp-xhdpi", fontScale = 2f)
  fun `nothing of Gmail is cut off with huge letters`() {
    show(isGmail = true)
    waitForTag("gmail_more")
    tap("gmail_more")
    repeat(3) {
      checkTexts("step ${it + 1}")
      tap("gmail_step_next")
    }
    checkTexts("step 4")
    tap("gmail_connect")
    waitForText("Email 3")
    checkTexts("the list")
  }

  /** Every text is whole and inside the screen, and every button can be hit and has a name. */
  private fun checkTexts(where: String) {
    val width = rule.onAllNodes(SemanticsMatcher("root") { it.isRoot }).fetchSemanticsNodes().first().size.width
    val isText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    val bad = rule.onAllNodes(isText, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
      val layout = mutableListOf<TextLayoutResult>().also { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.singleOrNull() ?: return@mapNotNull null
      val text = layout.layoutInput.text.text
      when {
        layout.didOverflowHeight || layout.multiParagraph.maxIntrinsicWidth > 0 && layout.lineCount == 1 && layout.multiParagraph.maxIntrinsicWidth > layout.size.width + 1 -> "$text: cut off"
        node.boundsInRoot.left < 0 || node.boundsInRoot.right > width -> "$text: sticks out"
        else -> null
      }
    }
    assertEquals(where, emptyList<String>(), bad)
    val buttons = rule.onAllNodes(SemanticsMatcher("button") { it.config.getOrNull(SemanticsProperties.Role) in listOf(Role.Button, Role.Checkbox, Role.RadioButton) }).fetchSemanticsNodes()
    val small = buttons.filter { it.touchBoundsInRoot.height < 47 * 2 || (it.config.getOrNull(SemanticsProperties.Text) == null && it.config.getOrNull(SemanticsProperties.ContentDescription) == null) }
    assertEquals(where, emptyList<String>(), small.map { it.config.toString() })
  }

  // --- Tools ---

  /** Google's window, in which the user has already answered. */
  private class GoogleWindow(private val answer: ActivityResult) : ActivityResultRegistryOwner {
    override val activityResultRegistry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
        dispatchResult(requestCode, answer.resultCode, answer.data)
      }
    }
  }

  private fun show(isGmail: Boolean, owner: ActivityResultRegistryOwner = FilePicker()) = rule.setContent2(owner) { MailPage(mail, isGmail) {} }

  private var content by mutableStateOf<(@Composable () -> Unit)?>(null)

  /** Like setContent, but works more than once. */
  private fun ComposeContentTestRule.setContent2(owner: ActivityResultRegistryOwner = FilePicker(), scrolls: Boolean = false, new: @Composable () -> Unit) {
    val isFirst = content == null
    content = { Column(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier) { new() } }
    if (isFirst) setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { MyApplicationTheme { Wear(Look.Star) { content?.invoke() } } } }
    waitForIdle()
  }

  /** Gives the app a builder. The test phone knows none. */
  private fun signAs(certificate: String) {
    val signer = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(Signature(certificate.toByteArray()))) }
    shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).signingInfo = signer
  }

  private fun MailActivity.desk() = ViewModelProvider(this)[MailViewModel::class.java].desk

  private fun ActivityScenario<MailActivity>.letter(): Letter? {
    var letter: Letter? = null
    onActivity { letter = it.desk().letter }
    return letter
  }

  private fun saveKeys() = runBlocking {
    assertNull(BrainKey(context, Brain.Gemini).save("AIza-test-key"))
    assertNull(BrainKey(context, Brain.OpenAi).save("sk-proj-test-key"))
  }

  private fun text(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].single().text

  private fun tap(tag: String) {
    waitForTag(tag)
    rule.onNodeWithTag(tag).performScrollTo().performClick()
    rule.waitForIdle()
  }

  private fun scrollTo(tag: String) = rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag(tag))

  private fun waitForTag(tag: String) = rule.waitUntil("$tag to show", 8_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

  private fun waitForText(text: String) = rule.waitUntil("\"$text\" to show", 8_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

  private fun waitUntil(isTrue: () -> Boolean) = rule.waitUntil(8_000) {
    shadowOf(Looper.getMainLooper()).idle()
    isTrue()
  }
}
