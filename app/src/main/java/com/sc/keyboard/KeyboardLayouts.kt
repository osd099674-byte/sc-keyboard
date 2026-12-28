package com.sc.keyboard

internal object AmharicLayouts {
    val amharicVowels = listOf("አ", "ኡ", "ኢ", "ኣ", "ኤ", "እ", "ኦ")

    private val families = mapOf(
        "ሀ" to listOf("ሀ", "ሁ", "ሂ", "ሃ", "ሄ", "ህ", "ሆ"),
        "ለ" to listOf("ለ", "ሉ", "ሊ", "ላ", "ሌ", "ል", "ሎ"),
        "ሐ" to listOf("ሐ", "ሑ", "ሒ", "ሓ", "ሔ", "ሕ", "ሖ"),
        "መ" to listOf("መ", "ሙ", "ሚ", "ማ", "ሜ", "ም", "ሞ"),
        "ሠ" to listOf("ሠ", "ሡ", "ሢ", "ሣ", "ሤ", "ሥ", "ሦ"),
        "ረ" to listOf("ረ", "ሩ", "ሪ", "ራ", "ሬ", "ር", "ሮ"),
        "ሰ" to listOf("ሰ", "ሱ", "ሲ", "ሳ", "ሴ", "ስ", "ሶ"),
        "ሸ" to listOf("ሸ", "ሹ", "ሺ", "ሻ", "ሼ", "ሽ", "ሾ"),
        "ቀ" to listOf("ቀ", "ቁ", "ቂ", "ቃ", "ቄ", "ቅ", "ቆ"),
        "በ" to listOf("በ", "ቡ", "ቢ", "ባ", "ቤ", "ብ", "ቦ"),
        "ተ" to listOf("ተ", "ቱ", "ቲ", "ታ", "ቴ", "ት", "ቶ"),
        "ቸ" to listOf("ቸ", "ቹ", "ቺ", "ቻ", "ቼ", "ች", "ቾ"),
        "ኀ" to listOf("ኀ", "ኁ", "ኂ", "ኃ", "ኄ", "ኅ", "ኆ"),
        "ነ" to listOf("ነ", "ኑ", "ኒ", "ና", "ኔ", "ን", "ኖ"),
        "ኘ" to listOf("ኘ", "ኙ", "ኚ", "ኛ", "ኜ", "ኝ", "ኞ"),
        "አ" to listOf("አ", "ኡ", "ኢ", "ኣ", "ኤ", "እ", "ኦ"),
        "ከ" to listOf("ከ", "ኩ", "ኪ", "ካ", "ኬ", "ክ", "ኮ"),
        "ኸ" to listOf("ኸ", "ኹ", "ኺ", "ኻ", "ኼ", "ኽ", "ኾ"),
        "ወ" to listOf("ወ", "ዉ", "ዊ", "ዋ", "ዌ", "ው", "ዎ"),
        "ዐ" to listOf("ዐ", "ዑ", "ዒ", "ዓ", "ዔ", "ዕ", "ዖ"),
        "ዘ" to listOf("ዘ", "ዙ", "ዚ", "ዛ", "ዜ", "ዝ", "ዞ"),
        "የ" to listOf("የ", "ዩ", "ዪ", "ያ", "ዬ", "ይ", "ዮ"),
        "ደ" to listOf("ደ", "ዱ", "ዲ", "ዳ", "ዴ", "ድ", "ዶ"),
        "ገ" to listOf("ገ", "ጉ", "ጊ", "ጋ", "ጌ", "ግ", "ጎ"),
        "ጠ" to listOf("ጠ", "ጡ", "ጢ", "ጣ", "ጤ", "ጥ", "ጦ"),
        "ጨ" to listOf("ጨ", "ጩ", "ጪ", "ጫ", "ጬ", "ጭ", "ጮ"),
        "ጰ" to listOf("ጰ", "ጱ", "ጲ", "ጳ", "ጴ", "ጵ", "ጶ"),
        "ጸ" to listOf("ጸ", "ጹ", "ጺ", "ጻ", "ጼ", "ጽ", "ጾ"),
        "ፈ" to listOf("ፈ", "ፉ", "ፊ", "ፋ", "ፌ", "ፍ", "ፎ"),
        "ፐ" to listOf("ፐ", "ፑ", "ፒ", "ፓ", "ፔ", "ፕ", "ፖ")
    )

