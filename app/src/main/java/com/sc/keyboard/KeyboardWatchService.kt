package com.sc.keyboard

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** User-enabled foreground monitor for input-method selection changes. */
class KeyboardWatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var alertController: AlertController? = null
    private var overlayView: LinearLayout? = null
    private var mismatchActive = false
    private var lastAlertAt = 0L

    private val monitor = object : Runnable {
        override fun run() {
            if (!ProtectionConfig.isProtectionEnabled(this@KeyboardWatchService) ||
                !ProtectionConfig.isAdminActive(this@KeyboardWatchService)
            ) {
                stopSelf()
                return
            }

            if (BankingBypassPolicy.isActiveInputBypass(this@KeyboardWatchService)) {
                mismatchActive = false
                removeWarningOverlay()
            } else {
                val switchedAway = !isScKeyboardDefault()
                val settingsOpen = switchedAway && isSettingsForeground()
                if (switchedAway || settingsOpen) {
                    showWarningOverlay()
                    val now = System.currentTimeMillis()
                    val repeatInterval = if (settingsOpen) {
                        SETTINGS_ALERT_REPEAT_INTERVAL_MS
                    } else {
                        ALERT_REPEAT_INTERVAL_MS
                    }
                    if (!mismatchActive || now - lastAlertAt >= repeatInterval) {
                        alertController?.alert()
                        lastAlertAt = now
                    }
                    mismatchActive = true
                } else {
                    mismatchActive = false
                    removeWarningOverlay()
                }
            }
            handler.postDelayed(this, MONITOR_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        alertController = AlertController(this)
        createNotificationChannel()
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ProtectionConfig.isProtectionEnabled(this) || !ProtectionConfig.isAdminActive(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        handler.removeCallbacks(monitor)
        handler.post(monitor)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(monitor)
        removeWarningOverlay()
        alertController?.release()
        alertController = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isScKeyboardDefault(): Boolean {
        val setting = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: return false
        val current = android.content.ComponentName.unflattenFromString(setting) ?: return false
        return current.packageName == packageName &&
            current.className == SelfControlKeyboardService::class.java.name
    }

    private fun isSettingsForeground(): Boolean {
        if (!hasUsageStatsAccess()) return false
        val usageStats = getSystemService(UsageStatsManager::class.java) ?: return false
        val end = System.currentTimeMillis()
        val events = usageStats.queryEvents(end - USAGE_EVENT_LOOKBACK_MS, end)
        val event = UsageEvents.Event()
        var mostRecentForegroundPackage: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            ) {
                mostRecentForegroundPackage = event.packageName
            }
        }
        return mostRecentForegroundPackage == SETTINGS_PACKAGE
    }

    private fun hasUsageStatsAccess(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return false
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun showWarningOverlay() {
        if (overlayView != null || !Settings.canDrawOverlays(this)) return
        val windowManager = getSystemService(WindowManager::class.java) ?: return
        val theme = KeyboardAppearanceConfig.read(this).themePreset
        val warning = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(theme.backgroundColor)
            addView(
                TextView(this@KeyboardWatchService).apply {
                    text = "SC keyboard protection is active"
                    textSize = 15f
                    setTextColor(theme.textColor)
                    gravity = Gravity.CENTER
                    setPadding(0, 0, 0, dp(8))
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                Button(this@KeyboardWatchService).apply {
                    text = "Open keyboard picker"
                    setTextColor(Color.WHITE)
                    setBackgroundColor(theme.accentColor)
                    setOnClickListener {
                        val inputMethodManager =
                            this@KeyboardWatchService.getSystemService(
                                Context.INPUT_METHOD_SERVICE
                            ) as? android.view.inputmethod.InputMethodManager
                        inputMethodManager?.showInputMethodPicker()
                    }
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val layoutParams = WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(36)
        }
        try {
            windowManager.addView(warning, layoutParams)
            overlayView = warning
        } catch (_: WindowManager.BadTokenException) {
            ProtectionConfig.setMonitorStartError(this, true)
        } catch (_: SecurityException) {
            ProtectionConfig.setMonitorStartError(this, true)
        }
    }

    private fun removeWarningOverlay() {
        val warning = overlayView ?: return
        val windowManager = getSystemService(WindowManager::class.java)
        if (windowManager != null) {
            try {
                windowManager.removeView(warning)
            } catch (_: IllegalArgumentException) {
                // The window may already have been removed by the system.
            }
        }
        overlayView = null
    }

    private fun startForegroundCompat() {
        val notification = Notification.Builder(this, NOTIFICATION_CHANNEL)
            .setContentTitle("SC keyboard protection")
            .setContentText("Monitoring keyboard selection while protection is enabled")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                NOTIFICATION_CHANNEL,
                "Keyboard protection",
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val NOTIFICATION_CHANNEL = "keyboard_protection"
        private const val NOTIFICATION_ID = 2948
        private const val MONITOR_INTERVAL_MS = 2_500L
        private const val ALERT_REPEAT_INTERVAL_MS = 30_000L
        private const val SETTINGS_ALERT_REPEAT_INTERVAL_MS = 8_000L
        private const val USAGE_EVENT_LOOKBACK_MS = 6_000L
        private const val SETTINGS_PACKAGE = "com.android.settings"
    }
}
