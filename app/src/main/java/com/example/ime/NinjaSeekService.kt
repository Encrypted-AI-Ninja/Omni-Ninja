package com.example.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.data.Blackout
import com.example.shieldWith
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** The Ninja Seek keyboard as Android sees it. It opens whenever a text field is tapped, in any app. */
class NinjaSeekService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner, Keyboard.Phone {
    override val lifecycle = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = savedState.savedStateRegistry

    private lateinit var keyboard: Keyboard
    private val feel by lazy { KeyFeel(this) }
    private var keys: View? = null

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
        keyboard = Keyboard(this, lifecycleScope, this)
        lifecycleScope.launch { ClipboardReaper(this@NinjaSeekService).reap() }
        lifecycleScope.launch { Blackout(this@NinjaSeekService).keepLog() }
        window.window?.shieldWith(this)
        // Android only asks for the insets again when something is laid out anew.
        lifecycleScope.launch { snapshotFlow { keyboard.isXRay }.drop(1).collect { window.window?.decorView?.requestLayout() } }
    }

    override fun onCreateInputView(): View {
        // The drawing looks for these at the top of its window.
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setContent { KeyboardView(keyboard) }
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> showRim(view) }
            keys = this
        }
    }

    private fun showRim(view: View) {
        val place = IntArray(2)
        view.getLocationOnScreen(place)
        if (lifecycle.currentState == Lifecycle.State.RESUMED && view.height > 0) KeyboardRim.isAt(place[1])
    }

    /** While the user looks through the keyboard, the app gets the whole screen, and the keyboard lies on top like a pane of glass. */
    override fun onComputeInsets(insets: Insets) {
        super.onComputeInsets(insets)
        if (!keyboard.isXRay) return
        val whole = window.window?.decorView ?: return
        val top = insets.visibleTopInsets
        insets.contentTopInsets = whole.height
        insets.visibleTopInsets = whole.height
        insets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        insets.touchableRegion.set(0, top, whole.width, whole.height)
    }

    /** Otherwise Android covers the whole screen of a phone that is held sideways. */
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        // Logins for the new field come after this.
        if (!restarting) keyboard.logins.clear()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(abilities: Bundle): InlineSuggestionsRequest? =
        keyboard.logins.request(abilities, KeyLook(keyboard.settings, isHidden = false))

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        keyboard.logins.show(response)
        return true
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lifecycle.currentState = Lifecycle.State.RESUMED
        currentInputConnection?.let { keyboard.open(it, info, isSameField = restarting) }
        feel.getReady(keyboard.settings)
        CypherLines.of(this).getReady()
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd)
        keyboard.cursorMoved(newStart, newEnd)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        keyboard.close()
    }

    /** If nothing has changed since the last time, Android lays nothing out, and the ninja would not know where to stand. */
    override fun onWindowShown() {
        super.onWindowShown()
        keys?.run { post { showRim(this) } }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        KeyboardRim.isAt(null)
        lifecycle.currentState = Lifecycle.State.CREATED
    }

    override fun onDestroy() {
        super.onDestroy()
        KeyboardRim.isAt(null)
        feel.close()
        lifecycle.currentState = Lifecycle.State.DESTROYED
    }

    // --- What the keyboard asks the phone for ---

    override fun feel(touch: Touch, settings: KeyboardSettings) = feel.feel(touch, settings)

    override fun say(line: CypherLine) = CypherLines.of(this).say(line)

    override fun openSettings() = openPage(isForAi = false)

    override fun openAiSettings() = openPage(isForAi = true)

    private fun openPage(isForAi: Boolean) {
        open(KeyboardSettingsActivity.intent(this, isForAi))
        requestHideSelf(0)
    }

    override fun chooseKeyboard() {
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    override fun start(screen: Intent) = open(screen)

    override fun askForMicrophone() = open(Intent(this, MicrophoneActivity::class.java))

    override suspend fun <T : Any> inFront(work: suspend () -> T): T? = FrontActivity.inFront(this, work)

    private fun open(screen: Intent) = startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
