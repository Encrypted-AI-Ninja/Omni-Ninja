package com.example.claims

import android.app.Application
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real page, as a card or a reminder opens it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2000dp")
class LifeActivityTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createEmptyComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()

  @Before fun setUp() {
    runBlocking {
      Bills(application).save(Bill("b", "Rent", 90_000, Rhythm.Month, Day.today() + 2))
      Claims(application).save(Claim("c", "My back"))
    }
  }

  private fun waitFor(text: String) = try {
    rule.waitUntil(15_000) {
      shadowOf(Looper.getMainLooper()).idle()
      rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }
  } catch (e: ComposeTimeoutException) {
    val shown = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
    throw AssertionError("waited in vain for $text. On the screen: $shown", e)
  }

  @Test
  fun `a reminder leads to its bill, and the next one to its claim while the page is open`() {
    ActivityScenario.launch<LifeActivity>(LifeActivity.intent(application, LifePage.Bills, "b")).use { page ->
      waitFor("Rent")

      page.onActivity { LifeActivity::class.java.getDeclaredMethod("onNewIntent", android.content.Intent::class.java).apply { isAccessible = true }.invoke(it, LifeActivity.intent(it, LifePage.Claims, "c")) }
      waitFor("WHERE IT STANDS")

      rule.onNodeWithTag("life_back").performClick()
      waitFor("MY CLAIMS")
    }
  }

  @Test
  fun `the page stays where it was when the phone is turned`() {
    ActivityScenario.launch<LifeActivity>(LifeActivity.intent(application, LifePage.Bills)).use { page ->
      waitFor("Rent")
      rule.onNodeWithTag("bill_add").performClick()
      waitFor("NEW BILL")

      page.recreate()

      waitFor("NEW BILL")
    }
  }

  @Test
  fun `no other app can open the user's money, and everybody can hand over a text`() {
    val activities = application.packageManager.getPackageInfo(application.packageName, android.content.pm.PackageManager.GET_ACTIVITIES).activities!!.associateBy { it.name }
    assertFalse(activities.getValue(LifeActivity::class.java.name).exported)
    assertTrue(activities.getValue(ShareCallActivity::class.java.name).exported)
  }
}
