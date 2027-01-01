package com.example.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.setDarkContent

/** The page on which the user sees what the dictionary knows, and changes it. */
class DictionaryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setDarkContent { DictionaryPage(::finish) }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, DictionaryActivity::class.java)
    }
}
