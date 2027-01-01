package com.example.files

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.SETTINGS
import com.example.data.Vault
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
class ProjectsTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val projects = Projects(context)
  private val garden = Project("Garden", listOf("tomato"), isSensitive = false)

  @Test
  fun `the built-in ones are there from the start, and the private ones are marked`() = runBlocking {
    val all = projects.now()
    assertEquals(listOf("Aflac", "Travelers", "SSA", "Medical", "Blood Eagle Viking", "Dinosaur", "Crew Golf"), all.map { it.name })
    assertEquals(listOf("Aflac", "Travelers", "SSA", "Medical"), all.filter { it.isSensitive }.map { it.name })
  }

  @Test
  fun `a new one, a changed one and a deleted one are there after a restart`() = runBlocking {
    assertNull(projects.save(garden))
    assertNull(projects.save(garden.copy(name = "My garden", words = listOf(" tomato ", "", "Tomato", "bean")), old = garden))
    assertNull(projects.delete(projects.now().first { it.name == "Dinosaur" }))

    val all = Projects(context).now()
    assertEquals(listOf("Aflac", "Travelers", "SSA", "Medical", "Blood Eagle Viking", "Crew Golf", "My garden"), all.map { it.name })
    assertEquals(listOf("tomato", "bean"), all.last().words)
  }

  @Test
  fun `deleted built-in ones come back, and the user's own stay`() = runBlocking {
    projects.save(garden)
    projects.delete(projects.now().first { it.name == "Medical" })

    assertNull(projects.bringBack())

    assertEquals((Projects.BUILT_IN.map { it.name } + "Garden").toSet(), projects.now().map { it.name }.toSet())
    assertTrue("Medical steps back for a named one again", projects.now().first { it.name == "Medical" }.isTopic)
  }

  /** Two projects in one folder would mix what must not be mixed. */
  @Test
  fun `no two projects can share a folder`() = runBlocking {
    for (name in listOf("medical", "Crew-Golf", "crew  golf!", "Inbox to check", "inbox-to-check private")) assertNotNull(name, projects.save(garden.copy(name = name)))
    for (name in listOf("", "  ", "!!!", "a".repeat(41))) assertNotNull(name, projects.save(garden.copy(name = name)))
    assertNotNull("no words", projects.save(garden.copy(words = listOf(" "))))
    assertNull("a project keeps its own name", projects.save(Projects.BUILT_IN[6].copy(words = listOf("golf")), old = Projects.BUILT_IN[6]))
  }

  @Test
  fun `on the disk nothing of it can be read`() = runBlocking {
    projects.save(garden)
    for (file in listOf(Vault.FILE, SETTINGS)) assertFalse(file, context.getSharedPreferences(file, Context.MODE_PRIVATE).all.toString().contains("Garden"))
  }

  @Test
  fun `if the key store is broken, the built-in ones still work, and a change is not promised`() = runBlocking {
    keyStore.loseKeys()
    keyStore.failOnce()
    assertEquals("This phone could not save it.", projects.save(garden))
    assertEquals(7, projects.now().size)
  }
}
