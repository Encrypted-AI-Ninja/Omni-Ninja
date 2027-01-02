package com.example.mail

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** What Google wants to know about an app before it lets it ask for somebody's email. */
object AppId {
    fun name(context: Context): String = context.packageName

    /** The fingerprint of whoever built this app, such as 1A:2B:3C. Null if the phone does not tell. */
    fun fingerprint(context: Context): String? {
        val packages = context.packageManager
        val signer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION", "PackageManagerGetSignatures") // Older phones know no other way. It is only shown, and decides nothing.
                packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }?.firstOrNull() ?: return null
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        return MessageDigest.getInstance("SHA-1").digest(signer.toByteArray()).joinToString(":") { "%02X".format(it) }
    }
}
