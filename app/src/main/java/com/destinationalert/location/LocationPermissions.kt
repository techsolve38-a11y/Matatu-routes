package com.destinationalert.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Read-only permission and device-state checks used by the UI, service and diagnostics. */
object LocationPermissions {
    fun hasFine(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
    fun hasCoarse(context: Context) = granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasBackground(context: Context) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) else hasFine(context)

    fun hasNotifications(context: Context) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) granted(context, Manifest.permission.POST_NOTIFICATIONS) else true

    fun isLocationEnabled(context: Context): Boolean =
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Permissions requested before starting a journey (foreground use). */
    val journeyPermissions: Array<String>
        get() = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
