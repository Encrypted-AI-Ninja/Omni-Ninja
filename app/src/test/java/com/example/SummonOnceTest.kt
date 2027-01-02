package com.example

import android.content.Intent
import androidx.compose.runtime.State
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SummonOnceTest {
  @get:Rule val keyStore = PhoneKeyStore()

  private fun MainActivity.isSummoned() = ReflectionHelpers.getField<State<Boolean>>(this, "summons").value

  /** He jumped out again whenever the phone was turned or unfolded, and wiped the talk. */
  @Test
  fun `a double tap on the floating ninja calls him once, and not again when the phone is turned`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(MainActivity.SUMMON, true)
    val first = Robolectric.buildActivity(MainActivity::class.java, intent).create()
    assertEquals(true, first.get().isSummoned())

    val state = android.os.Bundle().also { first.saveInstanceState(it) }
    val turned = Robolectric.buildActivity(MainActivity::class.java, intent).create(state)
    assertEquals(false, turned.get().isSummoned())

    val fromHistory = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
    assertEquals(false, Robolectric.buildActivity(MainActivity::class.java, fromHistory).create().get().isSummoned())
  }
}
