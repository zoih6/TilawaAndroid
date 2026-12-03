package com.tilawa.android.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tilawa.android.data.DisplayAyah
import com.tilawa.android.data.QuranRepository
import com.tilawa.android.data.ReadingTheme
import com.tilawa.android.data.RecitationSessionRecord
import com.tilawa.android.data.SettingsRepository
import com.tilawa.android.data.SurahSummary
import com.tilawa.android.data.UserSettings
import com.tilawa.android.engine.AudioCaptureEngine
import com.tilawa.android.engine.CapabilityEvent
import com.tilawa.android.engine.CheckerEvent
import com.tilawa.android.engine.CheckerState
import com.tilawa.android.engine.DownloadProgress
import com.tilawa.android.engine.ErrorClass
import com.tilawa.android.engine.MemorizationPassage
import com.tilawa.android.engine.ModelAssetManager
import com.tilawa.android.engine.ModelTierSpec
import com.tilawa.android.engine.OnnxZipformerListener
import com.tilawa.android.engine.PositionEvent
import com.tilawa.android.engine.PreferredTier
import com.tilawa.android.engine.ReferenceIndex
import com.tilawa.android.engine.SessionMode
import com.tilawa.android.engine.TilawaModelRegistry
import com.tilawa.android.engine.TilawaSessionEngine
import com.tilawa.android.engine.TrackerState
import com.tilawa.android.engine.WordRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class TilawaUiState(
    val isQuranLoaded: Boolean = false,
    val surahs: List<SurahSummary> = emptyList(),
    val currentSurah: Int = 1,
    val currentAyahs: List<DisplayAyah> = emptyList(),
    val sessionMode: SessionMode = SessionMode.FREE,
    val passage: MemorizationPassage = MemorizationPassage(1, 1, 7),
    val hideAyahsForHifz: Boolean = false,
    val isDownloadingModel: Boolean = false,
    val downloadProgress: DownloadProgress? = null,
    val isEngineReady: Boolean = false,
    val activeTierSpec: ModelTierSpec? = null,
    val isListening: Boolean = false,
    val trackerState: TrackerState = TrackerState.ACQUIRING,
    val currentWord: WordRef? = null,
    val expectedWord: WordRef? = null,
    val recitedWordKeys: Set<String> = emptySet(),
    val wordMistakes: Map<String, CheckerEvent> = emptyMap(),
    val latestMistake: CheckerEvent? = null,
    val voiceLevelDb: Float = -60f,
    val sessionClockMs: Long = 0L,
    val errorBanner: String? = null,
    val settings: UserSettings = UserSettings(),
    val history: List<RecitationSessionRecord> = emptyList(),
    val cachedSizeBytes: Long = 0L
)

