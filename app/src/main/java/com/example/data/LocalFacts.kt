package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlin.math.ceil

/** What this phone has for an AI of its own. Only for the eyes of the user: what it can really do, [LocalModel] finds out. */
class LocalFacts(private val context: Context) {
    /** Google's service that runs the AI for the apps. Null if the phone has none. */
    val service: String?
        get() = try {
            context.packageManager.getPackageInfo(SERVICE, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    /** In gigabytes, as it stands on the box of the phone. */
    val memory: Int
        get() {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.advertisedMem else info.totalMem
            return ceil(bytes / 1e9 - 0.3).toInt().coerceAtLeast(1)
        }

    fun line(model: String?) = listOfNotNull(
        "Android ${Build.VERSION.RELEASE}",
        service?.let { "AICore $it" } ?: "no AICore",
        "$memory GB of memory",
        model?.let { "model $it" },
    ).joinToString(", ")

    private companion object {
        const val SERVICE = "com.google.android.aicore"
    }
}