    val phonetic = mapOf(
        "a" to familyFor("አ"),
        "b" to familyFor("በ"),
        "c" to familyFor("ቸ"),
        "d" to familyFor("ደ"),
        "e" to familyFor("አ"),
        "f" to familyFor("ፈ"),
        "g" to familyFor("ገ"),
        "h" to familyFor("ሀ"),
        "i" to familyFor("አ"),
        "j" to familyFor("ጀ"),
        "k" to familyFor("ከ"),
        "l" to familyFor("ለ"),
        "m" to familyFor("መ"),
        "n" to familyFor("ነ"),
        "o" to familyFor("አ"),
        "p" to familyFor("ፐ"),
        "q" to familyFor("ቀ"),
        "r" to familyFor("ረ"),
        "s" to familyFor("ሰ"),
        "t" to familyFor("ተ"),
        "u" to familyFor("አ"),
        "v" to familyFor("በ"),
        "w" to familyFor("ወ"),
        "x" to familyFor("ኸ"),
        "y" to familyFor("የ"),
        "z" to familyFor("ዘ")
    )

    val phoneticVowels = mapOf(
        "a" to "አ",
        "e" to "እ",
        "i" to "ኢ",
        "o" to "ኦ",
        "u" to "ኡ"
    )

    fun familyFor(base: String): List<String> = when (base) {
        "ጀ" -> listOf("ጀ", "ጁ", "ጂ", "ጃ", "ጄ", "ጅ", "ጆ")
        "ቨ" -> listOf("ቨ", "ቩ", "ቪ", "ቫ", "ቬ", "ቭ", "ቮ")
        else -> families[base] ?: listOf(base)
    }
}

internal object SuggestionLexicon {
    val english = listOf(
        "a", "about", "after", "all", "am", "and", "are", "as", "be", "because",
        "but", "can", "come", "day", "do", "for", "from", "get", "go", "good",
        "have", "hello", "help", "here", "how", "I", "in", "is", "it", "like",
        "love", "me", "my", "no", "not", "of", "on", "one", "please", "SC",
        "that", "the", "their", "there", "this", "time", "to", "want", "we",
        "what", "when", "with", "yes", "you", "your"
    )

    val amharic = listOf(
        "ሰላም", "እኔ", "አንተ", "አንቺ", "እና", "ነው", "ነች", "አዎ", "አይ",
        "በጣም", "እንዴት", "እባክህ", "እባክሽ", "አመሰግናለሁ", "ይህ", "እዚህ"
    )
}

internal object EmojiCatalog {
    val categories = linkedMapOf(
        "Smileys" to listOf(
            "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "🙂", "🙃", "😉",
            "😍", "🥰", "😘", "😎", "🤔", "😭", "😴", "😡", "🤗", "🥳", "😇", "😋"
        ),
        "Gestures" to listOf(
            "👍", "👎", "👏", "🙌", "🙏", "🤝", "👌", "✌️", "🤞", "👋", "💪", "🫶",
            "☝️", "👆", "👇", "🤟", "🤘", "🖐️", "✋", "🫡", "🤦", "🤷", "🙋", "🧏"
        ),
        "Hearts" to listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "💕", "💖",
            "💗", "💓", "💞", "💘", "💝", "❤️‍🔥", "❤️‍🩹", "💟", "❣️", "♥️", "💌", "💑"
        ),
        "Food" to listOf(
            "🍎", "🍌", "🍇", "🍉", "🍓", "🍍", "🥑", "🍕", "🍔", "🍟", "🌮", "🍿",
            "☕", "🍵", "🥗", "🍰", "🍞", "🍳", "🧀", "🍫", "🍪", "🍯", "🥭", "🍋"
        ),
        "Nature" to listOf(
            "🌱", "🌿", "🍀", "🌷", "🌹", "🌻", "🌈", "☀️", "⭐", "🌙", "☁️", "🔥",
            "🌊", "❄️", "🌍", "🌳", "🌸", "🌼", "🪻", "🌺", "🐈", "🐕", "🦋", "🐝"
        ),
        "Objects" to listOf(
            "📱", "💻", "⌚", "📷", "💡", "📚", "✏️", "🎁", "🎉", "🎵", "🎧", "⚽",
            "🚗", "✈️", "🏠", "🔑", "💰", "📌", "🧸", "🪄", "🔒", "🔔", "📍", "🧭"
        ),
        "Symbols" to listOf(
            "✅", "❌", "⚠️", "❓", "❗", "💯", "♻️", "©️", "™️", "➕", "➖", "➡️",
            "⬆️", "⬇️", "🔴", "🔵", "🟢", "🟡", "⚡", "☮️", "♾️", "💤", "🔆", "🔱"
        )
    )
}
