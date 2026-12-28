package com.sc.keyboard

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.util.Locale

/** Password/PIN and allowlisted banking editors never pass through keyword guards. */
object BankingBypassPolicy {
    private const val PREFERENCES = "banking_bypass"
    private const val KEY_PACKAGES = "allowed_packages"

    val defaultAllowedPackages: Set<String> = linkedSetOf(
        "com.combanketh.mobilebanking",
        "com.ethiotelecom.telebirr",
        "com.boa.boamobilebanking",
        "com.dashen.dashensuperapp",
        "com.awashbank.mobilebanking"
    )

    fun shouldBypass(context: Context, editorInfo: EditorInfo): Boolean =
        isPasswordInput(editorInfo.inputType) ||
            isAllowedPackage(context, editorInfo.packageName)

    fun isPasswordInput(inputType: Int): Boolean {
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun allowedPackages(context: Context): Set<String> {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val stored = preferences.getStringSet(KEY_PACKAGES, null)
            ?: return defaultAllowedPackages
        return stored.mapNotNull(::normalizePackageName).toSet()
    }

    fun saveAllowedPackages(context: Context, packages: Collection<String>) {
        val normalized = packages.mapNotNull(::normalizePackageName).toSet()
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_PACKAGES, normalized)
            .apply()
    }

    fun setActiveInputBypass(context: Context, active: Boolean) {
        ProtectionConfig.setBypassWindowActive(context, active)
    }

    fun isActiveInputBypass(context: Context): Boolean =
        ProtectionConfig.isBypassWindowActive(context)

    private fun isAllowedPackage(context: Context, packageName: String?): Boolean {
        val candidate = packageName?.let(::normalizePackageName) ?: return false
        return candidate in allowedPackages(context)
    }

    private fun normalizePackageName(packageName: String): String? =
        packageName.trim().lowercase(Locale.ROOT).takeIf(String::isNotEmpty)
}
