package com.sc.keyboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Restarts only protection that the user explicitly enabled. */
class ProtectionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        ProtectionConfig.clearBypassWindow(context)
        if (!ProtectionConfig.isProtectionEnabled(context) ||
            !ProtectionConfig.isAdminActive(context) ||
            !Settings.canDrawOverlays(context)
        ) {
            return
        }

        val serviceIntent = Intent(context, KeyboardWatchService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            ProtectionConfig.setMonitorStartError(context, false)
        } catch (_: IllegalStateException) {
            ProtectionConfig.setMonitorStartError(context, true)
        } catch (_: SecurityException) {
            ProtectionConfig.setMonitorStartError(context, true)
        }
    }
}
