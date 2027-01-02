package com.example.ime

import android.Manifest
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Asks for the microphone. Android lets only an activity do that, so the keyboard opens this one. It shows nothing itself. */
class MicrophoneActivity : ComponentActivity() {
    private val question = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
        if (!isAllowed) Toast.makeText(this, DENIED, Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) question.launch(Manifest.permission.RECORD_AUDIO)
    }

    private companion object {
        const val DENIED = "Voice typing needs the microphone. You can allow it in Android's settings for this app."
    }
}