class TilawaViewModel(
    private val appContext: Context,
    private val quranRepo: QuranRepository,
    private val settingsRepo: SettingsRepository,
    private val assetManager: ModelAssetManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(TilawaUiState())
    val uiState: StateFlow<TilawaUiState> = _uiState.asStateFlow()

    private val engineMutex = Mutex()
    private var onnxListener: OnnxZipformerListener? = null
    private var referenceIndex: ReferenceIndex? = null
    private var loadedTierId: String? = null
    private var audioCapture: AudioCaptureEngine? = null
    private var activeSession: TilawaSessionEngine? = null

    init {
        viewModelScope.launch {
            quranRepo.ensureLoaded()
            val surahs = quranRepo.getSurahList()
            val initialAyahs = quranRepo.getAyahs(1)
            val resolved = TilawaModelRegistry.resolveTier(appContext, PreferredTier.AUTO)
            _uiState.update {
                it.copy(
                    isQuranLoaded = true,
                    surahs = surahs,
                    currentSurah = 1,
                    currentAyahs = initialAyahs,
                    activeTierSpec = resolved,
                    cachedSizeBytes = assetManager.totalCachedSizeBytes()
                )
            }
        }

        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                val resolved = TilawaModelRegistry.resolveTier(appContext, s.preferredTier)
                _uiState.update { it.copy(settings = s, activeTierSpec = resolved) }
            }
        }

        viewModelScope.launch {
            settingsRepo.historyFlow.collect { list ->
                _uiState.update { it.copy(history = list) }
            }
        }
    }

    fun selectSurah(surahNumber: Int) {
        val ayahs = quranRepo.getAyahs(surahNumber)
        val maxAyah = ayahs.size.coerceAtLeast(1)
        _uiState.update {
            it.copy(
                currentSurah = surahNumber,
                currentAyahs = ayahs,
                passage = MemorizationPassage(surahNumber, 1, minOf(10, maxAyah)),
                currentWord = null,
                expectedWord = null,
                wordMistakes = emptyMap(),
                recitedWordKeys = emptySet(),
                latestMistake = null
            )
        }
    }

    fun setSessionMode(mode: SessionMode) {
        if (_uiState.value.isListening) return
        _uiState.update { it.copy(sessionMode = mode) }
    }

    fun setMemorizationPassage(passage: MemorizationPassage) {
        if (_uiState.value.isListening) return
        val ayahs = quranRepo.getAyahs(passage.surah)
        _uiState.update {
            it.copy(
                currentSurah = passage.surah,
                currentAyahs = ayahs,
                sessionMode = SessionMode.MEMORIZATION,
                passage = passage,
                wordMistakes = emptyMap(),
                recitedWordKeys = emptySet(),
                latestMistake = null
            )
        }
    }

    fun toggleHideAyahs() {
        _uiState.update { it.copy(hideAyahsForHifz = !it.hideAyahsForHifz) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun onMicrophonePermissionDenied() {
        _uiState.update {
            it.copy(errorBanner = "يرجى السماح بصلاحية الميكروفون من إعدادات الجهاز لمتابعة تلاوتك.")
        }
    }

    fun prepareModelNow() {
        viewModelScope.launch {
            ensureEngineReady()
        }
    }

    fun clearModelCache() {
        viewModelScope.launch(Dispatchers.IO) {
            if (_uiState.value.isListening) return@launch
            engineMutex.withLock {
                onnxListener?.close()
                onnxListener = null
                loadedTierId = null
                assetManager.clearCache()
            }
            _uiState.update {
                it.copy(
                    isEngineReady = false,
                    cachedSizeBytes = 0L,
                    downloadProgress = null
                )
            }
        }
    }

    private suspend fun ensureEngineReady(): Boolean = engineMutex.withLock {
        val tier = TilawaModelRegistry.resolveTier(appContext, _uiState.value.settings.preferredTier)
        if (onnxListener != null && referenceIndex != null && loadedTierId == tier.id) {
            return true
        }

        _uiState.update {
            it.copy(isDownloadingModel = true, errorBanner = null, activeTierSpec = tier)
        }

        return try {
            val ready = assetManager.ensureAssets(tier) { progress ->
                _uiState.update { it.copy(downloadProgress = progress) }
            }

            _uiState.update {
                it.copy(
                    downloadProgress = DownloadProgress("warmup", "تهيئة محرك الذكاء الاصطناعي...", 1, 1, true)
                )
            }

            withContext(Dispatchers.Default) {
                if (referenceIndex == null) {
                    referenceIndex = ReferenceIndex.loadFromFile(ready.referenceFile)
                }
                onnxListener?.close()
                val listener = OnnxZipformerListener(tier, ready.modelFile)
                listener.warmup()
                onnxListener = listener
                loadedTierId = tier.id
            }

            _uiState.update {
                it.copy(
                    isDownloadingModel = false,
                    downloadProgress = null,
                    isEngineReady = true,
                    cachedSizeBytes = assetManager.totalCachedSizeBytes()
                )
            }
            true
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(
                    isDownloadingModel = false,
                    downloadProgress = null,
                    errorBanner = "تعذر تجهيز النموذج الصوتي: ${t.localizedMessage ?: "تحقق من الاتصال بالإنترنت للتنزيل الأول"}"
                )
            }
            false
        }
    }

    fun startRecitation() {
        if (_uiState.value.isListening || _uiState.value.isDownloadingModel) return

        viewModelScope.launch {
            val ready = ensureEngineReady()
            if (!ready) return@launch

            val state = _uiState.value
            val tier = state.activeTierSpec ?: return@launch
            val listener = onnxListener ?: return@launch
            val refIndex = referenceIndex ?: return@launch

            listener.resetStates()
            val capabilities = CapabilityEvent(
                modelVersion = tier.id,
                modelRelease = tier.version,
                referenceVersion = refIndex.version,
                supported = ErrorClass.entries,
                tier = tier.tier,
                backend = "onnxruntime-android/cpu",
                modelSha256 = tier.sha256
            )

            val session = TilawaSessionEngine(
                mode = state.sessionMode,
                passage = if (state.sessionMode == SessionMode.MEMORIZATION) state.passage else null,
                policy = state.settings.toSessionPolicy(),
                index = refIndex,
                capabilities = capabilities
            )
            activeSession = session

            _uiState.update {
                it.copy(
                    isListening = true,
                    trackerState = TrackerState.ACQUIRING,
                    currentWord = null,
                    expectedWord = if (state.sessionMode == SessionMode.MEMORIZATION) {
                        WordRef(state.passage.surah, state.passage.fromAyah, 1)
                    } else null,
                    wordMistakes = emptyMap(),
                    recitedWordKeys = emptySet(),
                    latestMistake = null,
                    sessionClockMs = 0L,
                    errorBanner = null
                )
            }

            val capture = AudioCaptureEngine(enableVad = state.settings.enableVad)
            audioCapture = capture
            capture.start(
                scope = viewModelScope,
                onSamples = { samples ->
                    val ev = listener.push(samples)
                    if (ev != null) {
                        val events = session.pushEvidence(ev)
                        applyEngineEvents(events, session.nowMs())
                    }
                },
                onLevelDb = { db ->
                    _uiState.update { it.copy(voiceLevelDb = db) }
                },
                onError = { err ->
                    _uiState.update {
                        it.copy(
                            isListening = false,
                            errorBanner = err.localizedMessage ?: "حدث خطأ أثناء التسجيل الصوتي"
                        )
                    }
                }
            )
        }
    }

    fun stopRecitation() {
        if (!_uiState.value.isListening) return
        audioCapture?.stop()
        audioCapture = null

        viewModelScope.launch(Dispatchers.Default) {
            val session = activeSession
            val listener = onnxListener
            if (listener != null && session != null) {
                listener.end()?.let { tail ->
                    applyEngineEvents(session.pushEvidence(tail), session.nowMs())
                }
                applyEngineEvents(session.end(), session.nowMs())

                val state = _uiState.value
                val confirmed = session.confirmedMistakes()
                val resolvedCount = state.wordMistakes.values.count { it.state == CheckerState.RESOLVED }
                val record = RecitationSessionRecord(
                    id = session.id,
                    timestampMs = System.currentTimeMillis(),
                    modeName = if (state.sessionMode == SessionMode.MEMORIZATION) "تسميع مقطع" else "تلاوة حرة",
                    surahNumber = state.currentSurah,
                    surahName = quranRepo.getSurahName(state.currentSurah),
                    fromAyah = if (state.sessionMode == SessionMode.MEMORIZATION) state.passage.fromAyah else 1,
                    toAyah = if (state.sessionMode == SessionMode.MEMORIZATION) state.passage.toAyah else state.currentAyahs.size,
                    durationMs = session.nowMs(),
                    confirmedMistakes = confirmed,
                    selfCorrectionsCount = resolvedCount
                )
                if (session.nowMs() >= 1000L) {
                    settingsRepo.appendSessionRecord(record)
                }
            }
            activeSession = null
            _uiState.update { it.copy(isListening = false, voiceLevelDb = -60f) }
        }
    }

    private fun applyEngineEvents(events: List<com.tilawa.android.engine.EngineEvent>, clockMs: Long) {
        if (events.isEmpty()) {
            _uiState.update { it.copy(sessionClockMs = clockMs) }
            return
        }

        _uiState.update { prev ->
            var state = prev.copy(sessionClockMs = clockMs)
            val mistakes = prev.wordMistakes.toMutableMap()
            val recited = prev.recitedWordKeys.toMutableSet()
            var latestMistake = prev.latestMistake

            for (ev in events) {
                when (ev) {
                    is PositionEvent -> {
                        val topWord = ev.observed.firstOrNull()?.word
                        if (topWord != null) {
                            recited.add(topWord.key())
                            if (state.sessionMode == SessionMode.FREE && topWord.surah != state.currentSurah) {
                                state = state.copy(
                                    currentSurah = topWord.surah,
                                    currentAyahs = quranRepo.getAyahs(topWord.surah)
                                )
                            }
                        }
                        state = state.copy(
                            trackerState = ev.state,
                            currentWord = topWord ?: state.currentWord,
                            expectedWord = ev.expected ?: state.expectedWord
                        )
                    }

                    is CheckerEvent -> {
                        mistakes[ev.location.key()] = ev
                        if (ev.state == CheckerState.CONFIRMED || ev.state == CheckerState.SUSPECTED) {
                            latestMistake = ev
                        }
                    }

                    is CapabilityEvent -> Unit
                }
            }

            state.copy(
                wordMistakes = mistakes,
                recitedWordKeys = recited,
                latestMistake = latestMistake
            )
        }
    }

    // Settings updates
    fun updateTheme(theme: ReadingTheme) = viewModelScope.launch { settingsRepo.updateTheme(theme) }
    fun updateFontSize(sp: Float) = viewModelScope.launch { settingsRepo.updateFontSize(sp) }
    fun updatePreferredTier(tier: PreferredTier) = viewModelScope.launch { settingsRepo.updatePreferredTier(tier) }
    fun updateConfirmOnNextWord(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateConfirmOnNextWord(enabled) }
    fun updateMinConfidence(value: Float) = viewModelScope.launch { settingsRepo.updateMinConfidence(value) }
    fun updateEnableVad(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateEnableVad(enabled) }
    fun clearHistory() = viewModelScope.launch { settingsRepo.clearHistory() }

    override fun onCleared() {
        super.onCleared()
        audioCapture?.stop()
        onnxListener?.close()
    }

    class Factory(
        private val appContext: Context,
        private val quranRepo: QuranRepository,
        private val settingsRepo: SettingsRepository,
        private val assetManager: ModelAssetManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TilawaViewModel(appContext, quranRepo, settingsRepo, assetManager) as T
        }
    }
}
