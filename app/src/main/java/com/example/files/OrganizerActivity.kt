package com.example.files

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity

/** Sorts many files at once. */
class OrganizerActivity : ComponentActivity() {
    companion object {
        private const val PICKS = "picks"

        /** @param picksNow true opens Android's file picker right away */
        fun intent(context: Context, picksNow: Boolean): Intent = Intent(context, OrganizerActivity::class.java).putExtra(PICKS, picksNow)
    }
}
