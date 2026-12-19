package com.example.drivesafeassistant.utils

enum class TtsLanguagePreference {
    AUTO,
    ENGLISH,
    POLISH;

    companion object {
        fun fromStorage(value: String?): TtsLanguagePreference =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

enum class DetectedSpeechLang {
    ENGLISH,
    POLISH
}

object LanguageDetector {
    private val polishChars = Regex("[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]")
    private val wordRegex = Regex("[\\p{L}']+")

    private val polishWords = setOf(
        "się", "nie", "jest", "oraz", "ale", "czy", "jak", "dla", "bez", "już",
        "tego", "tej", "tym", "być", "był", "była", "może", "proszę", "dzień",
        "dobry", "wiadomość", "powiadomienie", "od", "na", "do", "po", "za",
        "przez", "który", "która", "które", "masz", "mam", "jestem", "jesteś"
    )

    private val englishWords = setOf(
        "the", "and", "you", "are", "is", "for", "with", "this", "that", "from",
        "have", "has", "was", "were", "your", "notification", "message", "please",
        "new", "now", "about", "what", "when", "where", "who", "will", "can"
    )

    fun detect(text: String): DetectedSpeechLang {
        if (text.isBlank()) return DetectedSpeechLang.ENGLISH
        if (polishChars.containsMatchIn(text)) return DetectedSpeechLang.POLISH

        val words = wordRegex.findAll(text.lowercase())
            .map { it.value }
            .filter { it.length >= 2 }
            .toList()
        if (words.isEmpty()) return DetectedSpeechLang.ENGLISH

        val pl = words.count { it in polishWords }
        val en = words.count { it in englishWords }
        DriveSafeLog.call("LanguageDetector.detect", "plHits=$pl enHits=$en")
        return if (pl > en) DetectedSpeechLang.POLISH else DetectedSpeechLang.ENGLISH
    }

    fun resolve(preference: TtsLanguagePreference, text: String): DetectedSpeechLang {
        return when (preference) {
            TtsLanguagePreference.ENGLISH -> DetectedSpeechLang.ENGLISH
            TtsLanguagePreference.POLISH -> DetectedSpeechLang.POLISH
            TtsLanguagePreference.AUTO -> detect(text)
        }
    }
}
