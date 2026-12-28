package com.sc.keyboard

import android.content.Context
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors

/** Custom keyboard UI with input-session keyword and clipboard guards. */
class SelfControlKeyboardService : InputMethodService() {
    private enum class Mode(val label: String) {
        ENGLISH("English"),
        AMHARIC_PHONETIC("አማ 1"),
        AMHARIC_GEEZ("አማ 2")
    }

    private enum class KeyAction {
        CHARACTER,
        SHIFT,
        BACKSPACE,
        SPACE,
        ENTER,
        PASTE
    }

    private data class Key(
        val label: String,
        val action: KeyAction = KeyAction.CHARACTER,
        val weight: Float = 1f,
        val output: String = label,
        val variants: List<String>? = null
    )

    private var mode = Mode.ENGLISH
    private var selectedVowelOrder = 0
    private var shiftEnabled = false
    private var emojiPanelVisible = false
    private var selectedEmojiCategory = "Smileys"
    private var autoCorrectEnabled = false
    private var vibrationEnabled = false
    private var currentInputBypassed = false
    private var inputSessionGeneration = 0
    private var appearanceConfig = KeyboardAppearanceConfig()
    private lateinit var keywordGuardEngine: KeywordGuardEngine
    private lateinit var alertController: AlertController
    private lateinit var blockedBanner: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val recentEmojis = mutableListOf<String>()
    private val preferences by lazy {
        getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)
    }

    private lateinit var keyboardArea: LinearLayout
    private lateinit var modeSelector: LinearLayout
    private lateinit var suggestionViews: List<TextView>
    private var currentSuggestions: List<String> = emptyList()

    /**
     * Integrators can replace these hooks to observe or extend policy behavior.
     * The default implementation does not filter text or block any input.
     */
    var extensionHooks: KeyboardExtensionHooks = NoOpKeyboardExtensionHooks

    override fun onCreate() {
        super.onCreate()
        keywordGuardEngine = KeywordGuardEngine(this)
        alertController = AlertController(this)
        extensionHooks = (application as? KeyboardExtensionHooksProvider)
            ?.keyboardExtensionHooks
            ?: NoOpKeyboardExtensionHooks
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(hideBannerRunnable)
        alertController.release()
        scanExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        appearanceConfig = KeyboardAppearanceConfig.read(this)
        return createKeyboardView()
    }

    private fun createKeyboardView(): View {
        autoCorrectEnabled = preferences.getBoolean(PREF_AUTO_CORRECT, false)
        vibrationEnabled = preferences.getBoolean(PREF_VIBRATION, false)
        extensionHooks.onAutoCorrectPreferenceChanged(autoCorrectEnabled)
        recentEmojis.clear()
        recentEmojis.addAll(
            preferences.getString(PREF_RECENT_EMOJIS, "")
                .orEmpty()
                .split(EMOJI_SEPARATOR)
                .filter { it.isNotBlank() }
                .take(MAX_RECENT_EMOJIS)
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), verticalDp(5), dp(6), verticalDp(5))
            setBackgroundColor(theme.backgroundColor)
        }
        modeSelector = buildModeSelector()
        root.addView(modeSelector)
        root.addView(buildPreferencesRow())
        blockedBanner = TextView(this).apply {
            text = "Restricted word blocked"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(theme.textColor)
            setBackgroundColor(theme.keyColor)
            visibility = View.GONE
        }
        root.addView(
            blockedBanner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                verticalDp(28)
            )
        )
        root.addView(buildSuggestionStrip())
        keyboardArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(
            keyboardArea,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        renderKeyboardArea()
        refreshSuggestions()
        return root
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        inputSessionGeneration++
        currentInputBypassed = BankingBypassPolicy.shouldBypass(this, attribute)
        if (currentInputBypassed) {
            extensionHooks.onEditorContextChanged(attribute, false, true)
        } else {
            currentInputBypassed = extensionHooks.shouldBypassForSensitiveInput(attribute)
            val filteringEnabled = !currentInputBypassed &&
                extensionHooks.isKeywordFilteringEnabled(attribute)
            extensionHooks.onEditorContextChanged(attribute, filteringEnabled, currentInputBypassed)
        }
        BankingBypassPolicy.setActiveInputBypass(this, currentInputBypassed)
        refreshSuggestions()
    }

    override fun onFinishInput() {
        inputSessionGeneration++
        currentInputBypassed = false
        BankingBypassPolicy.setActiveInputBypass(this, false)
        super.onFinishInput()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        appearanceConfig = KeyboardAppearanceConfig.read(this)
        setInputView(createKeyboardView())
    }

    override fun sendDefaultEditorAction(fromEnterKey: Boolean): Boolean {
        val actionId = currentInputEditorInfo
            ?.imeOptions
            ?.and(EditorInfo.IME_MASK_ACTION)
            ?: return false
        if (actionId == EditorInfo.IME_ACTION_NONE ||
            actionId == EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            return false
        }
        if (!fromEnterKey && actionId !in setOf(
                EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_NEXT,
                EditorInfo.IME_ACTION_DONE,
                EditorInfo.IME_ACTION_PREVIOUS
            )
        ) {
            return false
        }
        return performEditorAction(actionId)
    }

    private fun buildModeSelector(): LinearLayout {
        val row = horizontalRow(heightDp = 42)
        Mode.entries.forEach { keyboardMode ->
            val tab = keyView(
                keyboardMode.label,
                isSelected = mode == keyboardMode,
                textSize = 13f
            )
            tab.setOnClickListener {
                mode = keyboardMode
                emojiPanelVisible = false
                selectedVowelOrder = 0
                shiftEnabled = false
                updateModeSelector()
                renderKeyboardArea()
                refreshSuggestions()
                extensionHooks.onKeyboardModeChanged(keyboardMode.label)
                vibrateIfEnabled()
            }
            row.addView(tab, weightedParams())
        }

        val emojiTab = keyView(
            "😀",
            isSelected = emojiPanelVisible,
            textSize = 19f,
            accessibilityLabel = "Open emoji keyboard"
        )
        emojiTab.setOnClickListener {
            emojiPanelVisible = true
            updateModeSelector()
            renderKeyboardArea()
            refreshSuggestions()
            vibrateIfEnabled()
        }
        row.addView(emojiTab, weightedParams())
        return row
    }

    private fun buildPreferencesRow(): LinearLayout {
        val row = horizontalRow(heightDp = 34)
        val autoCorrect = keyView(autoCorrectLabel(), textSize = 12f)
        autoCorrect.setOnClickListener {
            autoCorrectEnabled = !autoCorrectEnabled
            preferences.edit().putBoolean(PREF_AUTO_CORRECT, autoCorrectEnabled).apply()
            extensionHooks.onAutoCorrectPreferenceChanged(autoCorrectEnabled)
            autoCorrect.text = autoCorrectLabel()
            vibrateIfEnabled()
        }
        row.addView(autoCorrect, weightedParams())

        val vibration = keyView(vibrationLabel(), textSize = 12f)
        vibration.setOnClickListener {
            vibrationEnabled = !vibrationEnabled
            preferences.edit().putBoolean(PREF_VIBRATION, vibrationEnabled).apply()
            vibration.text = vibrationLabel()
            vibrateIfEnabled()
        }
        row.addView(vibration, weightedParams())

        val paste = keyView("Paste", textSize = 12f)
        paste.setOnClickListener {
            handleKey(Key("Paste", KeyAction.PASTE))
            vibrateIfEnabled()
        }
        row.addView(paste, weightedParams())
        return row
    }

    private fun buildSuggestionStrip(): LinearLayout {
        val row = horizontalRow(heightDp = 36)
        suggestionViews = List(3) {
            keyView("", backgroundColor = theme.backgroundColor, textSize = 14f).apply {
                setOnClickListener { index ->
                    val suggestion = (index.tag as? Int)
                        ?.let(currentSuggestions::getOrNull)
                        ?: return@setOnClickListener
                    replaceCurrentWord(suggestion)
                    refreshSuggestions()
                    vibrateIfEnabled()
                }
            }
        }
        suggestionViews.forEachIndexed { index, textView ->
            textView.tag = index
            row.addView(textView, weightedParams())
        }
        return row
    }

    private fun renderKeyboardArea() {
        if (!::keyboardArea.isInitialized) return
        keyboardArea.removeAllViews()
        if (emojiPanelVisible) {
            renderEmojiPanel(keyboardArea)
        } else {
            renderLetterKeyboard(keyboardArea)
        }
    }

    private fun renderLetterKeyboard(parent: LinearLayout) {
        when (mode) {
            Mode.ENGLISH -> renderEnglishKeys(parent)
            Mode.AMHARIC_PHONETIC -> renderPhoneticKeys(parent)
            Mode.AMHARIC_GEEZ -> renderGeEzKeys(parent)
        }
    }

    private fun renderEnglishKeys(parent: LinearLayout) {
        addKeyRow(parent, "qwertyuiop".map { Key(it.toString()) })
        addKeyRow(parent, "asdfghjkl".map { Key(it.toString()) }, horizontalInsetDp = 14)
        addKeyRow(
            parent,
            listOf(Key("⇧", KeyAction.SHIFT, 1.35f)) +
                "zxcvbnm".map { Key(it.toString()) } +
                Key("⌫", KeyAction.BACKSPACE, 1.45f)
        )
        addKeyRow(
            parent,
            listOf(
                Key(",", weight = 1.1f),
                    Key("☺", output = "😀", weight = 1f),
                Key("English", KeyAction.SPACE, weight = 4f, output = " "),
                Key(".", weight = 1.1f),
                Key("↵", KeyAction.ENTER, weight = 1.35f)
            )
        )
    }

    private fun renderPhoneticKeys(parent: LinearLayout) {
        addVowelHelpers(parent)
        addKeyRow(
            parent,
            "qwertyuiop".map { key ->
                val base = AmharicLayouts.phonetic[key.toString()]
                Key(
                    key.toString(),
                    output = AmharicLayouts.phoneticVowels[key.toString()]
                        ?: base?.getOrNull(selectedVowelOrder)
                        ?: key.toString(),
                    variants = base
                )
            }
        )
        addKeyRow(
            parent,
            "asdfghjkl".map { key ->
                val base = AmharicLayouts.phonetic[key.toString()]
                Key(
                    key.toString(),
                    output = AmharicLayouts.phoneticVowels[key.toString()]
                        ?: base?.getOrNull(selectedVowelOrder)
                        ?: key.toString(),
                    variants = base
                )
            },
            horizontalInsetDp = 14
        )
        addKeyRow(
            parent,
            listOf(Key("፡", output = "፡")) +
                "zxcvbnm".map { key ->
                    val base = AmharicLayouts.phonetic[key.toString()]
                    Key(
                        key.toString(),
                        output = AmharicLayouts.phoneticVowels[key.toString()]
                            ?: base?.getOrNull(selectedVowelOrder)
                            ?: key.toString(),
                        variants = base
                    )
                } +
                listOf(Key("⌫", KeyAction.BACKSPACE, 1.45f))
        )
        addKeyRow(
            parent,
            listOf(
                Key(",", output = "፣", weight = 1.1f),
                Key("☺", output = "😀", weight = 1f),
                Key("Space", KeyAction.SPACE, weight = 4f, output = " "),
                Key("።", output = "።", weight = 1.1f),
                Key("↵", KeyAction.ENTER, weight = 1.35f)
            )
        )
    }

    private fun renderGeEzKeys(parent: LinearLayout) {
        addVowelHelpers(parent)
        listOf(
            listOf("ቀ", "በ", "ተ", "ገ", "ደ", "ነ", "ከ", "ሀ", "ሰ", "ሸ"),
            listOf("ለ", "መ", "ረ", "ወ", "ዘ", "የ", "ጠ", "ጨ", "ፈ"),
            listOf("ሐ", "ሠ", "ኀ", "ኘ", "ጰ", "ዐ", "አ", "ኣ", "ቸ", "ጸ", "ኸ")
        ).forEachIndexed { rowIndex, labels ->
            val keys = labels.map { base ->
                val family = AmharicLayouts.familyFor(base)
                Key(
                    base,
                    output = family.getOrNull(selectedVowelOrder) ?: base,
                    variants = family
                )
            }
            addKeyRow(
                parent,
                keys,
                horizontalInsetDp = if (rowIndex == 1) 10 else 0
            )
        }
        addKeyRow(
            parent,
            listOf(
                Key(",", output = "፣", weight = 1.1f),
                Key("☺", output = "😀", weight = 1f),
                Key("Space", KeyAction.SPACE, weight = 4f, output = " "),
                Key("።", output = "።", weight = 1.1f),
                Key("↵", KeyAction.ENTER, weight = 1.35f)
            )
        )
    }

    private fun addVowelHelpers(parent: LinearLayout) {
        val helperLetters = if (mode == Mode.AMHARIC_GEEZ) {
            AmharicLayouts.familyFor("ሀ")
        } else {
            AmharicLayouts.amharicVowels
        }
        val row = horizontalRow(heightDp = 39)
        helperLetters.forEachIndexed { index, letter ->
            val helper = keyView(
                letter,
                isSelected = selectedVowelOrder == index,
                textSize = 15f,
                accessibilityLabel = "Select vowel order ${index + 1} and type $letter"
            )
            helper.setOnClickListener {
                selectedVowelOrder = index
                commitText(letter)
                renderKeyboardArea()
                refreshSuggestions()
                vibrateIfEnabled()
            }
            helper.setOnLongClickListener {
                selectedVowelOrder = index
                renderKeyboardArea()
                true
            }
            row.addView(helper, weightedParams())
        }
        parent.addView(row)
    }

    private fun renderEmojiPanel(parent: LinearLayout) {
        val categoryScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val categoryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        (listOf("Recent") + EmojiCatalog.categories.keys).forEach { category ->
            val chip = keyView(
                category,
                isSelected = selectedEmojiCategory == category,
                textSize = 12f
            )
            chip.setOnClickListener {
                selectedEmojiCategory = category
                renderKeyboardArea()
            }
            categoryRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    verticalDp(36)
                ).apply {
                    marginEnd = dp(4)
                }
            )
        }
        categoryScroll.addView(categoryRow)
        parent.addView(categoryScroll)

        val gridContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val emojiList = if (selectedEmojiCategory == "Recent") {
            recentEmojis
        } else {
            EmojiCatalog.categories[selectedEmojiCategory].orEmpty()
        }
        emojiList.chunked(8).forEach { rowItems -> addEmojiRow(gridContent, rowItems) }
        if (emojiList.isEmpty()) {
            val hint = keyView(
                if (selectedEmojiCategory == "Recent") "No recent emoji" else "No emoji",
                backgroundColor = theme.backgroundColor,
                textSize = 14f
            )
            gridContent.addView(hint, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                verticalDp(42)
            ))
        }
        val gridScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(gridContent)
        }
        parent.addView(
            gridScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                verticalDp(156)
            )
        )

        addKeyRow(
            parent,
            listOf(
                Key("ABC", weight = 1.4f, output = ""),
                Key("⌫", KeyAction.BACKSPACE, weight = 1.3f),
                Key("Space", KeyAction.SPACE, weight = 3.5f, output = " "),
                Key("↵", KeyAction.ENTER, weight = 1.3f)
            )
        )
    }

    private fun addEmojiRow(parent: LinearLayout, emojis: List<String>) {
        val row = horizontalRow(heightDp = 40)
        emojis.take(8).forEach { emoji ->
            val isPlaceholder = emoji == "No recent emoji"
            val cell = keyView(
                emoji,
                backgroundColor = theme.backgroundColor,
                textSize = if (isPlaceholder) 12f else 22f,
                accessibilityLabel = if (isPlaceholder) emoji else "Insert $emoji"
            )
            if (!isPlaceholder) {
                cell.setOnClickListener {
                    commitText(emoji)
                    rememberEmoji(emoji)
                    renderKeyboardArea()
                    refreshSuggestions()
                    vibrateIfEnabled()
                }
            }
            row.addView(cell, weightedParams())
        }
        repeat((8 - emojis.size.coerceAtMost(8)).coerceAtLeast(0)) {
            row.addView(View(this), weightedParams())
        }
        parent.addView(row)
    }

    private fun addKeyRow(
        parent: LinearLayout,
        keys: List<Key>,
        horizontalInsetDp: Int = 0
    ) {
        val row = horizontalRow(heightDp = 49)
        row.setPadding(
            dp(horizontalInsetDp),
            verticalDp(2),
            dp(horizontalInsetDp),
            verticalDp(2)
        )
        keys.forEach { key ->
            val view = keyView(
                labelForKey(key),
                isSelected = (key.action == KeyAction.SHIFT && shiftEnabled) ||
                    key.action == KeyAction.ENTER,
                textSize = when {
                    key.label.length > 2 -> 12f
                    key.label == "☺" -> 20f
                    else -> 18f
                }
            )
            view.setOnClickListener {
                handleKey(key)
                vibrateIfEnabled()
            }
            if (key.variants != null && key.variants.size > 1) {
                view.setOnLongClickListener {
                    showVariantPicker(view, key)
                    true
                }
            }
            row.addView(view, weightedParams(key.weight))
        }
        parent.addView(row)
    }

    private fun labelForKey(key: Key): String {
        if (key.action == KeyAction.CHARACTER && mode == Mode.ENGLISH && shiftEnabled) {
            return key.label.uppercase(Locale.ROOT)
        }
        if (key.action == KeyAction.CHARACTER &&
            mode == Mode.AMHARIC_GEEZ &&
            key.variants != null
        ) {
            return key.output
        }
        return key.label
    }

    private fun handleKey(key: Key) {
        when (key.action) {
            KeyAction.SHIFT -> {
                shiftEnabled = !shiftEnabled
                renderKeyboardArea()
            }
            KeyAction.BACKSPACE -> deleteBeforeCursor()
            KeyAction.SPACE -> commitSpace()
            KeyAction.ENTER -> handleEnter()
            KeyAction.PASTE -> pasteFromClipboard()
            KeyAction.CHARACTER -> {
                if (key.label == "☺") {
                    emojiPanelVisible = true
                    updateModeSelector()
                    renderKeyboardArea()
                    refreshSuggestions()
                    return
                }
                if (key.label == "ABC" && emojiPanelVisible) {
                    emojiPanelVisible = false
                    updateModeSelector()
                    renderKeyboardArea()
                    refreshSuggestions()
                    return
                }
                val text = if (mode == Mode.ENGLISH && shiftEnabled && key.output.length == 1) {
                    key.output.uppercase(Locale.ROOT)
                } else {
                    key.output
                }
                commitText(text)
                if (shiftEnabled && mode == Mode.ENGLISH) {
                    shiftEnabled = false
                    renderKeyboardArea()
                }
                refreshSuggestions()
            }
        }
    }

    private fun showVariantPicker(anchor: View, key: Key) {
        val variants = key.variants ?: return
        val popup = android.widget.PopupMenu(this, anchor)
        variants.forEachIndexed { index, variant ->
            popup.menu.add(0, index, index, variant)
        }
        popup.setOnMenuItemClickListener { item ->
            selectedVowelOrder = item.itemId
            commitText(variants[item.itemId])
            renderKeyboardArea()
            refreshSuggestions()
            vibrateIfEnabled()
            true
        }
        popup.show()
    }

    private fun updateModeSelector() {
        if (::modeSelector.isInitialized) {
            for (index in Mode.entries.indices) {
                (modeSelector.getChildAt(index) as? TextView)?.apply {
                    isSelected = Mode.entries[index] == mode && !emojiPanelVisible
                    setBackground(keyBackground(isSelected))
                }
            }
            (modeSelector.getChildAt(Mode.entries.size) as? TextView)?.apply {
                isSelected = emojiPanelVisible
                setBackground(keyBackground(isSelected))
            }
        }
    }

    private fun refreshSuggestions() {
        if (!::suggestionViews.isInitialized) return
        currentSuggestions = if (emojiPanelVisible || isSensitiveEditor()) {
            emptyList()
        } else {
            val suggestions = findSuggestions(currentWord())
            if (isCurrentInputBypassed()) {
                suggestions
            } else {
                suggestions.filterNot(keywordGuardEngine::isRestricted)
            }
        }
        suggestionViews.forEachIndexed { index, view ->
            view.text = currentSuggestions.getOrNull(index).orEmpty()
            view.isEnabled = view.text.isNotEmpty()
            view.contentDescription = view.text.toString().takeIf { it.isNotEmpty() }
                ?.let { "Suggestion $it" }
                ?: "No suggestion"
        }
    }

    private fun findSuggestions(word: String): List<String> {
        if (word.isBlank()) return emptyList()
        val candidates = when (mode) {
            Mode.ENGLISH -> SuggestionLexicon.english
            Mode.AMHARIC_PHONETIC, Mode.AMHARIC_GEEZ -> SuggestionLexicon.amharic
        }
        return candidates.asSequence()
            .filter { it.startsWith(word, ignoreCase = mode == Mode.ENGLISH) }
            .distinct()
            .take(3)
            .toList()
            .ifEmpty { listOf(word) }
    }

    private fun replaceCurrentWord(replacement: String) {
        val connection = currentInputConnection ?: return
        if (!isCurrentInputBypassed() && keywordGuardEngine.isRestricted(replacement)) {
            showBlockedAlert()
            return
        }
        val length = currentWord().length
        if (length > 0) connection.deleteSurroundingText(length, 0)
        connection.commitText(replacement, 1)
        refreshSuggestions()
    }

    private fun currentWord(): String {
        val beforeCursor = currentInputConnection
            ?.getTextBeforeCursor(MAX_WORD_CONTEXT, 0)
            ?.toString()
            .orEmpty()
        return beforeCursor.takeLastWhile(::isWordCharacter)
    }

    private fun isWordCharacter(character: Char): Boolean =
        character.isLetter() || character == '\'' || character == '’'

    private fun commitSpace() {
        val connection = currentInputConnection ?: return
        val blocked = guardCompletedWordBeforeCursor()
        if (!blocked && autoCorrectEnabled && mode == Mode.ENGLISH && !isSensitiveEditor()) {
            val word = currentWord()
            if (word.isNotEmpty()) {
                extensionHooks.correctWord(word, currentInputEditorInfo)?.let(::replaceCurrentWord)
            }
        }
        connection.commitText(" ", 1)
        refreshSuggestions()
    }

    private fun handleEnter() {
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        if (action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            performEditorAction(action)
        } else {
            if (!guardEditorTextBeforeAction()) {
                currentInputConnection?.commitText("\n", 1)
            }
        }
    }

    private fun deleteBeforeCursor() {
        val connection = currentInputConnection ?: return
        val selectedText = connection.getSelectedText(0)
        if (!selectedText.isNullOrEmpty()) {
            connection.commitText("", 1)
        } else {
            val beforeCursor = connection.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (beforeCursor.isNotEmpty()) {
                val codePointCount = Character.charCount(beforeCursor.codePointBefore(beforeCursor.length))
                connection.deleteSurroundingText(codePointCount, 0)
            }
        }
        refreshSuggestions()
    }

    private fun commitText(text: String) {
        if (text.isNotEmpty() && startsWithWordBoundary(text)) {
            guardCompletedWordBeforeCursor()
        }
        currentInputConnection?.commitText(text, 1)
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        val clip = clipboard.primaryClip
        if (clip == null || clip.itemCount == 0) {
            if (isCurrentInputBypassed()) {
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
            } else {
                showBanner("No text in clipboard")
            }
            return
        }

        val text = buildString {
            for (index in 0 until clip.itemCount) {
                if (isNotEmpty()) append('\n')
                append(clip.getItemAt(index).coerceToText(this@SelfControlKeyboardService))
            }
        }
        if (isCurrentInputBypassed()) {
            currentInputConnection?.commitText(text, 1)
            refreshSuggestions()
            return
        }
        if (text.isEmpty()) {
            showBanner("Clipboard has no text")
            return
        }

        val session = inputSessionGeneration
        if (text.length > KeywordGuardEngine.ASYNC_SCAN_THRESHOLD) {
            showBanner("Checking clipboard…")
        }
        keywordGuardEngine.scan(text, scanExecutor) { match ->
            mainHandler.post {
                if (session != inputSessionGeneration || currentInputConnection == null) {
                    return@post
                }
                if (match != null) {
                    showBlockedAlert()
                } else {
                    currentInputConnection?.commitText(text, 1)
                    refreshSuggestions()
                }
            }
        }
    }

    private fun guardCompletedWordBeforeCursor(): Boolean {
        if (isCurrentInputBypassed()) return false
        val connection = currentInputConnection ?: return false
        val before = connection.getTextBeforeCursor(MAX_GUARD_CONTEXT, 0)
            ?.toString()
            .orEmpty()
        val match = keywordGuardEngine.findMatchAtWordEnd(before) ?: return false
        val matchedLength = match.end - match.start
        if (before.length == match.end) {
            connection.deleteSurroundingText(matchedLength, 0)
        } else {
            deleteMatchRelativeToCursor(connection, match, before.length)
        }
        showBlockedAlert()
        refreshSuggestions()
        return true
    }

    private fun guardEditorTextBeforeAction(): Boolean {
        if (isCurrentInputBypassed()) return false
        val connection = currentInputConnection ?: return false
        val before = connection.getTextBeforeCursor(MAX_GUARD_CONTEXT, 0)
            ?.toString()
            .orEmpty()
        val after = connection.getTextAfterCursor(MAX_GUARD_CONTEXT, 0)
            ?.toString()
            .orEmpty()
        val match = keywordGuardEngine.findMatch(before + after) ?: return false
        deleteMatchRelativeToCursor(connection, match, before.length)
        showBlockedAlert()
        refreshSuggestions()
        return true
    }

    private fun deleteMatchRelativeToCursor(
        connection: InputConnection,
        match: KeywordMatch,
        beforeLength: Int
    ) {
        if (match.end == beforeLength) {
            connection.deleteSurroundingText(match.end - match.start, 0)
            return
        }
        if (match.start == beforeLength) {
            connection.deleteSurroundingText(0, match.end - match.start)
            return
        }

        val extractedText = connection.getExtractedText(
            ExtractedTextRequest().apply {
                hintMaxChars = MAX_EXTRACTED_TEXT
                hintMaxLines = 100
            },
            0
        ) ?: return
        val cursor = extractedText.startOffset + extractedText.selectionStart
        val selectionStart = cursor - beforeLength + match.start
        val selectionEnd = cursor - beforeLength + match.end
        if (selectionStart < extractedText.startOffset ||
            selectionEnd > extractedText.startOffset + (extractedText.text?.length ?: 0)
        ) {
            return
        }
        if (!connection.setSelection(selectionStart, selectionEnd)) return
        if (connection.commitText("", 1)) {
            val newCursor = when {
                cursor >= selectionEnd -> cursor - (selectionEnd - selectionStart)
                cursor > selectionStart -> selectionStart
                else -> cursor
            }
            connection.setSelection(newCursor, newCursor)
        }
    }

    private fun performEditorAction(actionId: Int): Boolean {
        if (guardEditorTextBeforeAction()) return true
        return currentInputConnection?.performEditorAction(actionId) ?: false
    }

    private fun showBlockedAlert() {
        showBanner("Restricted word blocked")
        alertController.alert()
    }

    private fun showBanner(message: String) {
        if (!::blockedBanner.isInitialized) return
        blockedBanner.removeCallbacks(hideBannerRunnable)
        blockedBanner.text = message
        blockedBanner.visibility = View.VISIBLE
        mainHandler.postDelayed(hideBannerRunnable, BANNER_DURATION_MS)
    }

    private fun isCurrentInputBypassed(): Boolean =
        currentInputBypassed ||
            (currentInputEditorInfo?.inputType?.let(BankingBypassPolicy::isPasswordInput) == true)

    private fun startsWithWordBoundary(text: String): Boolean {
        val firstCodePoint = text.codePointAt(0)
        return !Character.isLetterOrDigit(firstCodePoint)
    }

    private fun rememberEmoji(emoji: String) {
        recentEmojis.remove(emoji)
        recentEmojis.add(0, emoji)
        while (recentEmojis.size > MAX_RECENT_EMOJIS) recentEmojis.removeLast()
        preferences.edit()
            .putString(PREF_RECENT_EMOJIS, recentEmojis.joinToString(EMOJI_SEPARATOR))
            .apply()
    }

    private fun isSensitiveEditor(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        return BankingBypassPolicy.isPasswordInput(inputType)
    }

    private fun autoCorrectLabel() = if (autoCorrectEnabled) "Auto-correct ON" else "Auto-correct OFF"

    private fun vibrationLabel() = if (vibrationEnabled) "Vibration ON" else "Vibration OFF"

    private fun vibrateIfEnabled() {
        if (!vibrationEnabled) return
        getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun horizontalRow(heightDp: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                verticalDp(heightDp)
            )
        }

    private fun keyView(
        label: String,
        isSelected: Boolean = false,
        backgroundColor: Int? = null,
        textSize: Float = 17f,
        accessibilityLabel: String = label
    ): TextView = TextView(this).apply {
        text = label
        setTextColor(theme.textColor)
        this.textSize = textSize
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(3), verticalDp(2), dp(3), verticalDp(2))
        contentDescription = accessibilityLabel
        isClickable = true
        isFocusable = true
        background = backgroundColor?.let(::plainBackground)
            ?: keyBackground(isSelected)
    }

    private fun keyBackground(isSelected: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(7).toFloat()
            setColor(if (isSelected) theme.accentColor else theme.keyColor)
        }

    private fun plainBackground(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(7).toFloat()
            setColor(color)
        }

    private fun weightedParams(weight: Float = 1f) =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(dp(2), verticalDp(2), dp(2), verticalDp(2))
        }

    private fun verticalDp(value: Int): Int =
        (value * resources.displayMetrics.density * appearanceConfig.sizePreset.scale).toInt()

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private val theme: KeyboardThemePreset
        get() = appearanceConfig.themePreset

    companion object {
        private const val MAX_WORD_CONTEXT = 64
        private const val MAX_GUARD_CONTEXT = 4_096
        private const val MAX_EXTRACTED_TEXT = 8_192
        private const val BANNER_DURATION_MS = 2_500L
        private const val MAX_RECENT_EMOJIS = 24
        private const val EMOJI_SEPARATOR = '\u001F'
        private const val PREF_AUTO_CORRECT = "auto_correct_enabled"
        private const val PREF_VIBRATION = "vibration_enabled"
        private const val PREF_RECENT_EMOJIS = "recent_emojis"

    }

    private val hideBannerRunnable = Runnable {
        if (::blockedBanner.isInitialized) blockedBanner.visibility = View.GONE
    }
}
