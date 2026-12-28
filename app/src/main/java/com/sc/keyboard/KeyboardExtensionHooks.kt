package com.sc.keyboard

import android.view.inputmethod.EditorInfo

/**
 * Optional integration hooks for app-level filtering and sensitive-context
 * policies. The default implementation leaves behavior to the keyboard engine.
 */
interface KeyboardExtensionHooks {
    fun isKeywordFilteringEnabled(editorInfo: EditorInfo): Boolean = false

    fun shouldBypassForSensitiveInput(editorInfo: EditorInfo): Boolean = false

    fun onEditorContextChanged(
        editorInfo: EditorInfo,
        keywordFilteringEnabled: Boolean,
        bypassSensitiveInput: Boolean
    ) = Unit

    fun onKeyboardModeChanged(modeLabel: String) = Unit

    fun onAutoCorrectPreferenceChanged(enabled: Boolean) = Unit

    /** Return a replacement word, or null to leave the user's text unchanged. */
    fun correctWord(word: String, editorInfo: EditorInfo?): String? = null
}

object NoOpKeyboardExtensionHooks : KeyboardExtensionHooks

/** An application can implement this interface to supply its keyboard hooks. */
interface KeyboardExtensionHooksProvider {
    val keyboardExtensionHooks: KeyboardExtensionHooks
}
