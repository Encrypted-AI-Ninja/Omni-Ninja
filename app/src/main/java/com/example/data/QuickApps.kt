package com.example.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable

/** An app on this phone that can be opened. */
class QuickApp(val id: String, val name: String, val icon: Drawable)

/** The apps behind the arrow on the keyboard. */
class QuickApps(private val context: Context) {
    private val phone = context.packageManager
    private val saved = Saved.text(context, "quick_apps")

    /** Which ones the user has chosen, or those of our first list that are on this phone. */
    var chosen: List<String>
        get() = saved.value.ifEmpty { null }?.split(",")?.filter { it.isNotEmpty() } ?: FIRST
        set(value) {
            saved.value = value.take(MOST).joinToString(",").ifEmpty { "," }
        }

    /** Ready to be shown. Apps that are gone are left out. */
    fun shown(): List<QuickApp> = chosen.mapNotNull(::find)

    private fun find(id: String): QuickApp? = try {
        if (phone.getLaunchIntentForPackage(id) == null) null else phone.getApplicationInfo(id, 0).let { QuickApp(id, phone.getApplicationLabel(it).toString(), phone.getApplicationIcon(it)) }
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        null
    }

    /** Everything that stands in the phone's list of apps. */
    fun all(): List<QuickApp> =
        phone.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.distinct().filter { it != context.packageName }.mapNotNull(::find).sortedBy { it.name.lowercase() }

    fun open(id: String): Boolean = try {
        phone.getLaunchIntentForPackage(id)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } != null
    } catch (_: ActivityNotFoundException) {
        false
    }

    companion object {
        const val MOST = 12

        /** The browsers first. */
        val FIRST = listOf(
            "com.brave.browser", "org.mozilla.firefox", "com.android.chrome", Vpn.PROTON, "ch.protonmail.android", "me.proton.android.drive", "com.google.android.gm",
            "com.google.android.apps.docs", "com.anthropic.claude", "com.openai.chatgpt", "com.google.android.apps.bard", "com.google.android.apps.photos",
        )
    }
}
