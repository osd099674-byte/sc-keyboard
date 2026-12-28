package com.sc.keyboard

import android.content.Context
import android.content.Intent

/** Tracks explicit device-admin activation; no restrictive device policies are requested. */
class DeviceAdminReceiver : android.app.admin.DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        ProtectionConfig.setProtectionEnabled(context, false)
        ProtectionConfig.clearBypassWindow(context)
        context.stopService(Intent(context, KeyboardWatchService::class.java))
        super.onDisabled(context, intent)
    }
}
