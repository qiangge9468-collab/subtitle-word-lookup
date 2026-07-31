package com.codex.subtitlewordlookup.data

import java.util.Locale

/** Deterministic on-device fallback for the ECDICT word_forms table. */
object EnglishLemmatizer {
    private val verbForms: Map<String, String>

    init {
        val groups = mapOf(
            "be" to "be am is are was were been being",
            "break" to "break breaks broke broken breaking",
            "bring" to "bring brings brought bringing",
            "buy" to "buy buys bought buying",
            "call" to "call calls called calling",
            "carry" to "carry carries carried carrying",
            "check" to "check checks checked checking",
            "come" to "come comes came coming",
            "deal" to "deal deals dealt dealing",
            "do" to "do does did done doing",
            "drive" to "drive drives drove driven driving",
            "fall" to "fall falls fell fallen falling",
            "feel" to "feel feels felt feeling",
            "fill" to "fill fills filled filling",
            "find" to "find finds found finding",
            "get" to "get gets got gotten getting",
            "give" to "give gives gave given giving",
            "go" to "go goes went gone going",
            "grow" to "grow grows grew grown growing",
            "hang" to "hang hangs hung hanging",
            "have" to "have has had having",
            "head" to "head heads headed heading",
            "hear" to "hear hears heard hearing",
            "hold" to "hold holds held holding",
            "keep" to "keep keeps kept keeping",
            "know" to "know knows knew known knowing",
            "lead" to "lead leads led leading",
            "leave" to "leave leaves left leaving",
            "let" to "let lets letting",
            "log" to "log logs logged logging",
            "look" to "look looks looked looking",
            "make" to "make makes made making",
            "meet" to "meet meets met meeting",
            "move" to "move moves moved moving",
            "pay" to "pay pays paid paying",
            "put" to "put puts putting",
            "read" to "read reads reading",
            "run" to "run runs ran running",
            "say" to "say says said saying",
            "see" to "see sees saw seen seeing",
            "set" to "set sets setting",
            "show" to "show shows showed shown showing",
            "sit" to "sit sits sat sitting",
            "speak" to "speak speaks spoke spoken speaking",
            "speed" to "speed speeds sped speeded speeding",
            "stand" to "stand stands stood standing",
            "take" to "take takes took taken taking",
            "teach" to "teach teaches taught teaching",
            "tell" to "tell tells told telling",
            "think" to "think thinks thought thinking",
            "throw" to "throw throws threw thrown throwing",
            "try" to "try tries tried trying",
            "wake" to "wake wakes woke woken waking",
            "wear" to "wear wears wore worn wearing",
            "win" to "win wins won winning",
            "write" to "write writes wrote written writing"
        )
        verbForms = buildMap {
            groups.forEach { (lemma, forms) -> forms.split(' ').forEach { put(it, lemma) } }
        }
    }

    fun normalize(raw: String): String = raw.lowercase(Locale.US)
        .replace(Regex("[\\u2018\\u2019\\u201B\\u2032]"), "'")
        .replace(Regex("[^a-z'\\-]"), "").trim()

    fun lemma(raw: String): String {
        val word = normalize(raw)
        verbForms[word]?.let { return it }
        return when {
            word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("ied") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("ing") && word.length > 5 -> undouble(word.dropLast(3))
            word.endsWith("ed") && word.length > 4 -> undouble(word.dropLast(2))
            word.endsWith("es") && word.length > 4 && Regex("(s|x|z|ch|sh)es$").containsMatchIn(word) -> word.dropLast(2)
            word.endsWith("s") && !word.endsWith("ss") && word.length > 3 -> word.dropLast(1)
            else -> word
        }
    }

    private fun undouble(value: String): String {
        if (value.length < 3) return value
        val last = value.last()
        return if (last == value[value.lastIndex - 1] && last !in "aeiou") value.dropLast(1) else value
    }
}
