package com.example.read

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.MainActivity
import com.example.data.Brains
import com.example.data.LocalBrain
import com.example.ime.KeyboardSettingsActivity
import com.example.setDarkContent
import com.example.voice.Voices
import kotlinx.coroutines.CoroutineScope

/**
 * "Omni Ninja — Read & Analyze" in the menu that Android shows when text is highlighted in any app, and in the share menu. A window over
 * that app, which reads the text out loud or lets an AI explain it.
 */
class ReadActivity : ComponentActivity() {
    private val model by viewModels<Model> { viewModelFactory { initializer { Model(application) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Turning or unfolding the phone makes a new window for the same text.
        if (!model.isOpen) model.open(Picked.of(intent, isAwaited = callingActivity != null))
        setDarkContent { ReadPage(model.reader, onClose = ::finish, onReplace = ::replace, onOpenApp = ::openApp) }
    }

    override fun onStart() {
        super.onStart()
        model.reader.arrive()
    }

    override fun onPause() {
        super.onPause()
        // Android can take seconds to call onStop.
        if (isFinishing) model.reader.leave()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.reader.leave()
    }

    private fun replace(text: String) {
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, text as CharSequence))
        finish()
    }

    private fun openApp(isForKeys: Boolean) {
        val page = if (isForKeys) KeyboardSettingsActivity.intent(this, isForAi = true) else Intent(this, MainActivity::class.java)
        startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Outlives the window while the phone is turned or unfolded, so that an answer does not have to be paid for twice. */
    class Model(application: Application) : ViewModel() {
        val reader = make(application, viewModelScope)
        var isOpen = false
            private set

        fun open(picked: Picked) {
            isOpen = true
            reader.open(picked)
        }
    }

    companion object {
        /** Tests put their own AIs and voices in here. */
        internal var make: (Application, CoroutineScope) -> Reader = ::reader

        internal fun reader(application: Application, scope: CoroutineScope) = Reader(application, scope, Brains(application), LocalBrain(application), Voices.of(application))
    }
}
