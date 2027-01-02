package com.example.dictionary

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Vault
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LivingDictionaryTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private var time = 1_000L
  private val dictionary = LivingDictionary(app) { time }

  @Test
  fun `it is encrypted, and it is still there after a restart`() = runBlocking {
    learn("cal vara", "Kalvara")

    assertEquals("Kalvara", LivingDictionary(app).load().entries.single().meant)
    val onDisk = app.getSharedPreferences(Vault.FILE, Context.MODE_PRIVATE).all.toString()
    assertFalse("vara" in onDisk.lowercase())
  }

  @Test
  fun `what was learned is counted, by hand and by the AI`() = runBlocking {
    learn("cal vara", "Kalvara")
    learn("cal vara", "Kalvara", By.Ai)
    learn("Cal vara", "KALVARA")

    val entry = book().entries.single()
    assertEquals(listOf(2, 1), listOf(entry.byHand, entry.byAi))
    assertEquals("the newest way to write it", "KALVARA", entry.meant)
  }

  @Test
  fun `a correction that was only half done is taken back`() = runBlocking {
    learn("spiral", "squirel")
    dictionary.learn(listOf(correction("spiral", "squirrel")), mistaken = listOf(correction("spiral", "squirel")))

    assertEquals(listOf("squirrel"), book().entries.map { it.meant })
    assertEquals(emptyList<Gone>(), book().gone)
  }

  @Test
  fun `the context is short and made of harmless words`() = runBlocking {
    learn("spiral", "squirrel", around = listOf("the", "mcgillicuddy", "park", "4471", "mascot", "street", "green", "hat"))
    assertEquals("park mascot street", book().entries.single().context)

    learn("spiral", "squirrel", around = listOf("mascots", "tree"))
    assertEquals("what came up again stands first", "mascot tree park street", book().entries.single().context)
  }

  @Test
  fun `a capital at the start of a sentence is no part of an everyday word`() = runBlocking {
    dictionary.learn(listOf(Finding.Correction("spiral", "Squirrel", emptyList(), isStart = true), Finding.Correction("cal vara", "Kalvara", emptyList(), isStart = true)))
    assertEquals(setOf("squirrel", "Kalvara"), book().entries.map { it.meant }.toSet())
  }

  @Test
  fun `names are right anywhere, everyday words only after many corrections`() = runBlocking {
    learn("sugar taint", "Sugartaint")
    assertTrue(book().entries.single().isAnywhere)

    repeat(3) { learn("spiral", "squirrel") }
    assertFalse(spiral().isAnywhere)
    learn("spiral", "squirrel")
    assertTrue(spiral().isAnywhere)

    dictionary.learn(listOf(Finding.Kept(spiral().id)))
    assertFalse("the user does say it", spiral().isAnywhere)
  }

  @Test
  fun `what is private is not even learned`() = runBlocking {
    learn("my key", "sk-ant-notarealkeyatall")
    learn("some body", "somebody@example.com")
    dictionary.learn(List(3) { Finding.Removed("write to somebody@example.com now") })

    assertEquals(emptyList<Entry>(), book().entries)
    assertEquals(emptyList<Suspect>(), book().suspects)
  }

  @Test
  fun `a sentence is only kept in words once it is noise`() = runBlocking {
    repeat(2) { dictionary.learn(listOf(Finding.Removed("tonight at eleven after the game"))) }
    assertEquals(2, book().suspects.single().times)
    assertFalse("tonight" in Vault(app).read("voice_dictionary")!!)

    dictionary.learn(listOf(Finding.Removed("Tonight at eleven, after the game")))
    assertTrue(book().noise.any { it.line == "tonight at eleven after the game" && it.isOn })
    assertEquals(emptyList<Suspect>(), book().suspects)
  }

  // --- By hand ---

  @Test
  fun `the user adds, changes and deletes an entry`() = runBlocking {
    assertNull(dictionary.save(" Cal vara! ", " Kalvara\n", "", isAnywhere = true, staysHere = false))
    val first = book().entries.single()
    assertEquals(Triple("cal vara", "Kalvara", true), Triple(first.heard, first.meant, first.isInUse))

    assertNull(dictionary.save("cal vera", "Kalvara", "claim", isAnywhere = false, staysHere = true, old = first))
    val second = book().entries.single()
    assertEquals(listOf("cal vera", "claim", true, false), listOf(second.heard, second.context, second.staysHere, second.isAnywhere))
    assertEquals("the old one does not come back from the computer", listOf(first.id), book().gone.map { it.id })

    assertTrue(dictionary.delete(second))
    assertEquals(emptyList<Entry>(), book().entries)
  }

  @Test
  fun `what can't be an entry is explained`() = runBlocking {
    suspend fun problem(heard: String, meant: String, context: String = "", isAnywhere: Boolean = true) = dictionary.save(heard, meant, context, isAnywhere, staysHere = false)

    for (bad in listOf(problem("", "x"), problem("?!", "x"), problem("x", " "), problem("x", "x"), problem("x ".repeat(9), "y"), problem("x", "y".repeat(201)), problem("x", "y", isAnywhere = false), problem("x", "y", "z".repeat(41), isAnywhere = false))) assertNotNull(bad)
    assertEquals(emptyList<Entry>(), book().entries)
    assertNull("only the capitals are different", problem("kalvara", "Kalvara"))
  }

  @Test
  fun `saving an entry again wakes it up`() = runBlocking {
    dictionary.save("spiral", "squirrel", "", isAnywhere = true, staysHere = false)
    repeat(2) { dictionary.learn(listOf(Finding.TakenBack(spiral().id))) }
    assertTrue(spiral().isResting)

    dictionary.save("spiral", "squirrel", "tree", isAnywhere = false, staysHere = false, old = spiral())
    assertTrue(spiral().isInUse)
  }

  @Test
  fun `clearing forgets the words and keeps the noise list`() = runBlocking {
    learn("cal vara", "Kalvara")
    dictionary.addNoise("And now the weather")
    assertTrue(dictionary.clear())

    assertEquals(emptyList<Entry>(), book().entries)
    assertTrue(book().noise.any { it.line == "and now the weather" })
    learn("cal vara", "Kalvara")
    assertEquals("even in the same moment", 1, book().entries.size)
  }

  @Test
  fun `noise lines can be added, switched off and deleted`() = runBlocking {
    assertNotNull(dictionary.addNoise("hello"))
    assertNotNull(dictionary.addNoise(" ... "))
    assertNull(dictionary.addNoise("And now, the weather!"))
    dictionary.switchNoise("and now the weather", isOn = false)
    assertEquals(false, book().noise.find { it.line == "and now the weather" }!!.isOn)

    dictionary.deleteNoise(book().noise.find { it.line == "stop resisting" }!!)
    assertNull(book().noise.find { it.line == "stop resisting" })
  }

  @Test
  fun `a clock that was set back changes nothing about the order`() = runBlocking {
    dictionary.save("spiral", "squirrel", "", isAnywhere = true, staysHere = false)
    val old = book()
    dictionary.delete(spiral())
    time = 5
    dictionary.save("spiral", "squirrel", "", isAnywhere = true, staysHere = false)

    assertEquals(1, book().mergedWith(old).entries.size)
  }

  // --- Trouble ---

  @Test
  fun `many changes at the same time all arrive`() = runBlocking {
    List(20) { i -> async(kotlinx.coroutines.Dispatchers.IO) { LivingDictionary(app).save("word ${'a' + i}", "right", "", isAnywhere = true, staysHere = false) } }.awaitAll()
    assertEquals(20, book().entries.size)
  }

  @Test
  fun `a key store that does not answer loses nothing`() = runBlocking {
    learn("cal vara", "Kalvara")
    keyStore.failOnce()
    assertEquals(LivingDictionary.NOT_SAVED, dictionary.save("x", "y", "", isAnywhere = true, staysHere = false))
    assertEquals(listOf("cal vara"), book().entries.map { it.heard })
  }

  @Test
  fun `something broken in the vault counts as an empty dictionary`() = runBlocking {
    Vault(app).write("voice_dictionary", "{ nonsense")
    assertEquals(Book.FIRST, book())
    learn("cal vara", "Kalvara")
    assertEquals(1, book().entries.size)
  }

  private suspend fun book() = dictionary.book.first()

  private suspend fun spiral() = book().entries.single { it.heard == "spiral" }

  private suspend fun learn(heard: String, meant: String, by: By = By.Hand, around: List<String> = emptyList()) = dictionary.learn(listOf(correction(heard, meant, around)), by)

  private fun correction(heard: String, meant: String, around: List<String> = emptyList()) = Finding.Correction(heard, meant, around, isStart = false)
}
