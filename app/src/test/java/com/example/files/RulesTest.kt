package com.example.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

  private val rules = Rules(Projects.BUILT_IN)

  private fun project(name: String, text: String? = null) = rules.judge(name, text).project?.name

  @Test
  fun `the name of a file is enough, however it is written`() {
    for ((name, project) in listOf(
      "Aflac claim form.pdf" to "Aflac",
      "aflacclaim_2027.pdf" to "Aflac",
      "TravelersLetter.docx" to "Travelers",
      "SSA-1099.pdf" to "SSA",
      "SSALetter2027.pdf" to "SSA",
      "social_security_award.pdf" to "SSA",
      "mri results.png" to "Medical",
      "BloodEagle_render_04.png" to "Blood Eagle Viking",
      "vikings on the boat.mp4" to "Blood Eagle Viking",
      "dino-widescreen-3.mp4" to "Dinosaur",
      "T-Rex_final.mov" to "Dinosaur",
      "RaccoonCaddy.png" to "Crew Golf",
      "two squirrels.webp" to "Crew Golf",
    )) assertEquals(name, project, project(name))
  }

  @Test
  fun `short words are not found inside of longer ones`() {
    for (name in listOf("message.txt", "passage.pdf", "assiduous.txt", "dinosaurus-free dining.pdf".replace("dinosaurus-free ", ""))) assertNull(name, project(name))
  }

  @Test
  fun `where the name says nothing, the words in the file do`() {
    assertEquals("SSA", project("scan0001.pdf", "Social Security Administration\nNotice of award"))
    assertEquals("Crew Golf", project("1000012345.jpg", "BIGFOOT TEES OFF"))
    assertEquals("The words in it point to SSA.", rules.judge("scan0001.pdf", "Social\nSecurity").why)
    assertEquals("Its name points to Aflac.", rules.judge("aflac.pdf", null).why)
  }

  @Test
  fun `nothing is guessed`() {
    val verdict = rules.judge("IMG_0001.jpg", "Happy birthday!")
    assertNull(verdict.project)
    assertFalse(verdict.isPrivate)
    assertNull("two ordinary projects", project("dinosaur meets viking.png"))
    assertEquals("It fits Blood Eagle Viking and Dinosaur.", rules.judge("dinosaur meets viking.png", null).why)
    assertNull("unreadable and without a clue", project("scan.pdf", null))
  }

  /** The most important rule of all. */
  @Test
  fun `a private file never goes to an ordinary project, whatever its name says`() {
    for ((name, text) in listOf(
      "viking.png" to "Patient name: Jane Sample. Diagnosis: none.",
      "raccoon.pdf" to "Aflac policy",
      "dinosaur hospital bill.pdf" to null,
      "squirrel_medical.jpg" to "golf",
      "Bigfoot travelers.docx" to "",
    )) {
      val verdict = rules.judge(name, text)
      assertTrue(name, verdict.isPrivate)
      assertTrue(name, verdict.project!!.isSensitive)
    }
  }

  @Test
  fun `between two private projects it is the named one, and if both are named, the user decides`() {
    assertEquals("a claim is full of medical words", "Aflac", project("scan.pdf", "Aflac claim. Physician: see diagnosis and hospital."))
    assertEquals("Travelers", project("travelers.pdf", "MRI of the knee"))
    val both = rules.judge("scan.pdf", "Aflac and Travelers both wrote to me.")
    assertNull(both.project)
    assertTrue("it still is private", both.isPrivate)
    assertEquals("It fits Aflac and Travelers.", both.why)
  }

  @Test
  fun `capitals, line breaks and signs make no difference`() {
    assertEquals("SSA", project("x.pdf", "SOCIAL\n   SECURITY!"))
    assertEquals("Medical", project("x.pdf", "a doctor's note"))
  }

  @Test
  fun `the user's own project works like the others`() {
    val own = Rules(listOf(Project("Garden", listOf("tomato", "Green House"), isSensitive = false)))
    assertEquals("Garden", own.judge("greenhouse plan.pdf", null).project?.name)
    assertEquals("Garden", own.judge("x.txt", "Tomatoes? No, one tomato.").project?.name)
    assertNull(own.judge("aflac.pdf", "aflac").project)
  }

  @Test
  fun `a project with an empty word does not take everything`() {
    assertNull(Rules(listOf(Project("Odd", listOf("", " ", "-"), isSensitive = false))).judge("letter.pdf", "anything").project)
  }
}
