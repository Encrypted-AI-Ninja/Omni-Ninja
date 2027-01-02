package com.example.ime

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import android.widget.Toast

/** The app that fills in logins on this phone. The user chooses it in Android's own windows. */
class PasswordManager(private val context: Context) {
    /** Android can show logins above the keys since version 11. */
    val worksWithKeyboard = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Its name, or null while the user has chosen none. */
    fun name(): String? {
        val app = app() ?: return null
        return try {
            context.packageManager.run { getApplicationInfo(app, 0).loadLabel(this).toString() }
        } catch (_: PackageManager.NameNotFoundException) {
            app
        }
    }

    private fun app(): String? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            null
        } else {
            context.getSystemService(AutofillManager::class.java)?.autofillServiceComponentName?.packageName
        }

    /** True if Proton Pass is on this phone and is not the one that fills in logins. */
    fun canChooseProtonPass(): Boolean =
        app() != PROTON_PASS && context.packageManager.getLaunchIntentForPackage(PROTON_PASS) != null

    /** Android asks the user whether they want that. */
    fun chooseProtonPass() {
        try {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:$PROTON_PASS")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, NO_WINDOW, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val PROTON_PASS = "proton.android.pass"
        private const val NO_WINDOW = "This phone hides that setting. Look for \"autofill\" in Android's settings."
    }
}
