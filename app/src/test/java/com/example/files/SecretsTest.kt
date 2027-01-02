package com.example.files

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecretsTest {

  private val secrets = Secrets(ApplicationProvider.getApplicationContext())
  private val noise = "aB3dE5gH7jK9mN1pQ3rS5tU7vW9x"

  @Test
  fun `keys of all kinds are found in the middle of a text`() {
    for (key in listOf("sk-ant-api03-$noise", "sk-proj-$noise", "sk-$noise", "pst_$noise", "AIza$noise", "AQ.$noise", "ghp_$noise", "github_pat_$noise")) {
      assertEquals(key, Secrets.KEY, secrets.find("My notes\nkey: $key\nDon't lose it."))
    }
    assertEquals(Secrets.PRIVATE_KEY, secrets.find("-----BEGIN OPENSSH PRIVATE KEY-----\nabc"))
    assertEquals(Secrets.PRIVATE_KEY, secrets.find("-----BEGIN PRIVATE KEY-----"))
  }

  @Test
  fun `words that only begin like a key are none`() {
    for (text in listOf(
      "The task-oriented risk-management-plan-2027 is done.",
      "<div class=\"sk-fading-circle\"><div class=\"sk-circle12 sk-child\"></div></div>",
      "-----BEGIN PUBLIC KEY-----",
      "Ask-me-anything about AQ. Or AI.",
      "",
    )) assertNull(text, secrets.find(text))
  }

  @Test
  fun `a seed phrase is found in every way people write it down`() {
    val words = SEED.split(" ")
    assertEquals(Secrets.SEED_PHRASE, secrets.find(SEED))
    assertEquals(Secrets.SEED_PHRASE, secrets.find("My wallet: ${SEED.uppercase()}. Keep it safe!"))
    assertEquals("numbered", Secrets.SEED_PHRASE, secrets.find(words.mapIndexed { i, word -> "${i + 1}. $word" }.joinToString("\n")))
    assertEquals("in two columns", Secrets.SEED_PHRASE, secrets.find(words.chunked(2).mapIndexed { i, (a, b) -> "${i + 1}) $a   ${i + 7}) $b" }.joinToString("\n")))
    assertEquals("24 words", Secrets.SEED_PHRASE, secrets.find("$SEED $SEED"))
    assertEquals("the well-known one", Secrets.SEED_PHRASE, secrets.find("abandon ".repeat(11) + "about"))
  }

  @Test
  fun `eleven words are no seed phrase`() = assertNull(secrets.find(SEED.substringBeforeLast(" ")))

  /** Many words of the list are everyday words. */
  @Test
  fun `ordinary English is no seed phrase`() {
    for (text in listOf(
      "We will call again about your claim today. Please bring every paper that you have, and any picture of the damage. The office will be open until five, and there is coffee.",
      "Dinosaur project: first render the forest scene, then the river scene, then the night scene with the fox and the old bridge. Keep the camera slow.",
      "Squirrel swings the club, raccoon holds the flag, hamster drives the cart, and Bigfoot laughs behind the tree until the ball drops into the lake.",
      "Once again the winter wind blows across the ocean. People leave their home early, walk along the beach, and return before the rain.",
      "apple, banana, orange, eggs, flour, onion, potato, tomato, rice, bread, butter, cheese",
    )) assertNull(text, secrets.find(text))
  }

  /** Nobody can tell twelve such words from a wallet. The plan shows the file, and the user can say that it is no secret. */
  @Test
  fun `a list of nothing but such words is rather locked up than missed`() {
    assertEquals(Secrets.SEED_PHRASE, secrets.find("apple, banana, orange, lemon, olive, onion, potato, tomato, rice, bread, butter, cheese"))
  }

  /** Somebody may keep the list itself. It is in alphabetical order, and no seed phrase ever is. */
  @Test
  fun `the word list itself is no seed phrase`() {
    val list = ApplicationProvider.getApplicationContext<android.content.Context>().assets.open("words/bip39_english.txt").bufferedReader().readText()
    assertEquals(2048, list.trim().lines().size)

    assertNull(secrets.find(list))
  }

  @Test
  fun `the reason can be read aloud and holds nothing of the secret`() {
    val reason = secrets.find("sk-ant-api03-$noise")

    assertNotNull(reason)
    assertEquals(false, reason!!.contains(noise))
  }

  private companion object {
    /** Invented, from the list. */
    const val SEED = "ribbon velvet orbit cactus humble pioneer glove maple drift sunset anchor puzzle"
  }
}
