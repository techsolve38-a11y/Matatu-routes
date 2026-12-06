package com.destinationalert.maps

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.security.MessageDigest

object AppIdentity {
    /** SHA-1 of the app signing certificate, uppercase hex without colons, as Google APIs expect. */
    fun of(context: Context): AndroidAppIdentity {
        val sha1 = try {
            val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info.signingInfo?.apkContentsSigners
            signers?.firstOrNull()?.toByteArray()?.let { bytes ->
                MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
            }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w("AppIdentity", "Own package not found", e)
            null
        }
        return AndroidAppIdentity(context.packageName, sha1)
    }
}
