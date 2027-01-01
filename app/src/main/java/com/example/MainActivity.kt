package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setDarkContent { CompanionApp() }
  }
}

/** The app is always dark, so its clock and back button are always light. */
fun ComponentActivity.setDarkContent(content: @Composable () -> Unit) {
  val darkBar = SystemBarStyle.dark(Color.TRANSPARENT)
  enableEdgeToEdge(statusBarStyle = darkBar, navigationBarStyle = darkBar)
  setContent { MyApplicationTheme(content) }
}
