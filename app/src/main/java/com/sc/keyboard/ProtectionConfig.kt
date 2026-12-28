package com.sc.keyboard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import kotlin.math.ceil

data class TrialStatus(
    val active: Boolean,
    val daysRemaining: Int,
    val durationDays: Int
)

/** Local preferences and key checks shared by settings, receivers, and services. */
object ProtectionConfig {
    const val TURN_OFF_KEY = "2948"
    private const val MASTER_KEY = "4829"
    private const val PREFERENCES = "protection_config"
    private const val KEY_ENABLED = "protection_enabled"
    private const val KEY_ONBOARDING_SHOWN = "onboarding_prompt_shown"
    private const val KEY_TRIAL_STARTED = "trial_started_at"
    private const val KEY_TRIAL_DURATION = "trial_duration_days"
    private const val KEY_BYPASS_WINDOW = "bypass_window_active"
    private const val KEY_BYPASS_WINDOW_AT = "bypass_window_elapsed"
    private const val KEY_MONITOR_START_ERROR = "monitor_start_error"
    private const val KEY_SETUP_PENDING = "setup_pending"
    private const val KEY_SETUP_STAGE = "setup_stage"
    private const val DEFAULT_TRIAL_DAYS = 6
    private const val MAX_TRIAL_DAYS = 365
    private const val BYPASS_WINDOW_MAX_AGE_MS = 10 * 60 * 1000L

    fun isProtectionEnabled(context: Context): Boolean =
        preferences(context).getBoolean(KEY_ENABLED, false)

    fun setProtectionEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isAdminActive(context: Context): Boolean {
        val manager = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        return manager.isAdminActive(ComponentName(context, DeviceAdminReceiver::class.java))
    }

    fun verifyMasterKey(candidate: String): Boolean = candidate == MASTER_KEY

    fun verifyTurnOffKey(candidate: String): Boolean = candidate == TURN_OFF_KEY

    fun wasOnboardingPromptShown(context: Context): Boolean =
        preferences(context).getBoolean(KEY_ONBOARDING_SHOWN, false)

    fun markOnboardingPromptShown(context: Context) {
        preferences(context).edit().putBoolean(KEY_ONBOARDING_SHOWN, true).apply()
    }

    fun ensureTrialStarted(context: Context) {
        val prefs = preferences(context)
        if (!prefs.contains(KEY_TRIAL_STARTED)) {
            prefs.edit().putLong(KEY_TRIAL_STARTED, System.currentTimeMillis()).apply()
        }
    }

    fun trialDurationDays(context: Context): Int =
        preferences(context).getInt(KEY_TRIAL_DURATION, DEFAULT_TRIAL_DAYS)
            .coerceIn(1, MAX_TRIAL_DAYS)

    fun setTrialDurationDays(context: Context, days: Int): Boolean {
        if (days !in 1..MAX_TRIAL_DAYS) return false
        preferences(context).edit().putInt(KEY_TRIAL_DURATION, days).apply()
        return true
    }

    fun trialStatus(context: Context): TrialStatus {
        ensureTrialStarted(context)
        val prefs = preferences(context)
        val durationDays = trialDurationDays(context)
        val startedAt = prefs.getLong(KEY_TRIAL_STARTED, System.currentTimeMillis())
        val remaining = startedAt + durationDays * MILLIS_PER_DAY - System.currentTimeMillis()
        return TrialStatus(
            active = remaining > 0,
            daysRemaining = ceil(remaining.coerceAtLeast(0) / MILLIS_PER_DAY.toDouble()).toInt(),
            durationDays = durationDays
        )
    }

    fun setBypassWindowActive(context: Context, active: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_BYPASS_WINDOW, active)
            .putLong(KEY_BYPASS_WINDOW_AT, if (active) SystemClock.elapsedRealtime() else 0L)
            .apply()
    }

    fun isBypassWindowActive(context: Context): Boolean {
        val prefs = preferences(context)
        if (!prefs.getBoolean(KEY_BYPASS_WINDOW, false)) return false
        val age = SystemClock.elapsedRealtime() - prefs.getLong(KEY_BYPASS_WINDOW_AT, 0L)
        if (age in 0..BYPASS_WINDOW_MAX_AGE_MS) return true
        setBypassWindowActive(context, false)
        return false
    }

    fun clearBypassWindow(context: Context) = setBypassWindowActive(context, false)

    fun setMonitorStartError(context: Context, failed: Boolean) {
        preferences(context).edit().putBoolean(KEY_MONITOR_START_ERROR, failed).apply()
    }

    fun hasMonitorStartError(context: Context): Boolean =
        preferences(context).getBoolean(KEY_MONITOR_START_ERROR, false)

    fun setSetupPending(context: Context, pending: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_SETUP_PENDING, pending)
            .apply()
        if (!pending) setSetupStage(context, SetupStage.NONE)
    }

    fun isSetupPending(context: Context): Boolean =
        preferences(context).getBoolean(KEY_SETUP_PENDING, false)

    fun setSetupStage(context: Context, stage: SetupStage) {
        preferences(context).edit().putString(KEY_SETUP_STAGE, stage.name).apply()
    }

    fun setupStage(context: Context): SetupStage {
        val name = preferences(context).getString(KEY_SETUP_STAGE, SetupStage.NONE.name)
        return SetupStage.entries.firstOrNull { it.name == name } ?: SetupStage.NONE
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    enum class SetupStage {
        NONE,
        ADMIN,
        OVERLAY,
        USAGE_ACCESS
    }

    private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L
}
