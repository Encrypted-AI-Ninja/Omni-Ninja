package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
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

  /** True while somebody outside of the app wants the ninja on the big stage. */
  private val summons = mutableStateOf(false)

  companion object {
    const val SUMMON = "summon"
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
