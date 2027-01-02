package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.PowerManager
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.data.SavedSwitch
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Only the tap itself, and not whenever the phone is turned or the app comes back from the list of recent ones.
    val isNew = savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    summons.value = isNew && intent.getBooleanExtra(SUMMON, false)
    setDarkContent { CompanionApp(summons = summons) }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.getBooleanExtra(SUMMON, false)) summons.value = true
  }

  override fun onStart() {
    super.onStart()
    isOpened = !isBackAnyway
    isBackAnyway = false
  }

  override fun onResume() {
    super.onResume()
    isOnErrand = false
    // Somebody who has called the ninja hears him, and not two voices at once.
    if (isOpened && !summons.value) CypherLines.of(this).say(CypherLine.Online)
    isOpened = false
  }

  override fun onStop() {
    super.onStop()
    isBackAnyway = isChangingConfigurations || isOnErrand || !getSystemService(PowerManager::class.java).isInteractive
  }

  /** Every page that the app opens goes through here: Android's settings, the file picker, the keyboard's page. */
  override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
    isOnErrand = true
    super.startActivityForResult(intent, requestCode, options)
  }

  /** True from the moment the user opens the app until the greeting. */
  private var isOpened = false

  /** True while a page that the app itself has opened is coming up. */
  private var isOnErrand = false

  /** True while somebody outside of the app wants the ninja on the big stage. */
  private val summons = mutableStateOf(false)

  companion object {
    const val SUMMON = "summon"

    /**
     * True if the app went out of sight without the user leaving it: the phone was turned or unfolded, its screen went off, or
     * the app opened a page. It has to outlive the activity, because turning the phone makes a new one.
     */
    private var isBackAnyway = false

    /** For tests: each is a new start of the app. */
    internal fun forget() {
      isBackAnyway = false
    }
  }
}

/** For every screen of the app. It is always dark, so its clock and back button are always light. */
fun ComponentActivity.setDarkContent(content: @Composable () -> Unit) {
  val darkBar = SystemBarStyle.dark(Color.TRANSPARENT)
  enableEdgeToEdge(statusBarStyle = darkBar, navigationBarStyle = darkBar)
  window.shieldWith(this)
  setContent { MyApplicationTheme(content) }
}

/** Hides the window from screenshots for as long as the user wants it. Its dialogs do the same as the window. */
fun Window.shieldWith(owner: LifecycleOwner) {
  val shield = SavedSwitch.screenShield(context)
  fun set(isOn: Boolean) = if (isOn) addFlags(FLAG_SECURE) else clearFlags(FLAG_SECURE)
  set(shield.isOn) // Before the first picture of it can be taken.
  owner.lifecycleScope.launch { shield.changes.collect(::set) }
}
