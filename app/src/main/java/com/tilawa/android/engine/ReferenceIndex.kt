package com.tilawa.android.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class RawRefAyahV3(
    val s: Int,
    val a: Int,
    val w: List<String> = emptyList(),
    val p: String,
    val o: List<Int> = emptyList(),
    val waqf: List<List<String>> = emptyList(),
    val iso: List<List<String>> = emptyList()
)

@Serializable
private data class RawRefAssetV3(
    val version: String = "ref-v3",
    val ayahs: List<RawRefAyahV3>
)

data class IndexedWord(
    val globalIndex: Int,
    val ref: WordRef,
    val phonemes: String,
    val startOffset: Int,
    val endOffset: Int,
    val waqfForms: List<String> = emptyList(),
    val isoForms: List<String> = emptyList()
)

/**
 * In-memory Quran phoneme index loaded from `ref-v3.json`.
 * Builds a 4-gram inverted index over the entire Quran phoneme stream for fast O(1) candidate lookup.
 */
class ReferenceIndex private constructor(
    val version: String,
    val words: List<IndexedWord>,
    val fullPhonemes: String,
    private val fourGrams: Map<String, IntArray>
) {
    companion object {
        private const val GRAM_SIZE = 4
        private const val MAX_GRAM_OCCURRENCES = 220
        private val json = Json { ignoreUnknownKeys = true }

        fun loadFromFile(file: File): ReferenceIndex {
            val raw = file.readText()
            val asset = json.decodeFromString<RawRefAssetV3>(raw)

            val words = ArrayList<IndexedWord>(78_000)
            val fullBuilder = StringBuilder(420_000)

            for (ayah in asset.ayahs) {
                val cleanP = ayah.p.replace("|", "")
                val wordCount = ayah.o.size
                for (wIdx in 0 until wordCount) {
                    val startInAyah = ayah.o[wIdx]
                    val endInAyah = if (wIdx + 1 < wordCount) ayah.o[wIdx + 1] else ayah.p.length
                    val slice = if (startInAyah in 0..endInAyah && endInAyah <= ayah.p.length) {
                        ayah.p.substring(startInAyah, endInAyah).replace("|", "")
                    } else ""

                    val globalStart = fullBuilder.length
                    fullBuilder.append(slice)
                    val globalEnd = fullBuilder.length

                    words.add(
                        IndexedWord(
                            globalIndex = words.size,
                            ref = WordRef(ayah.s, ayah.a, wIdx + 1),
                            phonemes = slice,
                            startOffset = globalStart,
                            endOffset = globalEnd,
                            waqfForms = ayah.waqf.getOrNull(wIdx).orEmpty(),
                            isoForms = ayah.iso.getOrNull(wIdx).orEmpty()
                        )
                    )
                }
            }

            val fullPhonemes = fullBuilder.toString()
            val gramBuckets = HashMap<String, MutableList<Int>>(32_000)
            for (w in words) {
                val p = w.phonemes
                if (p.length >= GRAM_SIZE) {
                    for (i in 0..(p.length - GRAM_SIZE)) {
                        val gram = p.substring(i, i + GRAM_SIZE)
                        val list = gramBuckets.getOrPut(gram) { ArrayList() }
                        if (list.size <= MAX_GRAM_OCCURRENCES) {
                            list.add(w.globalIndex)
                        }
                    }
                }
            }

            val compact = HashMap<String, IntArray>(gramBuckets.size)
            for ((k, v) in gramBuckets) {
                if (v.size <= MAX_GRAM_OCCURRENCES) {
                    compact[k] = v.toIntArray()
                }
            }

            return ReferenceIndex(
                version = asset.version,
                words = words,
                fullPhonemes = fullPhonemes,
                fourGrams = compact
            )
        }
    }

    fun passageWords(passage: MemorizationPassage): List<IndexedWord> =
        words.filter {
            it.ref.surah == passage.surah &&
                it.ref.ayah in passage.fromAyah..passage.toAyah
        }

    /** Returns top-N candidate starting word indices voted by 4-gram overlap with observed phonemes. */
    fun voteCandidates(observedPhonemes: String, topN: Int = 8): List<Int> {
        val clean = observedPhonemes.replace("|", "")
        if (clean.length < GRAM_SIZE) return emptyList()

        val votes = HashMap<Int, Int>()
        for (i in 0..(clean.length - GRAM_SIZE)) {
            val gram = clean.substring(i, i + GRAM_SIZE)
            val hits = fourGrams[gram] ?: continue
            for (wordIdx in hits) {
                // Cluster votes into 4-word windows to accumulate multi-word matches
                val bucket = (wordIdx / 4) * 4
                votes[bucket] = (votes[bucket] ?: 0) + 1
            }
        }
        return votes.entries
            .sortedByDescending { it.value }
            .take(topN)
            .map { it.key }
    }
}
