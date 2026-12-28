package com.sc.keyboard

import android.content.Context
import android.graphics.Color

enum class KeyboardSizePreset(
    val title: String,
    val scale: Float
) {
    COMPACT("Compact (85%)", 0.85f),
    STANDARD("Standard (100%)", 1.0f),
    TALL("Tall (115%)", 1.15f)
}

enum class KeyboardThemePreset(
    val title: String,
    val backgroundColor: Int,
    val keyColor: Int,
    val accentColor: Int,
    val textColor: Int
) {
    PURE_BLACK(
        "Pure Black",
        Color.rgb(0, 0, 0),
        Color.rgb(20, 20, 20),
        Color.rgb(29, 122, 252),
        Color.rgb(255, 255, 255)
    ),
    CHARCOAL_DARK(
        "Charcoal Dark",
        Color.rgb(18, 18, 18),
        Color.rgb(31, 31, 31),
        Color.rgb(41, 121, 255),
        Color.rgb(245, 245, 245)
    ),
    MIDNIGHT_BLUE(
        "Midnight Blue",
        Color.rgb(11, 25, 44),
        Color.rgb(19, 38, 63),
        Color.rgb(59, 130, 246),
        Color.rgb(226, 232, 240)
    )
}

data class KeyboardAppearanceConfig(
    val sizePreset: KeyboardSizePreset = KeyboardSizePreset.STANDARD,
    val themePreset: KeyboardThemePreset = KeyboardThemePreset.CHARCOAL_DARK
) {
    companion object {
        private const val PREFERENCES = "keyboard_appearance"
        private const val KEY_SIZE = "size_preset"
        private const val KEY_THEME = "theme_preset"

        fun read(context: Context): KeyboardAppearanceConfig {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            return KeyboardAppearanceConfig(
                sizePreset = preferences.getString(KEY_SIZE, null)
                    ?.let { value -> enumValues<KeyboardSizePreset>().firstOrNull { it.name == value } }
                    ?: KeyboardSizePreset.STANDARD,
                themePreset = preferences.getString(KEY_THEME, null)
                    ?.let { value -> enumValues<KeyboardThemePreset>().firstOrNull { it.name == value } }
                    ?: KeyboardThemePreset.CHARCOAL_DARK
            )
        }

        fun save(context: Context, config: KeyboardAppearanceConfig) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SIZE, config.sizePreset.name)
                .putString(KEY_THEME, config.themePreset.name)
                .apply()
        }

        fun saveSizePreset(context: Context, preset: KeyboardSizePreset) {
            save(context, read(context).copy(sizePreset = preset))
        }

        fun saveThemePreset(context: Context, preset: KeyboardThemePreset) {
            save(context, read(context).copy(themePreset = preset))
        }
    }
}
