package com.tilawa.android.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Loads all 114 Surahs / 6,236 Ayahs from `assets/quran.json` and aligns display words
 * with Tilawa's `ref-v3` 1-based word indices, reproducing the exact rules from
 * `web/frontend/src/lib/quran-words.ts`:
 * - Pause marks (\u06D6..\u06DC) and Sajda mark (\u06E9) attach to the preceding word.
 * - Rub-el-Hizb (\u06DE) is omitted from word indices.
 * - Leading Basmala (4 words) is stripped from Ayah 1 of Surahs other than 1 and 9.
 * - Three merged Uthmani words (`2:181` @ 3, `8:6` @ 4, `13:37` @ 8) map cleanly to display indices.
 */
class QuranRepository(private val context: Context) {

    companion object {
        private val ATTACHED_MARKS = Regex("^[\u06D6-\u06DC\u06E9]{1,2}$")
        private const val RUB_EL_HIZB = "\u06DE"
        private const val BISMILLAH_WORDS = 4

        /** "surah:ayah" -> 1-based reference word where quran.json merges two reference words. */
        private val MERGED_WORDS: Map<String, Int> = mapOf(
            "2:181" to 3,
            "8:6" to 4,
            "13:37" to 8
        )

        fun splitDisplayWords(textUthmani: String, surah: Int, ayah: Int): List<String> {
            val out = ArrayList<String>()
            val cleaned = textUthmani.replace("\uFEFF", "").trim()
            for (token in cleaned.split(Regex("\\s+"))) {
                if (token.isEmpty() || token == RUB_EL_HIZB) continue
                if (ATTACHED_MARKS.matches(token) && out.isNotEmpty()) {
                    out[out.lastIndex] = "${out.last()} $token"
                } else {
                    out.add(token)
                }
            }
            if (ayah == 1 && surah != 1 && surah != 9 && out.size > BISMILLAH_WORDS) {
                return out.subList(BISMILLAH_WORDS, out.size).toList()
            }
            return out
        }

        /** Converts a 1-based Tilawa `WordRef.word` into a 0-based display word index. */
        fun displayIndex(surah: Int, ayah: Int, refWordOneBased: Int): Int {
            val merged = MERGED_WORDS["$surah:$ayah"]
            return if (merged != null && refWordOneBased > merged) {
                (refWordOneBased - 2).coerceAtLeast(0)
            } else {
                (refWordOneBased - 1).coerceAtLeast(0)
            }
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var loadedSurahs: Map<Int, List<DisplayAyah>>? = null

    @Volatile
    private var summaries: List<SurahSummary>? = null

    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        if (loadedSurahs != null) return@withContext
        val rawText = context.assets.open("quran.json").bufferedReader().use { it.readText() }
        val verses = json.decodeFromString<List<RawQuranVerse>>(rawText)

        val grouped = LinkedHashMap<Int, MutableList<DisplayAyah>>(114)
        for (v in verses) {
            val display = DisplayAyah(
                surah = v.surah,
                ayah = v.ayah,
                surahName = v.surahName,
                surahNameEn = v.surahNameEn,
                textClean = v.textClean.replace("\uFEFF", ""),
                words = splitDisplayWords(v.textUthmani, v.surah, v.ayah)
            )
            grouped.getOrPut(v.surah) { ArrayList() }.add(display)
        }

        loadedSurahs = grouped
        summaries = grouped.entries.sortedBy { it.key }.map { (num, ayahs) ->
            val first = ayahs.first()
            SurahSummary(
                number = num,
                nameArabic = first.surahName,
                nameEnglish = first.surahNameEn,
                ayahCount = ayahs.size
            )
        }
    }

    fun getSurahList(): List<SurahSummary> = summaries.orEmpty()

    fun getAyahs(surah: Int): List<DisplayAyah> = loadedSurahs?.get(surah).orEmpty()

    fun getAyah(surah: Int, ayah: Int): DisplayAyah? =
        loadedSurahs?.get(surah)?.getOrNull(ayah - 1)

    fun getSurahName(surah: Int): String =
        summaries?.getOrNull(surah - 1)?.nameArabic ?: "سورة $surah"
}
