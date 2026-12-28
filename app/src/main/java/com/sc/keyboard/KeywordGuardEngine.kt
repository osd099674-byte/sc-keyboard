package com.sc.keyboard

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executor

data class KeywordMatch(
    val keyword: String,
    val start: Int,
    val end: Int
)

/**
 * Stores the user's restricted words and matches whole words/phrases after
 * case-folding and ignoring whitespace and punctuation.
 */
class KeywordGuardEngine(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES,
        Context.MODE_PRIVATE
    )

    fun keywords(): Set<String> {
        val stored = preferences.getStringSet(KEYWORDS, null) ?: DEFAULT_KEYWORDS
        return stored.toSet()
    }

    fun addKeyword(value: String): Boolean {
        val word = value.trim()
        if (normalize(word).isEmpty()) return false
        val current = keywords().toMutableSet()
        if (current.any { normalize(it) == normalize(word) }) return false
        current.add(word)
        saveKeywords(current)
        return true
    }

    fun removeKeyword(value: String, turnOffKey: String): Boolean {
        if (!ProtectionConfig.verifyTurnOffKey(turnOffKey)) return false
        val current = keywords().toMutableSet()
        current.remove(value)
        saveKeywords(current)
        return true
    }

    fun areKeywordsVisible(): Boolean =
        preferences.getBoolean(KEYWORDS_VISIBLE, true)

    fun setKeywordsVisible(visible: Boolean) {
        preferences.edit().putBoolean(KEYWORDS_VISIBLE, visible).apply()
    }

    fun findMatch(text: String): KeywordMatch? {
        if (text.isEmpty()) return null
        val normalizedText = normalizeWithOffsets(text)
        if (normalizedText.value.isEmpty()) return null

        return keywords().asSequence()
            .map { keyword -> keyword to normalize(keyword) }
            .filter { (_, normalizedKeyword) -> normalizedKeyword.isNotEmpty() }
            .mapNotNull { (keyword, normalizedKeyword) ->
                findMatch(text, normalizedText, keyword, normalizedKeyword)
            }
            .minByOrNull(KeywordMatch::start)
    }

    /** Finds a match ending at the last word before a cursor-side delimiter. */
    fun findMatchAtWordEnd(textBeforeCursor: String): KeywordMatch? {
        val lastWordEnd = lastWordEnd(textBeforeCursor)
        if (lastWordEnd < 0) return null
        val normalizedText = normalizeWithOffsets(textBeforeCursor)
        return keywords().asSequence()
            .map { keyword -> keyword to normalize(keyword) }
            .filter { (_, normalizedKeyword) -> normalizedKeyword.isNotEmpty() }
            .mapNotNull { (keyword, normalizedKeyword) ->
                findMatchEndingAt(
                    textBeforeCursor,
                    normalizedText,
                    keyword,
                    normalizedKeyword,
                    lastWordEnd
                )
            }
            .minByOrNull(KeywordMatch::start)
    }

    fun isRestricted(text: String): Boolean = findMatch(text) != null

    /**
     * Scans short content inline and dispatches long scans to the supplied
     * background executor. The callback runs on the scanning thread.
     */
    fun scan(
        text: String,
        backgroundExecutor: Executor,
        callback: (KeywordMatch?) -> Unit
    ) {
        if (text.length <= ASYNC_SCAN_THRESHOLD) {
            callback(findMatch(text))
        } else {
            backgroundExecutor.execute { callback(findMatchStreaming(text)) }
        }
    }

    private fun saveKeywords(values: Set<String>) {
        preferences.edit().putStringSet(KEYWORDS, values).apply()
    }

    private fun findMatchStreaming(text: String): KeywordMatch? {
        val matchers = keywords().mapNotNull { keyword ->
            val pattern = normalize(keyword)
            if (pattern.isEmpty()) null else PatternMatcher(keyword, pattern, prefixTable(pattern))
        }
        if (matchers.isEmpty()) return null

        val maxPatternLength = matchers.maxOf { it.patternLength }
        val ringStarts = IntArray(maxPatternLength)
        val ringEnds = IntArray(maxPatternLength)
        var normalizedIndex = 0
        var textIndex = 0

        while (textIndex < text.length) {
            val codePoint = text.codePointAt(textIndex)
            val originalEnd = textIndex + Character.charCount(codePoint)
            val normalizedCodePoint = Normalizer.normalize(
                String(Character.toChars(codePoint)),
                Normalizer.Form.NFKC
            ).lowercase(Locale.ROOT)
            for (character in normalizedCodePoint) {
                if (!character.isLetterOrDigit()) continue
                val ringIndex = normalizedIndex % maxPatternLength
                ringStarts[ringIndex] = textIndex
                ringEnds[ringIndex] = originalEnd

                for (matcher in matchers) {
                    while (matcher.matched > 0 &&
                        matcher.pattern[matcher.matched] != character
                    ) {
                        matcher.matched = matcher.prefix[matcher.matched - 1]
                    }
                    if (matcher.pattern[matcher.matched] == character) matcher.matched++
                    if (matcher.matched == matcher.patternLength) {
                        val firstIndex = normalizedIndex - matcher.patternLength + 1
                        val start = ringStarts[firstIndex % maxPatternLength]
                        val end = ringEnds[ringIndex]
                        if (!isWordCharacterBefore(text, start) && !isWordCharacterAt(text, end)) {
                            return KeywordMatch(matcher.keyword, start, end)
                        }
                        matcher.matched = matcher.prefix[matcher.matched - 1]
                    }
                }
                normalizedIndex++
            }
            textIndex = originalEnd
        }
        return null
    }

    private fun prefixTable(pattern: String): IntArray {
        val prefix = IntArray(pattern.length)
        var matched = 0
        for (index in 1 until pattern.length) {
            while (matched > 0 && pattern[matched] != pattern[index]) {
                matched = prefix[matched - 1]
            }
            if (pattern[matched] == pattern[index]) matched++
            prefix[index] = matched
        }
        return prefix
    }

    private fun findMatch(
        text: String,
        normalizedText: NormalizedText,
        originalKeyword: String,
        normalizedKeyword: String
    ): KeywordMatch? {
        var searchFrom = 0
        while (searchFrom < normalizedText.value.length) {
            val normalizedStart = normalizedText.value.indexOf(normalizedKeyword, searchFrom)
            if (normalizedStart < 0) return null
            val normalizedEnd = normalizedStart + normalizedKeyword.length
            val originalStart = normalizedText.starts[normalizedStart]
            val originalEnd = normalizedText.ends[normalizedEnd - 1]
            if (!isWordCharacterBefore(text, originalStart) &&
                !isWordCharacterAt(text, originalEnd)
            ) {
                return KeywordMatch(originalKeyword, originalStart, originalEnd)
            }
            searchFrom = normalizedStart + 1
        }
        return null
    }

    private fun findMatchEndingAt(
        text: String,
        normalizedText: NormalizedText,
        originalKeyword: String,
        normalizedKeyword: String,
        targetEnd: Int
    ): KeywordMatch? {
        var searchFrom = 0
        while (searchFrom < normalizedText.value.length) {
            val normalizedStart = normalizedText.value.indexOf(normalizedKeyword, searchFrom)
            if (normalizedStart < 0) return null
            val normalizedEnd = normalizedStart + normalizedKeyword.length
            val originalStart = normalizedText.starts[normalizedStart]
            val originalEnd = normalizedText.ends[normalizedEnd - 1]
            if (originalEnd == targetEnd &&
                !isWordCharacterBefore(text, originalStart) &&
                !isWordCharacterAt(text, originalEnd)
            ) {
                return KeywordMatch(originalKeyword, originalStart, originalEnd)
            }
            searchFrom = normalizedStart + 1
        }
        return null
    }

    private fun normalizeWithOffsets(text: String): NormalizedText {
        val normalized = StringBuilder()
        var starts = IntArray(64)
        var ends = IntArray(64)
        var mappedLength = 0
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val originalEnd = index + Character.charCount(codePoint)
            val normalizedCodePoint = Normalizer.normalize(
                String(Character.toChars(codePoint)),
                Normalizer.Form.NFKC
            ).lowercase(Locale.ROOT)
            normalizedCodePoint.forEach { character ->
                if (character.isLetterOrDigit()) {
                    if (mappedLength == starts.size) {
                        val newSize = starts.size * 2
                        starts = starts.copyOf(newSize)
                        ends = ends.copyOf(newSize)
                    }
                    normalized.append(character)
                    starts[mappedLength] = index
                    ends[mappedLength] = originalEnd
                    mappedLength++
                }
            }
            index = originalEnd
        }
        return NormalizedText(normalized.toString(), starts, ends)
    }

    private fun normalize(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
        return buildString(normalized.length) {
            normalized.forEach { character ->
                if (character.isLetterOrDigit()) append(character)
            }
        }
    }

    private fun lastWordEnd(text: String): Int {
        var index = text.length
        while (index > 0) {
            val codePoint = text.codePointBefore(index)
            if (Character.isLetterOrDigit(codePoint)) return index
            index -= Character.charCount(codePoint)
        }
        return -1
    }

    private fun isWordCharacterBefore(text: String, index: Int): Boolean =
        index > 0 && Character.isLetterOrDigit(text.codePointBefore(index))

    private fun isWordCharacterAt(text: String, index: Int): Boolean =
        index < text.length && Character.isLetterOrDigit(text.codePointAt(index))

    private data class NormalizedText(
        val value: String,
        val starts: IntArray,
        val ends: IntArray
    )

    private data class PatternMatcher(
        val keyword: String,
        val pattern: String,
        val prefix: IntArray,
        var matched: Int = 0
    ) {
        val patternLength: Int
            get() = pattern.length
    }

    companion object {
        const val ASYNC_SCAN_THRESHOLD = 800
        private const val PREFERENCES = "keyword_guard"
        private const val KEYWORDS = "restricted_keywords"
        private const val KEYWORDS_VISIBLE = "restricted_keywords_visible"
        private val DEFAULT_KEYWORDS = setOf("testblock1", "testblock2")
    }
}
