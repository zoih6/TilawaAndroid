package com.tilawa.android.data

import com.tilawa.android.engine.CheckerEvent
import com.tilawa.android.engine.SessionMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RawQuranVerse(
    val surah: Int,
    val ayah: Int,
    @SerialName("text_uthmani") val textUthmani: String,
    @SerialName("text_clean") val textClean: String = "",
    @SerialName("surah_name") val surahName: String,
    @SerialName("surah_name_en") val surahNameEn: String
)

data class DisplayAyah(
    val surah: Int,
    val ayah: Int,
    val surahName: String,
    val surahNameEn: String,
    val textClean: String,
    val words: List<String>
)

data class SurahSummary(
    val number: Int,
    val nameArabic: String,
    val nameEnglish: String,
    val ayahCount: Int
)

@Serializable
data class RecitationSessionRecord(
    val id: String,
    val timestampMs: Long,
    val modeName: String,
    val surahNumber: Int,
    val surahName: String,
    val fromAyah: Int,
    val toAyah: Int,
    val durationMs: Long,
    val confirmedMistakes: List<CheckerEvent>,
    val selfCorrectionsCount: Int
)

enum class ReadingTheme(val key: String, val arabicLabel: String) {
    PAPER_LIGHT("paper", "ورق المصحف (نهاري)"),
    MUSHAF_SEPIA("sepia", "مصحف دافئ (سيبيا)"),
    EMERALD_DARK("dark", "زمردي ليلي (داكن)")
}
