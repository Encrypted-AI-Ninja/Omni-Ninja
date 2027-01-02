package com.example.ime

import android.app.Application
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.example.QuietMainThread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Types into a real text field. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TypistTest {

  @get:Rule val quietMainThread = QuietMainThread()

  private val field = EditText(ApplicationProvider.getApplicationContext<Application>())
  private var settings = KeyboardSettings()
  private val spelling = FakeSpelling()
  private var time = 10_000L
  private lateinit var typist: Typist

  private val text
    get() = field.text.toString()

  // --- Letters and capitals ---

  @Test
  fun `letters arrive in the field in the order they were typed`() {
    open(PLAIN)

    write("hello world")

    assertEquals("hello world", text)
  }

  @Test
  fun `text goes in where the cursor is`() {
    open(PLAIN, "ac")
    moveCursor(1)

    write("b")

    assertEquals("abc", text)
  }

  @Test
  fun `typing over a selection replaces it, and undo brings it back`() {
    open(PLAIN, "I like cats")
    moveCursor(7, 11)

    write("dogs")
    assertEquals("I like dogs", text)

    typist.undo()
    assertEquals("I like cats", text)
  }

  @Test
  fun `a letter between two quick taps on shift makes two capitals, not caps lock`() {
    open(PLAIN)

    tapShift()
    typist.type("a")
    tapShift(after = 200)
    write("bc")

    assertEquals("ABc", text)
  }

  @Test
  fun `shift makes one capital, a double tap keeps them coming until the next tap`() {
    open(PLAIN)

    tapShift()
    write("ab")
    tapShift()
    tapShift(after = 200)
    write("cd")
    tapShift(after = 2_000)
    write("e")

    assertEquals("AbCDe", text)
  }

  @Test
  fun `two slow taps on shift change nothing`() {
    open(PLAIN)

    tapShift()
    tapShift(after = 1_500)
    write("a")

    assertEquals("a", text)
  }

  @Test
  fun `sentences start with a capital`() {
    open(SENTENCES)

    write("hi there. how are you? ok")

    assertEquals("Hi there. How are you? Ok", text)
  }

  @Test
  fun `tapping shift at the start of a sentence gives a small letter`() {
    open(SENTENCES)
    assertEquals(Shift.Once, typist.shift)

    tapShift()
    write("iPhone".lowercase())

    assertEquals("iphone", text)
  }

  @Test
  fun `no automatic capitals when they are switched off, or in an e-mail field`() {
    settings = settings.copy(autoCapitals = false)
    open(SENTENCES)
    write("hi")
    assertEquals("hi", text)

    settings = KeyboardSettings()
    open(TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
    write("josh")
    assertEquals("josh", text)
  }

  @Test
  fun `capitals follow the cursor to the start of another sentence`() {
    open(SENTENCES, "One. two")
    assertEquals(Shift.Off, typist.shift)

    moveCursor(5)
    assertEquals(Shift.Once, typist.shift)

    moveCursor(6)
    assertEquals(Shift.Off, typist.shift)
  }

  /** The phone reports the cursor a moment after the letters. By then more letters are typed. */
  @Test
  fun `late reports about the cursor do not undo a tap on shift`() {
    open(SENTENCES)
    listOf("a", "b", "c").forEach { typist.type(it) }
    typist.tapShift()

    (1..3).forEach { typist.cursorReported(it, it) }
    settle()
    write("d")

    assertEquals("AbcD", text)
  }

  // --- Backspace ---

  @Test
  fun `one backspace removes one whole picture`() {
    val pictures =
      listOf("😂", "❤️", "👍🏽", "👨‍👩‍👧‍👦", "🇺🇸", "1️⃣", "🏴‍☠️", "é", "e\u0301", "🥷🏿", "a")

    for (picture in pictures) {
      open(PLAIN, "ok$picture")
      typist.backspace()
      assertEquals("backspace after $picture", "ok", text)
    }
  }

  @Test
  fun `flags are removed one at a time`() {
    open(PLAIN, "🇺🇸🇯🇵🇺🇸")

    typist.backspace()

    assertEquals("🇺🇸🇯🇵", text)
  }

  @Test
  fun `backspace on a selection removes the selection and nothing else`() {
    open(PLAIN, "I like cats")
    moveCursor(2, 7)

    typist.backspace()

    assertEquals("I cats", text)
  }

  @Test
  fun `backspace in an empty field is passed on, because some apps close the field then`() {
    open(PLAIN)

    typist.backspace()

    assertEquals(listOf(KeyEvent.KEYCODE_DEL), connectionKeys)
  }

  @Test
  fun `deleting a word takes the spaces behind it too`() {
    open(PLAIN, "I like  cats  ")

    typist.deleteWord()
    assertEquals("I like  ", text)
    typist.deleteWord()
    assertEquals("I ", text)
    typist.deleteWord()
    typist.deleteWord()
    assertEquals("", text)
  }

  // --- Enter ---

  @Test
  fun `enter does what the field asks for`() {
    val actions = mutableListOf<Int>()
    open(PLAIN, options = EditorInfo.IME_ACTION_SEARCH)
    field.setOnEditorActionListener { _, action, _ -> actions.add(action) }

    write("cats")
    typist.enter()

    assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH), actions)
    assertEquals("cats", text)
  }

  @Test
  fun `enter starts a new line in a big field, also when the field has a send button of its own`() {
    open(TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    write("a")
    typist.enter()
    write("b")
    assertEquals("a\nb", text)

    open(
      TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
      options = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
    )
    typist.enter()
    assertEquals("\n", text)
  }

  @Test
  fun `enter in a field that asks for nothing is passed on as a key`() {
    open(PLAIN, options = EditorInfo.IME_ACTION_NONE)

    typist.enter()

    assertEquals(listOf(KeyEvent.KEYCODE_ENTER), connectionKeys)
  }

  // --- Space ---

  @Test
  fun `two quick spaces end the sentence`() {
    settings = settings.copy(doubleSpacePeriod = true)
    open(SENTENCES, "Done")

    space()
    space(after = 250)
    write("next")

    assertEquals("Done. Next", text)
  }

  @Test
  fun `two spaces stay two spaces when they are slow, after a full stop, or switched off`() {
    settings = settings.copy(doubleSpacePeriod = true)
    open(PLAIN, "slow")
    space()
    space(after = 900)
    assertEquals("slow  ", text)

    open(PLAIN, "stop.")
    space()
    space(after = 250)
    assertEquals("stop.  ", text)

    settings = KeyboardSettings()
    open(PLAIN, "off")
    space()
    space(after = 250)
    assertEquals("off  ", text)
  }

  @Test
  fun `three quick spaces make one full stop`() {
    settings = settings.copy(doubleSpacePeriod = true)
    open(PLAIN, "Done")

    repeat(3) { space(after = 200) }

    assertEquals("Done.  ", text)
  }

  // --- Auto-correct ---

  @Test
  fun `a typo is corrected at the end of the word`() {
    settings = settings.copy(autoCorrect = true)
    spelling.corrections["teh"] = "the"
    open(PLAIN)

    write("teh cat, teh.")

    assertEquals("the cat, the.", text)
  }

  @Test
  fun `backspace right after a correction brings the own word back for good`() {
    settings = settings.copy(autoCorrect = true)
    spelling.corrections["flaminga"] = "flamingo"
    open(PLAIN)

    write("flaminga ")
    assertEquals("flamingo ", text)
    typist.backspace()
    assertEquals("flaminga ", text)

    write("flaminga ")
    assertEquals("flaminga flaminga ", text)
    typist.backspace()
    assertEquals("flaminga flaminga", text)
  }

  @Test
  fun `nothing is corrected when it is switched off, in addresses or in passwords`() {
    spelling.corrections["teh"] = "the"
    open(PLAIN)
    write("teh ")
    assertEquals("teh ", text)

    settings = settings.copy(autoCorrect = true)
    val leaveAlone =
      listOf(
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_URI,
        InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
      )
    for (type in leaveAlone) {
      open(TEXT or type)
      write("teh ")
      assertEquals("teh ", text)
    }
  }

  // --- The word being typed, for the suggestions ---

  @Test
  fun `the word at the cursor is known, but not in the middle of a word`() {
    open(PLAIN)
    write("I don't kno")
    assertEquals("kno", typist.word)
    assertFalse(typist.isWordFinished)

    write(" ")
    assertEquals("kno", typist.word)
    assertTrue(typist.isWordFinished)

    write(" ")
    assertEquals("two spaces", "", typist.word)

    moveCursor(4)
    assertEquals("half a word", "", typist.word)
    moveCursor(7)
    assertEquals("don't", typist.word)
  }

  @Test
  fun `a suggestion replaces the word and adds a space, which a comma takes back`() {
    open(PLAIN)
    write("say helo")

    typist.useSuggestion("hello")
    assertEquals("say hello ", text)

    write(", you")
    assertEquals("say hello, you", text)
  }

  @Test
  fun `a suggestion can still replace a word that is finished`() {
    open(PLAIN)
    write("say helo ")

    typist.useSuggestion("hello")

    assertEquals("say hello ", text)
  }

  @Test
  fun `a suggestion is undone in one step`() {
    open(PLAIN)
    write("say helo")
    typist.useSuggestion("hello")
    settle()

    typist.undo()

    assertEquals("say helo", text)
  }

  @Test
  fun `passwords give no word away`() {
    open(TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

    write("hunter")

    assertEquals("", typist.word)
  }

  // --- Macros and other ready-made text ---

  @Test
  fun `ready-made text goes in exactly as it is`() {
    open(SENTENCES)

    typist.insert("brb ❤️")
    settle()
    assertEquals("brb ❤️", text)

    typist.undo()
    assertEquals("", text)
  }

  // --- Panic purge ---

  @Test
  fun `the purge takes the last five words, and undo brings them back`() {
    open(PLAIN, "Keep this. I said that don't tell anyone ok  ")

    typist.purge()
    assertEquals("Keep this. I said ", text)

    typist.undo()
    assertEquals("Keep this. I said that don't tell anyone ok  ", text)
  }

  @Test
  fun `the purge never leaves half a picture behind`() {
    open(PLAIN, "😂".repeat(100) + "x")

    typist.purge()

    assertFalse(text, text.any { it.isSurrogate() } && text.length % 2 != 0)
  }

  // --- Undo and redo ---

  @Test
  fun `undo goes back word by word and redo comes forward again`() {
    open(PLAIN)
    write("one two three")

    typist.undo()
    assertEquals("one two ", text)
    typist.undo()
    assertEquals("one ", text)
    typist.redo()
    assertEquals("one two ", text)
    typist.redo()
    assertEquals("one two three", text)
    assertFalse(typist.canRedo)

    repeat(3) { typist.undo() }
    assertEquals("", text)
    assertFalse(typist.canUndo)
  }

  @Test
  fun `a deleted word comes back whole`() {
    open(PLAIN)
    write("one two")
    repeat(3) { typist.backspace() }
    settle()
    assertEquals("one ", text)

    typist.undo()

    assertEquals("one two", text)
  }

  @Test
  fun `new letters end the redo`() {
    open(PLAIN)
    write("one two")
    typist.undo()

    write("x")

    assertFalse(typist.canRedo)
    assertEquals("one x", text)
  }

  @Test
  fun `undoing what was typed after a pasted text leaves the pasted text`() {
    open(PLAIN)
    typist.insert("a long pasted text")
    settle()
    write("xy")

    typist.undo()

    assertEquals("a long pasted text", text)
  }

  @Test
  fun `undo finds its word after the cursor has moved`() {
    open(PLAIN)
    write("one two")
    moveCursor(0)

    typist.undo()

    assertEquals("one ", text)
    assertEquals("the cursor", 4, field.selectionStart)
  }

  @Test
  fun `undo leaves the text alone when the app has changed it`() {
    open(PLAIN)
    write("one two")
    field.setText("Sent at 9:41")
    moveCursor(12)

    typist.undo()
    typist.undo()

    assertEquals("Sent at 9:41", text)
    assertFalse(typist.canUndo)
  }

  @Test
  fun `a deletion is not undone in the wrong place`() {
    open(PLAIN, "one two")
    typist.deleteWord()
    field.setText("Something else")
    moveCursor(14)

    typist.undo()

    assertEquals("Something else", text)
  }

  @Test
  fun `a full field that refuses letters does not confuse undo`() {
    open(PLAIN)
    field.filters = arrayOf(InputFilter.LengthFilter(5))
    write("one two")
    assertEquals("one t", text)

    repeat(3) { typist.undo() }

    assertTrue("left a mess: $text", text in listOf("", "one ", "one t"))
  }

  @Test
  fun `undo keeps no copy of a password`() {
    open(TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

    write("hunter2")

    assertFalse(typist.canUndo)
    typist.undo()
    assertEquals("hunter2", text)
  }

  @Test
  fun `late reports about the cursor do not confuse undo`() {
    open(PLAIN)
    "one two".forEach { typist.type(it.toString()) }
    (1..7).forEach { typist.cursorReported(it, it) }
    settle()

    typist.undo()

    assertEquals("one ", text)
  }

  // --- Spoken words ---

  @Test
  fun `spoken words appear while they are spoken, and change until they are final`() {
    open(SENTENCES, "Hi.")

    typist.hear("see")
    settle()
    assertEquals("Hi. See", text)
    typist.hear("see you to")
    settle()
    assertEquals("Hi. See you to", text)
    typist.hear("see you tonight", isFinal = true)
    settle()
    assertEquals("Hi. See you tonight", text)

    typist.hear("love you", isFinal = true)
    settle()
    assertEquals("Hi. See you tonight love you", text)

    typist.undo()
    typist.undo()
    assertEquals("Hi.", text)
  }

  @Test
  fun `a key pressed while speaking keeps the words heard so far`() {
    open(PLAIN)
    typist.hear("see you")
    settle()

    write("!")
    typist.hear("see you later")
    settle()

    assertEquals("see you! see you later", text)
  }

  @Test
  fun `spoken words replace a selection`() {
    open(PLAIN, "see you tonight ok")
    moveCursor(8, 15)

    typist.hear("tomorrow", isFinal = true)
    settle()
    assertEquals("see you tomorrow ok", text)

    typist.undo()
    assertEquals("see you tonight ok", text)
  }

  @Test
  fun `words that were never finished stay when the speaking stops`() {
    open(PLAIN)
    typist.hear("see you")
    settle()

    typist.stopHearing()
    settle()
    assertEquals("see you", text)

    typist.undo()
    assertEquals("", text)
  }

  @Test
  fun `where the dictionary knew better, undo first brings back what was heard`() {
    open(SENTENCES, "Hi.")
    typist.hear("spiral")
    val said = typist.hear("squirrel", isFinal = true, asHeard = "spiral")
    settle()
    assertEquals("Hi. Squirrel", text)
    assertEquals(3 to " Squirrel", said.at to said.text)

    typist.undo()
    assertEquals("Hi. Spiral", text)
    typist.undo()
    assertEquals("Hi.", text)
    typist.redo()
    typist.redo()
    assertEquals("Hi. Squirrel", text)
  }

  @Test
  fun `noise goes away again, and undo brings it back`() {
    open(PLAIN, "see you tonight ok")
    moveCursor(8, 15)
    typist.hear("get on")
    settle()
    typist.dropHeard("get on the ground")
    settle()
    assertEquals("see you tonight ok", text)

    typist.undo()
    assertEquals("see you get on the ground ok", text)
    typist.redo()
    assertEquals("see you tonight ok", text)
  }

  // --- Text for Gemini ---

  @Test
  fun `Gemini gets the selection, or else the text before the cursor`() {
    open(PLAIN, "First part. Second part.")
    assertEquals("First part. Second part.", typist.textToWorkOn())

    moveCursor(0, 11)
    assertEquals("First part.", typist.textToWorkOn())

    moveCursor(11)
    assertEquals("First part.", typist.textToWorkOn())
  }

  @Test
  fun `a long text is cut at a word and not in the middle of one`() {
    open(PLAIN, "word ".repeat(900).trim())

    val piece = typist.textToWorkOn()

    assertTrue("${piece.length} letters", piece.length in 1_000..4_000)
    assertTrue(piece.take(20), piece.startsWith("word "))
    assertTrue("not what stands before the cursor", text.endsWith(piece))
  }

  @Test
  fun `Gemini's version takes the place of the old text, and undo brings the old text back`() {
    open(PLAIN, "Keep. i has cheezburger")
    moveCursor(6, 23)
    assertTrue(typist.replace("i has cheezburger", "I have a cheeseburger."))
    settle()
    assertEquals("Keep. I have a cheeseburger.", text)

    typist.undo()
    assertEquals("Keep. i has cheezburger", text)

    assertTrue(typist.replace("i has cheezburger", "I have one."))
    settle()
    assertEquals("Keep. I have one.", text)
  }

  @Test
  fun `Gemini's version replaces nothing when the text has changed in the meantime`() {
    open(PLAIN, "i has cheezburger")
    write(" now")

    assertFalse(typist.replace("i has cheezburger", "I have a cheeseburger."))

    assertEquals("i has cheezburger now", text)
  }

  // --- Apps that misbehave ---

  @Test
  fun `a field that has gone away does not crash the keyboard`() {
    val info = EditorInfo().apply { inputType = SENTENCES }
    spelling.corrections["A"] = "x"
    typist = Typist(DeadConnection, info, { KeyboardSettings(autoCorrect = true, doubleSpacePeriod = true) }, spelling, { time })

    typist.type("a")
    typist.space()
    typist.space()
    typist.backspace()
    typist.deleteWord()
    typist.enter()
    typist.purge()
    typist.useSuggestion("word")
    typist.insert("text")
    typist.hear("words")
    typist.hear("words", isFinal = true)
    typist.dropHeard("words")
    typist.stopHearing()
    assertEquals("", typist.textToWorkOn())
    assertFalse(typist.replace("old", "new"))
    typist.undo()
    typist.redo()
    typist.cursorReported(3, 1)
    typist.backspace()
    settle()
  }

  @Test
  fun `a field without text, like a terminal, gets key presses`() {
    open(InputType.TYPE_NULL)

    typist.backspace()
    typist.enter()

    assertEquals(listOf(KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER), connectionKeys)
    assertNull(typist.field.enterAction)
  }

  // --- Helpers ---

  private val connectionKeys = mutableListOf<Int>()

  private fun open(type: Int, startText: String = "", options: Int = 0) {
    field.filters = emptyArray()
    field.inputType = if (type == InputType.TYPE_NULL) TEXT else type
    field.imeOptions = options
    field.setText(startText)
    field.setSelection(startText.length)
    val info = EditorInfo()
    val connection = field.onCreateInputConnection(info)!!
    info.inputType = type
    connectionKeys.clear()
    val recorded =
      object : InputConnectionWrapper(connection, false) {
        override fun sendKeyEvent(event: KeyEvent): Boolean {
          if (event.action == KeyEvent.ACTION_DOWN) connectionKeys += event.keyCode
          return true
        }
      }
    typist = Typist(recorded, info, { settings }, spelling, { time })
    settle()
  }

  /** What the phone does after every change: the keyboard is told where the cursor is now. */
  private fun settle() {
    if (::typist.isInitialized) typist.cursorReported(field.selectionStart, field.selectionEnd)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun write(words: String) {
    for (letter in words) {
      time += 120
      if (letter == ' ') typist.space() else typist.type(letter.toString())
      settle()
    }
  }

  private fun space(after: Long = 120) {
    time += after
    typist.space()
    settle()
  }

  private fun tapShift(after: Long = 2_000) {
    time += after
    typist.tapShift()
  }

  private fun moveCursor(start: Int, end: Int = start) {
    field.setSelection(start, end)
    settle()
  }

  private object DeadConnection : InputConnectionWrapper(null, true) {
    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = null

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = null

    override fun getSelectedText(flags: Int): CharSequence? = null

    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int) = null

    override fun deleteSurroundingText(before: Int, after: Int) = false

    override fun commitText(text: CharSequence?, position: Int) = false

    override fun setSelection(start: Int, end: Int) = false

    override fun setComposingText(text: CharSequence?, position: Int) = false

    override fun finishComposingText() = false

    override fun performEditorAction(action: Int) = false

    override fun beginBatchEdit() = false

    override fun endBatchEdit() = false

    override fun sendKeyEvent(event: KeyEvent?) = false
  }

  private companion object {
    const val TEXT = InputType.TYPE_CLASS_TEXT
    const val PLAIN = InputType.TYPE_CLASS_TEXT
    const val SENTENCES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
  }

  private class FakeSpelling : Spelling {
    val corrections = mutableMapOf<String, String>()

    override fun correctionFor(word: String) = corrections[word]

    override fun keep(word: String) {
      corrections -= word
    }
  }
}
