package com.sc.keyboard

import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.content.res.Resources
import java.util.Random

enum class AlertMode(val label: String) {
    MODE_AUDIO("Audio"),
    MODE_VIBRATION("4-second vibration")
}

/** Plays one configured alert without letting media errors affect keyword blocking. */
class AlertController(context: Context) {
    private val appContext = context.applicationContext
    private var mediaPlayer: MediaPlayer? = null

    fun alert() {
        if (AlertMode.MODE_AUDIO == readMode(appContext)) {
            if (!playRandomPrayer()) vibrate()
        } else {
            release()
            vibrate()
        }
    }

    fun release() {
        mediaPlayer?.let(::releasePlayer)
        mediaPlayer = null
    }

    private fun playRandomPrayer(): Boolean {
        val current = mediaPlayer
        try {
            if (current?.isPlaying == true) return true
        } catch (_: IllegalStateException) {
            release()
        }
        release()

        // Resolve by name so the project compiles before the optional MP3s are added.
        val availableResources = listOf("prayer_1", "prayer_2")
            .map { name ->
                appContext.resources.getIdentifier(name, "raw", appContext.packageName)
            }
            .filter { it != 0 }
        if (availableResources.isEmpty()) return false
        val resourceId = availableResources[Random().nextInt(availableResources.size)]

        val player = try {
            MediaPlayer.create(appContext, resourceId)
        } catch (_: Resources.NotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        } ?: return false
        mediaPlayer = player
        return try {
            player.setOnCompletionListener { completed -> releasePlayer(completed) }
            player.setOnErrorListener { failed, _, _ ->
                releasePlayer(failed)
                vibrate()
                true
            }
            player.start()
            true
        } catch (_: IllegalStateException) {
            releasePlayer(player)
            false
        } catch (_: IllegalArgumentException) {
            releasePlayer(player)
            false
        } catch (_: SecurityException) {
            releasePlayer(player)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val vibrator = appContext.getSystemService(Vibrator::class.java) ?: return
        try {
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        ALERT_VIBRATION_DURATION_MS,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } else {
                vibrator.vibrate(ALERT_VIBRATION_DURATION_MS)
            }
        } catch (_: SecurityException) {
            // Blocking has already happened; an unavailable alert must not undo it.
        }
    }

    private fun releasePlayer(player: MediaPlayer) {
        if (mediaPlayer === player) mediaPlayer = null
        player.setOnCompletionListener(null)
        player.setOnErrorListener(null)
        player.release()
    }

    companion object {
        private const val PREFERENCES = "keyword_guard"
        private const val ALERT_MODE = "alert_mode"
        private const val ALERT_VIBRATION_DURATION_MS = 4_000L

        fun readMode(context: Context): AlertMode {
            val name = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(ALERT_MODE, AlertMode.MODE_VIBRATION.name)
            return AlertMode.entries.firstOrNull { it.name == name }
                ?: AlertMode.MODE_VIBRATION
        }

        fun saveMode(context: Context, mode: AlertMode) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(ALERT_MODE, mode.name)
                .apply()
        }
    }
}
