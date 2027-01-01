package com.example.ime

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.setDarkContent
import com.example.ui.KeyboardPage

/**
 * The keyboard's page in the app. The app, the keyboard and Android's own settings lead to it. It is a task of its
 * own, so that the way back leads to the app the user was writing in.
 */
class KeyboardSettingsActivity : ComponentActivity() {
    private var isForAi by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        setDarkContent { KeyboardPage(viewModel(), isForAi, onClose = ::finish) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        isForAi = intent.getBooleanExtra(FOR_AI, false)
    }

    companion object {
        private const val FOR_AI = "for_ai"

        /** @param isForAi true puts what AI CORE needs on top of the page */
        fun intent(context: Context, isForAi: Boolean = false): Intent =
            Intent(context, KeyboardSettingsActivity::class.java).putExtra(FOR_AI, isForAi)
    }
}
