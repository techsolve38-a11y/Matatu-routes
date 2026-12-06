package com.destinationalert.maps

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.util.Log
import java.security.MessageDigest

object AppIdentity {
    /** SHA-1 of the app signing certificate, uppercase hex without colons, as Google APIs expect. */
    fun of(context: Context): AndroidAppIdentity {
        val sha1 = try {
            signatures(context)?.firstOrNull()?.toByteArray()?.let { bytes ->
                MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
            }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w("AppIdentity", "Own package not found", e)
            null
        }
        return AndroidAppIdentity(context.packageName, sha1)
    }

    private fun signatures(context: Context): Array<Signature>? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            // API 26-27: the legacy field is the only option and is safe for our single-signer app.
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
    }
}
