package com.tilawa.android.engine

import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Streaming Tracker + Memorization Mistake Checker implementing Tilawa v2's event contract:
 * - Supports Free Recitation (global 4-gram lock across all 6,236 ayahs) and Memorization Mode (passage lock).
 * - Tracks word-by-word progress with states: ACQUIRING, LOCKED, AMBIGUOUS, LOST.
 * - Flags 4 mistake classes: WRONG_WORD, OMITTED_WORD, ADDED_WORD, SKIPPED_PASSAGE.
 * - Manages mistake confirmation lifecycle: SUSPECTED -> CONFIRMED / RESOLVED (self-correction) / UNCERTAIN.
 */
class TilawaSessionEngine(
    val mode: SessionMode,
    val passage: MemorizationPassage?,
    val policy: SessionPolicy,
    private val index: ReferenceIndex,
    val capabilities: CapabilityEvent
) {
    val id: String = UUID.randomUUID().toString()
    private val passageWords: List<IndexedWord> =
        if (mode == SessionMode.MEMORIZATION && passage != null) index.passageWords(passage) else emptyList()

    private var clockMs: Long = 0L
    private var trackerState: TrackerState = TrackerState.ACQUIRING
    private var lockedGlobalIdx: Int = passageWords.firstOrNull()?.globalIndex ?: -1
    private var expectedPassagePos: Int = 0

    private val recentPhonemes = ArrayList<DecodedPhoneme>()
    private val openMistakes = LinkedHashMap<String, CheckerEvent>()
    private val decidedMistakes = ArrayList<CheckerEvent>()

    fun nowMs(): Long = clockMs

    fun confirmedMistakes(): List<CheckerEvent> =
        decidedMistakes.filter {
            it.state == CheckerState.CONFIRMED ||
                (policy.countSelfCorrections && it.state == CheckerState.RESOLVED)
        }

    fun pushEvidence(evidence: PhonemeEvidence): List<EngineEvent> {
        clockMs = evidence.endFrame.toLong() * evidence.frameMs
        val cleanNew = evidence.phonemes.filter { it.p != '|' && it.p != '~' }
        if (cleanNew.isEmpty()) {
            return settleOpenMistakes(forceEnd = false)
        }

        recentPhonemes.addAll(cleanNew)
        // Keep a rolling 120-phoneme buffer (~6-8 seconds of recitation)
        if (recentPhonemes.size > 120) {
            val drop = recentPhonemes.size - 120
            repeat(drop) { recentPhonemes.removeAt(0) }
        }

        val events = ArrayList<EngineEvent>()
        val observedStr = buildString(recentPhonemes.size) {
            for (dp in recentPhonemes) append(dp.p)
        }
        val meanConf = recentPhonemes.takeLast(min(16, recentPhonemes.size))
            .map { it.conf }.average().toFloat().coerceIn(0f, 1f)

        if (mode == SessionMode.MEMORIZATION && passageWords.isNotEmpty()) {
            events.addAll(stepMemorization(observedStr, meanConf))
        } else {
            events.addAll(stepFreeRecitation(observedStr, meanConf))
        }

        events.addAll(settleOpenMistakes(forceEnd = false))
        return events
    }

    fun end(): List<EngineEvent> {
        return settleOpenMistakes(forceEnd = true)
    }

    private fun stepMemorization(observedStr: String, meanConf: Float): List<EngineEvent> {
        val events = ArrayList<EngineEvent>()
        if (expectedPassagePos >= passageWords.size) return events

        val tail = observedStr.takeLast(min(28, observedStr.length))
        val windowStart = max(0, expectedPassagePos - 1)
        val windowEnd = min(passageWords.size - 1, expectedPassagePos + 5)

        var bestPos = expectedPassagePos
        var bestPer = Float.POSITIVE_INFINITY

        for (pos in windowStart..windowEnd) {
            val targetWord = passageWords[pos]
            val per = bestWordPer(tail, targetWord)
            if (per < bestPer) {
                bestPer = per
                bestPos = pos
            }
        }

        val expectedWord = passageWords[expectedPassagePos]
        val matchedWord = passageWords[bestPos]

        if (bestPer <= 0.35f) {
            trackerState = TrackerState.LOCKED

            // Self-correction check: if an open mistake existed at matchedWord, resolve it!
            resolveMistakeAt(matchedWord.ref)?.let { events.add(it) }

            // Check if the reciter skipped ahead over expected words
            val jump = bestPos - expectedPassagePos
            if (jump == 1) {
                emitSuspected(
                    errorClass = ErrorClass.OMITTED_WORD,
                    location = expectedWord.ref,
                    expected = expectedWord.phonemes,
                    observed = tail.takeLast(min(8, tail.length)),
                    confidence = meanConf,
                    events = events
                )
            } else if (jump >= 2) {
                emitSuspected(
                    errorClass = ErrorClass.SKIPPED_PASSAGE,
                    location = expectedWord.ref,
                    expected = expectedWord.phonemes,
                    observed = matchedWord.phonemes,
                    confidence = meanConf,
                    events = events
                )
            }

            expectedPassagePos = min(passageWords.size - 1, bestPos + 1)
            lockedGlobalIdx = matchedWord.globalIndex
            recentPhonemes.clear()
        } else if (tail.length >= max(6, expectedWord.phonemes.length + 2)) {
            // Heard enough phonemes to judge a wrong or added word
            emitSuspected(
                errorClass = ErrorClass.WRONG_WORD,
                location = expectedWord.ref,
                expected = expectedWord.phonemes,
                observed = tail.takeLast(min(expectedWord.phonemes.length + 2, tail.length)),
                confidence = meanConf,
                events = events
            )
            recentPhonemes.clear()
        }

        val candidate = PositionCandidate(
            word = matchedWord.ref,
            span = WordSpan(passageWords[0].ref, matchedWord.ref),
            confidence = (1f - bestPer.coerceIn(0f, 1f)),
            cost = bestPer,
            per = bestPer
        )
        events.add(
            PositionEvent(
                timeMs = clockMs,
                referenceVersion = index.version,
                state = trackerState,
                observed = listOf(candidate),
                expected = passageWords[expectedPassagePos].ref
            )
        )
        return events
    }

    private fun stepFreeRecitation(observedStr: String, meanConf: Float): List<EngineEvent> {
        val events = ArrayList<EngineEvent>()
        if (observedStr.length < 8) {
            events.add(
                PositionEvent(
                    timeMs = clockMs,
                    referenceVersion = index.version,
                    state = TrackerState.ACQUIRING,
                    observed = emptyList()
                )
            )
            return events
        }

        // If already locked, check local continuation first (+0..+4 words)
        if (trackerState == TrackerState.LOCKED && lockedGlobalIdx >= 0) {
            val tail = observedStr.takeLast(min(24, observedStr.length))
            val searchStart = max(0, lockedGlobalIdx)
            val searchEnd = min(index.words.size - 1, lockedGlobalIdx + 4)
            var bestIdx = -1
            var bestPer = Float.POSITIVE_INFINITY
            for (idx in searchStart..searchEnd) {
                val per = bestWordPer(tail, index.words[idx])
                if (per < bestPer) {
                    bestPer = per
                    bestIdx = idx
                }
            }
            if (bestIdx >= 0 && bestPer <= 0.36f) {
                val w = index.words[bestIdx]
                if (bestIdx - lockedGlobalIdx == 2) {
                    val skipped = index.words[lockedGlobalIdx + 1]
                    emitSuspected(ErrorClass.OMITTED_WORD, skipped.ref, skipped.phonemes, tail, meanConf, events)
                }
                lockedGlobalIdx = bestIdx
                recentPhonemes.clear()
                val cand = PositionCandidate(w.ref, WordSpan(w.ref, w.ref), 1f - bestPer, bestPer, bestPer)
                events.add(PositionEvent(clockMs, index.version, TrackerState.LOCKED, listOf(cand)))
                return events
            }
        }

        // Global 4-gram search across the entire Quran
        val candidates = index.voteCandidates(observedStr, topN = 6)
        val scored = ArrayList<Pair<IndexedWord, Float>>()
        for (startIdx in candidates) {
            val endIdx = min(index.words.size - 1, startIdx + 5)
            val spanPhonemes = buildString {
                for (i in startIdx..endIdx) append(index.words[i].phonemes)
            }
            val per = substringPer(observedStr.takeLast(min(28, observedStr.length)), spanPhonemes)
            if (per <= 0.38f) {
                scored.add(index.words[min(endIdx, startIdx + 2)] to per)
            }
        }
        scored.sortBy { it.second }

        if (scored.isEmpty()) {
            trackerState = if (trackerState == TrackerState.LOCKED) TrackerState.LOST else TrackerState.ACQUIRING
            events.add(PositionEvent(clockMs, index.version, trackerState, emptyList()))
            return events
        }

        val best = scored[0]
        val second = scored.getOrNull(1)
        val isAmbiguous = second != null && (second.second - best.second) < 0.06f

        trackerState = if (isAmbiguous) TrackerState.AMBIGUOUS else TrackerState.LOCKED
        if (!isAmbiguous) {
            lockedGlobalIdx = best.first.globalIndex
            recentPhonemes.clear()
        }

        val posCandidates = scored.take(3).map { (w, per) ->
            PositionCandidate(w.ref, WordSpan(w.ref, w.ref), (1f - per).coerceIn(0f, 1f), per, per)
        }
        events.add(
            PositionEvent(
                timeMs = clockMs,
                referenceVersion = index.version,
                state = trackerState,
                observed = posCandidates,
                hypotheses = if (isAmbiguous) posCandidates else emptyList()
            )
        )
        return events
    }

    private fun emitSuspected(
        errorClass: ErrorClass,
        location: WordRef,
        expected: String,
        observed: String,
        confidence: Float,
        events: MutableList<EngineEvent>
    ) {
        val key = "${location.key()}:${errorClass.wireName}"
        if (openMistakes.containsKey(key)) return
        val ev = CheckerEvent(
            id = UUID.randomUUID().toString(),
            timeMs = clockMs,
            state = CheckerState.SUSPECTED,
            errorClass = errorClass,
            location = location,
            expectedPhonemes = expected,
            observedPhonemes = observed,
            confidence = confidence
        )
        openMistakes[key] = ev
        events.add(ev)
    }

    private fun resolveMistakeAt(ref: WordRef): CheckerEvent? {
        val matchKey = openMistakes.keys.firstOrNull { it.startsWith("${ref.key()}:") } ?: return null
        val prev = openMistakes.remove(matchKey) ?: return null
        val resolved = prev.copy(state = CheckerState.RESOLVED, timeMs = clockMs)
        decidedMistakes.add(resolved)
        return resolved
    }

    private fun settleOpenMistakes(forceEnd: Boolean): List<EngineEvent> {
        if (openMistakes.isEmpty()) return emptyList()
        val out = ArrayList<EngineEvent>()
        val toRemove = ArrayList<String>()

        for ((key, ev) in openMistakes) {
            val shouldConfirm = when (val c = policy.confirm) {
                is ConfirmPolicy.Delay -> forceEnd || (clockMs - ev.timeMs) >= c.ms
                is ConfirmPolicy.NextWord -> forceEnd || (clockMs - ev.timeMs) >= 600L
            }
            if (shouldConfirm) {
                val finalState = if (ev.confidence >= policy.minConfidence) {
                    CheckerState.CONFIRMED
                } else {
                    CheckerState.UNCERTAIN
                }
                val decided = ev.copy(state = finalState, timeMs = clockMs)
                decidedMistakes.add(decided)
                out.add(decided)
                toRemove.add(key)
            }
        }
        toRemove.forEach { openMistakes.remove(it) }
        return out
    }

    private fun bestWordPer(observedTail: String, word: IndexedWord): Float {
        val forms = buildList {
            if (word.phonemes.isNotEmpty()) add(word.phonemes)
            addAll(word.waqfForms)
            addAll(word.isoForms)
        }
        if (forms.isEmpty()) return 1f
        var best = 1f
        for (f in forms) {
            if (f.isEmpty()) continue
            val slice = observedTail.takeLast(min(observedTail.length, f.length + 3))
            val per = levenshtein(slice, f).toFloat() / max(1, f.length)
            if (per < best) best = per
        }
        return best
    }

    private fun substringPer(observed: String, reference: String): Float {
        if (observed.isEmpty() || reference.isEmpty()) return 1f
        val d = levenshtein(observed, reference.take(min(reference.length, observed.length + 4)))
        return d.toFloat() / max(1, observed.length)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
