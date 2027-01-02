package com.example.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckTest {
  private val settings = KeyboardSettings()

  @Test
  fun `every tool is in exactly one place`() {
    val changed = settings.put(Tool.Camera, Spot.Strip).put(Tool.Undo, Spot.Hidden).put(Tool.Ai, Spot.Drawer)

    for (deck in listOf(settings, changed)) assertEquals(Tool.entries.toSet(), (deck.strip + deck.drawer + deck.hidden).also { assertEquals(Tool.entries.size, it.size) }.toSet())
    assertEquals(Spot.Strip, changed.spotOf(Tool.Camera))
    assertEquals(Spot.Hidden, changed.spotOf(Tool.Undo))
    assertEquals(Spot.Drawer, changed.spotOf(Tool.Ai))
  }

  @Test
  fun `a tool that comes into the strip stands at its end, and stays where it is when it is there already`() {
    assertEquals(Tool.Camera, settings.put(Tool.Camera, Spot.Strip).strip.last())
    assertEquals(settings.strip, settings.put(Tool.Undo, Spot.Strip).strip)
  }

  @Test
  fun `tools change places, but not beyond the ends`() {
    assertEquals(listOf(Tool.Clipboard, Tool.Undo), settings.move(Tool.Undo, 1).strip.take(2))
    assertEquals(settings.strip, settings.move(Tool.Undo, -1).strip)
    assertEquals(Tool.Undo, settings.move(Tool.Undo, 99).strip.last())
    assertEquals("not in the strip", settings.strip, settings.move(Tool.Camera, 1).strip)
  }

  @Test
  fun `the way into the settings can't be hidden`() {
    val deck = Tool.entries.fold(settings) { deck, tool -> deck.put(tool, Spot.Hidden) }

    assertEquals(listOf(Tool.Settings), deck.drawer)
    assertEquals(emptyList<Tool>(), deck.strip)
    assertFalse(Tool.Settings.mayBeHidden)
  }

  @Test
  fun `every tool has an icon and a name that can be read aloud`() {
    for (tool in Tool.entries) {
      assertTrue(tool.icon.defaultWidth.value > 0)
      assertTrue(tool.name, tool.about.length > 1 && '_' !in tool.about)
    }
    assertEquals(Tool.entries.size, Tool.entries.map { it.about }.toSet().size)
  }
}
