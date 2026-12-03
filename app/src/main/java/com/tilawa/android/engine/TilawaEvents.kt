package com.tilawa.android.engine

import kotlinx.serialization.Serializable

const val EVENT_SCHEMA_VERSION = 1

@Serializable
data class WordRef(
    val surah: Int,
    val ayah: Int,
    val word: Int // 1-based word index matching ref-v3
) {
    fun key(): String = "$surah:$ayah:$word"
}

@Serializable
data class WordSpan(
    val start: WordRef,
    val end: WordRef
)

@Serializable
data class MemorizationPassage(
    val surah: Int,
    val fromAyah: Int,
    val toAyah: Int
) {
    init {
        require(surah in 1..114) { "Invalid surah number: $surah" }
        require(fromAyah >= 1 && toAyah >= fromAyah) { "Invalid ayah range: $fromAyah..$toAyah" }
    }
}

enum class SessionMode {
    FREE,
    MEMORIZATION
}

enum class TrackerState(val arabicLabel: String) {
    ACQUIRING("جارٍ تحديد الموضع..."),
    LOCKED("متابعة نشطة"),
    AMBIGUOUS("موضع متشابه..."),
    LOST("خارج الموضع")
}

@Serializable
enum class ErrorClass(val wireName: String, val arabicLabel: String, val description: String) {
    WRONG_WORD("wrong_word", "كلمة خاطئة", "نُطقت كلمة مختلفة عن النص القرآني"),
    OMITTED_WORD("omitted_word", "كلمة ناقصة", "تم تجاوز كلمة دون تلاوتها"),
    ADDED_WORD("added_word", "كلمة زائدة", "أُضيفت كلمة ليست في الآية"),
    SKIPPED_PASSAGE("skipped_passage", "تجاوز مقطع", "تم الانتقال وتجاوز أكثر من كلمة أو آية")
}

@Serializable
enum class CheckerState(val wireName: String, val arabicLabel: String) {
    SUSPECTED("suspected", "مشتبه به"),
    CONFIRMED("confirmed", "مؤكد"),
    RESOLVED("resolved", "تم التصحيح ذاتياً"),
    UNCERTAIN("uncertain", "غير مؤكد")
}

data class PositionCandidate(
    val word: WordRef,
    val span: WordSpan,
    val confidence: Float,
    val cost: Float,
    val per: Float
)

sealed interface ConfirmPolicy {
    data class Delay(val ms: Long = 2500L) : ConfirmPolicy
    data object NextWord : ConfirmPolicy
}

data class SessionPolicy(
    val confirm: ConfirmPolicy = ConfirmPolicy.Delay(2500L),
    val minConfidence: Float = 0.6f,
    val countSelfCorrections: Boolean = false,
    val enableVad: Boolean = false
)

sealed interface EngineEvent {
    val v: Int get() = EVENT_SCHEMA_VERSION
}

data class CapabilityEvent(
    val modelVersion: String,
    val modelRelease: String,
    val referenceVersion: String,
    val supported: List<ErrorClass>,
    val tier: String,
    val backend: String,
    val modelSha256: String
) : EngineEvent

data class PositionEvent(
    val timeMs: Long,
    val referenceVersion: String,
    val state: TrackerState,
    val observed: List<PositionCandidate>,
    val expected: WordRef? = null,
    val hypotheses: List<PositionCandidate> = emptyList()
) : EngineEvent

@Serializable
data class CheckerEvent(
    val id: String,
    val timeMs: Long,
    val state: CheckerState,
    val errorClass: ErrorClass,
    val location: WordRef,
    val expectedPhonemes: String? = null,
    val observedPhonemes: String? = null,
    val confidence: Float,
    val occurrence: Int = 1
) : EngineEvent

data class DecodedPhoneme(
    val p: Char,
    val startFrame: Int,
    val endFrame: Int,
    val conf: Float
)

data class PhonemeEvidence(
    val startFrame: Int,
    val endFrame: Int,
    val frameMs: Int,
    val phonemes: List<DecodedPhoneme>
)
