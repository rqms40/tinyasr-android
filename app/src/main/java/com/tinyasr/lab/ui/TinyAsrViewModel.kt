package com.tinyasr.lab.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tinyasr.lab.engine.AsrEvent
import com.tinyasr.lab.engine.AsrJsonParser
import com.tinyasr.lab.engine.AudioPipeline
import com.tinyasr.lab.engine.ContextBiasing
import com.tinyasr.lab.engine.EngineSettings
import com.tinyasr.lab.engine.FileBenchmarkResult
import com.tinyasr.lab.engine.LidResult
import com.tinyasr.lab.engine.ModelCatalog
import com.tinyasr.lab.engine.ModelPack
import com.tinyasr.lab.engine.ModelRepository
import com.tinyasr.lab.engine.TinyAsrEngineManager
import com.tinyasr.lab.engine.WordToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class AppTab { Live, File, Lid, Models }

data class LiveUiState(
    val isRecording: Boolean = false,
    val isFinalizing: Boolean = false,
    val autoDetectLanguage: Boolean = false,
    val selectedPackId: String = ModelCatalog.DEFAULT_PACK_ID,
    val selectedLangCode: String = "en",
    val activeSessionLang: String? = null,
    val lidDetectedNote: String? = null,
    val committedWords: List<WordToken> = emptyList(),
    val partialOpen: List<WordToken> = emptyList(),
    val partialTail: List<WordToken> = emptyList(),
    val lastEouProb: Float? = null,
    val lastEouAt: Float? = null,
    val elapsedSec: Float = 0f,
    val avgPushMs: Float = 0f,
    val showTimestamps: Boolean = false,
    val waveform: List<Float> = List(48) { 0.04f },
    val hasLastRecording: Boolean = false
) {
    val formattedCommitted: String
        get() = AsrJsonParser.formatWords(committedWords)

    val formattedPartial: String
        get() = AsrJsonParser.formatWords(partialOpen + partialTail)

    val hasAnyText: Boolean
        get() = committedWords.isNotEmpty() || partialOpen.isNotEmpty() || partialTail.isNotEmpty()
}

data class FileUiState(
    val isTranscribing: Boolean = false,
    val statusText: String? = null,
    val progress: Float = 0f,
    val positionSec: Float = 0f,
    val autoDetectLanguage: Boolean = true,
    val streamingWords: List<WordToken> = emptyList(),
    val result: FileBenchmarkResult? = null,
    val showTimestamps: Boolean = false
)

data class LidUiState(
    val isRecording: Boolean = false,
    val isAnalyzing: Boolean = false,
    val recordedSec: Float = 0f,
    val exactMode: Boolean = false,
    val restrictToInstalled: Boolean = false,
    val waveform: List<Float> = List(36) { 0.04f },
    val result: LidResult? = null
)

data class ModelsUiState(
    val installedPackIds: Set<String> = emptySet(),
    val loadedPackId: String? = null,
    val downloadingProgress: Map<String, Float> = emptyMap(),
    val totalStorageBytes: Long = 0L,
    val searchQuery: String = ""
)

data class MainUiState(
    val isInitializing: Boolean = true,
    val initStatus: String = "Preparing TinyASR offline engine…",
    val engineVersion: Int = 0,
    val bigCoreCount: Int = 0,
    val activeThreads: Int = 1,
    val loadedChunkMs: Int = 0,
    val currentTab: AppTab = AppTab.Live,
    val settings: EngineSettings = EngineSettings(),
    val live: LiveUiState = LiveUiState(),
    val file: FileUiState = FileUiState(),
    val lid: LidUiState = LidUiState(),
    val models: ModelsUiState = ModelsUiState(),
    val errorBanner: String? = null,
    val snackbarMessage: String? = null
)

class TinyAsrViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = ModelRepository(appContext)
    private val engine = TinyAsrEngineManager(repository)
    private val lastRecordingFile = File(appContext.cacheDir, "last_recording.wav")

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var liveJob: Job? = null
    private var fileJob: Job? = null
    private var lidJob: Job? = null
    private val downloadJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            bootstrapEngine()
        }
    }

    private suspend fun bootstrapEngine() {
        try {
            repository.ensureCoreModelsExtracted { msg ->
                _uiState.update { it.copy(initStatus = msg) }
            }
            _uiState.update { it.copy(initStatus = "Loading native INT4 Zipformer engine…") }
            val settings = _uiState.value.settings
            engine.initialize(settings)
            val defaultPack = ModelCatalog.packs.first { it.id == ModelCatalog.DEFAULT_PACK_ID }
            engine.ensurePackLoaded(defaultPack, settings)
            refreshModelInventory()
            _uiState.update {
                it.copy(
                    isInitializing = false,
                    engineVersion = engine.engineVersion,
                    bigCoreCount = engine.bigCoreCount,
                    activeThreads = engine.activeThreads,
                    loadedChunkMs = engine.loadedChunkMs,
                    live = it.live.copy(hasLastRecording = lastRecordingFile.exists())
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isInitializing = false,
                    errorBanner = "Initialization failed: ${e.message}"
                )
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun updateSettings(newSettings: EngineSettings) {
        _uiState.update { it.copy(settings = newSettings) }
        viewModelScope.launch {
            try {
                val currentPack = ModelCatalog.packs.firstOrNull {
                    it.id == (_uiState.value.models.loadedPackId ?: _uiState.value.live.selectedPackId)
                } ?: return@launch
                if (!_uiState.value.live.isRecording && !_uiState.value.file.isTranscribing) {
                    engine.ensurePackLoaded(currentPack, newSettings)
                    _uiState.update {
                        it.copy(
                            activeThreads = engine.activeThreads,
                            loadedChunkMs = engine.loadedChunkMs
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorBanner = e.message) }
            }
        }
    }

    fun updateContextBiasing(biasing: ContextBiasing) {
        updateSettings(_uiState.value.settings.copy(contextBiasing = biasing))
    }

    // ---------------- LIVE DICTATION ----------------

    fun selectLiveLanguage(pack: ModelPack, langCode: String) {
        if (_uiState.value.live.isRecording) return
        viewModelScope.launch {
            try {
                engine.ensurePackLoaded(pack, _uiState.value.settings)
                refreshModelInventory()
                _uiState.update {
                    it.copy(
                        live = it.live.copy(
                            autoDetectLanguage = false,
                            selectedPackId = pack.id,
                            selectedLangCode = langCode,
                            lidDetectedNote = null
                        ),
                        loadedChunkMs = engine.loadedChunkMs
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorBanner = e.message) }
            }
        }
    }

    fun setLiveAutoDetect(enabled: Boolean) {
        if (_uiState.value.live.isRecording) return
        _uiState.update {
            it.copy(live = it.live.copy(autoDetectLanguage = enabled, lidDetectedNote = null))
        }
    }

    fun toggleLiveTimestamps() {
        _uiState.update { it.copy(live = it.live.copy(showTimestamps = !it.live.showTimestamps)) }
    }

    fun clearLiveTranscript() {
        if (_uiState.value.live.isRecording) return
        _uiState.update {
            it.copy(
                live = it.live.copy(
                    committedWords = emptyList(),
                    partialOpen = emptyList(),
                    partialTail = emptyList(),
                    lastEouProb = null,
                    lastEouAt = null,
                    elapsedSec = 0f,
                    avgPushMs = 0f,
                    lidDetectedNote = null
                )
            )
        }
    }

    fun toggleLiveRecording() {
        if (_uiState.value.live.isRecording) {
            stopLiveRecording()
        } else {
            startLiveRecording()
        }
    }

    private fun startLiveRecording() {
        if (_uiState.value.isInitializing || _uiState.value.live.isRecording) return
        if (_uiState.value.lid.isRecording) stopLidRecording()

        liveJob = viewModelScope.launch {
            val recordedChunks = mutableListOf<FloatArray>()
            val pendingLidBuffer = mutableListOf<FloatArray>()
            var pendingLidSamples = 0
            var sessionStarted = false
            var totalSamples = 0
            var pushCount = 0
            var pushTotalMs = 0.0

            val initialLive = _uiState.value.live
            val settings = _uiState.value.settings
            val autoDetect = initialLive.autoDetectLanguage

            _uiState.update {
                it.copy(
                    live = it.live.copy(
                        isRecording = true,
                        isFinalizing = false,
                        committedWords = emptyList(),
                        partialOpen = emptyList(),
                        partialTail = emptyList(),
                        lastEouProb = null,
                        lastEouAt = null,
                        elapsedSec = 0f,
                        avgPushMs = 0f,
                        activeSessionLang = if (autoDetect) null else initialLive.selectedLangCode,
                        lidDetectedNote = if (autoDetect) "Listening to detect language…" else null
                    ),
                    errorBanner = null
                )
            }

            try {
                if (!autoDetect) {
                    val pack = ModelCatalog.packs.first { it.id == initialLive.selectedPackId }
                    engine.ensurePackLoaded(pack, settings)
                    val actualLang = engine.startLiveSession(initialLive.selectedLangCode, settings)
                    sessionStarted = true
                    refreshModelInventory()
                    _uiState.update { it.copy(live = it.live.copy(activeSessionLang = actualLang)) }
                }

                AudioPipeline.recordStream { chunk, rms ->
                    recordedChunks += chunk
                    totalSamples += chunk.size
                    val elapsed = totalSamples / AudioPipeline.SAMPLE_RATE.toFloat()

                    _uiState.update { st ->
                        val nextWave = st.live.waveform.drop(1) + rms.coerceIn(0.04f, 1f)
                        st.copy(live = st.live.copy(waveform = nextWave, elapsedSec = elapsed))
                    }

                    if (!sessionStarted) {
                        pendingLidBuffer += chunk
                        pendingLidSamples += chunk.size
                        // Wait for ~2.2 seconds of audio before running TinyLID
                        if (pendingLidSamples >= AudioPipeline.SAMPLE_RATE * 22 / 10) {
                            val combined = concatChunks(pendingLidBuffer)
                            val installedIds = repository.installedPackIds()
                            val candidates = ModelCatalog.packs
                                .filter { it.id in installedIds }
                                .flatMap { it.languages }
                                .distinct()

                            val detected = engine.detectLanguageForCandidates(combined, candidates)
                            val (targetPack, targetLang, note) = if (detected != null) {
                                val (code, prob) = detected
                                val p = ModelCatalog.packForLanguage(code, installedIds)
                                    ?: ModelCatalog.packs.first { it.id == ModelCatalog.DEFAULT_PACK_ID }
                                val pct = (prob * 100f).toInt()
                                Triple(p, code, "TinyLID: ${ModelCatalog.languageName(code)} ($pct%)")
                            } else {
                                val fallbackPack = ModelCatalog.packs.first { it.id == initialLive.selectedPackId }
                                Triple(
                                    fallbackPack,
                                    initialLive.selectedLangCode,
                                    "No speech detected yet — using ${ModelCatalog.languageName(initialLive.selectedLangCode)}"
                                )
                            }

                            engine.ensurePackLoaded(targetPack, settings)
                            val actualLang = engine.startLiveSession(targetLang, settings)
                            sessionStarted = true
                            refreshModelInventory()

                            val t0 = System.nanoTime()
                            val events = engine.pushLiveAudio(combined)
                            val dtMs = (System.nanoTime() - t0) / 1e6
                            pushCount++
                            pushTotalMs += dtMs
                            pendingLidBuffer.clear()
                            _uiState.update {
                                it.copy(
                                    live = it.live.copy(
                                        selectedPackId = targetPack.id,
                                        selectedLangCode = actualLang,
                                        activeSessionLang = actualLang,
                                        lidDetectedNote = note,
                                        avgPushMs = (pushTotalMs / pushCount).toFloat()
                                    )
                                )
                            }
                            applyLiveEvents(events)
                        }
                    } else {
                        val t0 = System.nanoTime()
                        val events = engine.pushLiveAudio(chunk)
                        val dtMs = (System.nanoTime() - t0) / 1e6
                        pushCount++
                        pushTotalMs += dtMs
                        if (events.isNotEmpty()) {
                            applyLiveEvents(events)
                        }
                        _uiState.update {
                            it.copy(live = it.live.copy(avgPushMs = (pushTotalMs / pushCount).toFloat()))
                        }
                    }
                }
            } catch (ce: CancellationException) {
                // Normal stop path: finalize the session for full-context second-pass & TinyPAR
                _uiState.update { it.copy(live = it.live.copy(isRecording = false, isFinalizing = true)) }
                try {
                    if (!sessionStarted && pendingLidBuffer.isNotEmpty()) {
                        val combined = concatChunks(pendingLidBuffer)
                        val pack = ModelCatalog.packs.first { it.id == _uiState.value.live.selectedPackId }
                        engine.ensurePackLoaded(pack, settings)
                        engine.startLiveSession(_uiState.value.live.selectedLangCode, settings)
                        applyLiveEvents(engine.pushLiveAudio(combined))
                        sessionStarted = true
                    }
                    if (sessionStarted) {
                        val finalEvents = engine.finishLiveSession()
                        applyLiveEvents(finalEvents)
                    }
                    if (recordedChunks.isNotEmpty()) {
                        val fullPcm = concatChunks(recordedChunks)
                        if (fullPcm.size > AudioPipeline.SAMPLE_RATE / 2) {
                            AudioPipeline.savePcmAsWav(lastRecordingFile, fullPcm)
                        }
                    }
                } catch (e: Exception) {
                    _uiState.update { it.copy(errorBanner = "Finalize error: ${e.message}") }
                } finally {
                    _uiState.update {
                        it.copy(
                            live = it.live.copy(
                                isRecording = false,
                                isFinalizing = false,
                                partialOpen = emptyList(),
                                partialTail = emptyList(),
                                waveform = List(48) { 0.04f },
                                hasLastRecording = lastRecordingFile.exists()
                            )
                        )
                    }
                }
                throw ce
            } catch (e: Exception) {
                engine.cancelLiveSession()
                _uiState.update {
                    it.copy(
                        live = it.live.copy(
                            isRecording = false,
                            isFinalizing = false,
                            waveform = List(48) { 0.04f }
                        ),
                        errorBanner = e.message ?: "Live recording failed"
                    )
                }
            }
        }
    }

    private fun stopLiveRecording() {
        liveJob?.cancel()
        liveJob = null
    }

    private fun applyLiveEvents(events: List<AsrEvent>) {
        if (events.isEmpty()) return
        _uiState.update { st ->
            var committed = st.live.committedWords
            var open = st.live.partialOpen
            var tail = st.live.partialTail
            var eouProb = st.live.lastEouProb
            var eouAt = st.live.lastEouAt

            for (ev in events) {
                when (ev) {
                    is AsrEvent.Commit -> {
                        committed = committed + ev.words
                    }
                    is AsrEvent.Replace -> {
                        committed = ev.words
                    }
                    is AsrEvent.Partial -> {
                        open = ev.open
                        tail = ev.tail
                    }
                    is AsrEvent.Eou -> {
                        eouProb = ev.probability
                        eouAt = ev.at
                    }
                }
            }
            st.copy(
                live = st.live.copy(
                    committedWords = committed,
                    partialOpen = open,
                    partialTail = tail,
                    lastEouProb = eouProb,
                    lastEouAt = eouAt
                )
            )
        }
    }

    // ---------------- FILE TRANSCRIPTION & BENCHMARK ----------------

    fun setFileAutoDetect(enabled: Boolean) {
        _uiState.update { it.copy(file = it.file.copy(autoDetectLanguage = enabled)) }
    }

    fun toggleFileTimestamps() {
        _uiState.update { it.copy(file = it.file.copy(showTimestamps = !it.file.showTimestamps)) }
    }

    fun transcribeLastRecording() {
        if (!lastRecordingFile.exists()) {
            showMessage("Record something in the Live tab first.")
            return
        }
        transcribeAudioUri(Uri.fromFile(lastRecordingFile), "Last Live Recording (WAV)")
    }

    fun transcribeAudioUri(uri: Uri, overrideName: String? = null) {
        if (_uiState.value.file.isTranscribing || _uiState.value.isInitializing) return
        if (_uiState.value.live.isRecording) stopLiveRecording()

        fileJob = viewModelScope.launch {
            val fileName = overrideName ?: resolveDisplayName(uri)
            val settings = _uiState.value.settings
            val autoDetect = _uiState.value.file.autoDetectLanguage

            _uiState.update {
                it.copy(
                    file = it.file.copy(
                        isTranscribing = true,
                        statusText = "Decoding audio to 16 kHz mono…",
                        progress = 0f,
                        positionSec = 0f,
                        streamingWords = emptyList(),
                        result = null
                    ),
                    errorBanner = null
                )
            }

            try {
                val pcm = AudioPipeline.decodeAudioToMono16k(appContext, uri)
                require(pcm.isNotEmpty()) { "Audio file contains no samples." }

                val installedIds = repository.installedPackIds()
                var detectedByLid = false
                var lidConfidence: Float? = null
                var targetPack: ModelPack
                var targetLang: String

                if (autoDetect) {
                    _uiState.update {
                        it.copy(file = it.file.copy(statusText = "Detecting spoken language (TinyLID + VAD)…"))
                    }
                    val candidates = ModelCatalog.packs
                        .filter { it.id in installedIds }
                        .flatMap { it.languages }
                        .distinct()
                    val det = engine.detectLanguageForCandidates(pcm, candidates)
                    if (det != null) {
                        val (code, prob) = det
                        val pack = ModelCatalog.packForLanguage(code, installedIds)
                        if (pack != null) {
                            targetPack = pack
                            targetLang = code
                            detectedByLid = true
                            lidConfidence = prob
                        } else {
                            targetPack = ModelCatalog.packs.first { it.id == _uiState.value.live.selectedPackId }
                            targetLang = _uiState.value.live.selectedLangCode
                        }
                    } else {
                        targetPack = ModelCatalog.packs.first { it.id == _uiState.value.live.selectedPackId }
                        targetLang = _uiState.value.live.selectedLangCode
                    }
                } else {
                    targetPack = ModelCatalog.packs.first { it.id == _uiState.value.live.selectedPackId }
                    targetLang = _uiState.value.live.selectedLangCode
                }

                _uiState.update {
                    it.copy(
                        file = it.file.copy(
                            statusText = "Running full-context Zipformer (${ModelCatalog.languageName(targetLang)}, beam=${settings.beamWidth})…"
                        )
                    )
                }

                engine.ensurePackLoaded(targetPack, settings)
                refreshModelInventory()

                val benchmark = engine.transcribeFile(
                    fileName = fileName,
                    pcm = pcm,
                    langCode = targetLang,
                    detectedByLid = detectedByLid,
                    lidConfidence = lidConfidence,
                    settings = settings
                ) { progress, posSec, words ->
                    _uiState.update {
                        it.copy(
                            file = it.file.copy(
                                progress = progress,
                                positionSec = posSec,
                                streamingWords = words
                            )
                        )
                    }
                }

                _uiState.update {
                    it.copy(
                        file = it.file.copy(
                            isTranscribing = false,
                            statusText = null,
                            progress = 1f,
                            result = benchmark
                        )
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(file = it.file.copy(isTranscribing = false, statusText = null))
                }
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        file = it.file.copy(isTranscribing = false, statusText = null),
                        errorBanner = "File transcription failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun cancelFileTranscription() {
        fileJob?.cancel()
        fileJob = null
    }

    // ---------------- TINYLID LAB ----------------

    fun setLidExactMode(exact: Boolean) {
        _uiState.update { it.copy(lid = it.lid.copy(exactMode = exact)) }
    }

    fun setLidRestrictToInstalled(restrict: Boolean) {
        _uiState.update { it.copy(lid = it.lid.copy(restrictToInstalled = restrict)) }
    }

    fun toggleLidRecording() {
        if (_uiState.value.lid.isRecording) {
            stopLidRecording()
        } else {
            startLidRecording()
        }
    }

    private fun startLidRecording() {
        if (_uiState.value.isInitializing || _uiState.value.lid.isRecording) return
        if (_uiState.value.live.isRecording) stopLiveRecording()

        lidJob = viewModelScope.launch {
            val chunks = mutableListOf<FloatArray>()
            var totalSamples = 0
            _uiState.update {
                it.copy(
                    lid = it.lid.copy(
                        isRecording = true,
                        isAnalyzing = false,
                        recordedSec = 0f,
                        result = null
                    ),
                    errorBanner = null
                )
            }
            try {
                AudioPipeline.recordStream { pcm, rms ->
                    chunks += pcm
                    totalSamples += pcm.size
                    val sec = totalSamples / AudioPipeline.SAMPLE_RATE.toFloat()
                    _uiState.update { st ->
                        val nextWave = st.lid.waveform.drop(1) + rms.coerceIn(0.04f, 1f)
                        st.copy(lid = st.lid.copy(waveform = nextWave, recordedSec = sec))
                    }
                    // Auto-stop after 10 seconds to keep tests snappy
                    if (sec >= 10f) {
                        throw CancellationException("Auto-stop after 10s")
                    }
                }
            } catch (ce: CancellationException) {
                if (chunks.isNotEmpty()) {
                    analyzeLidPcm(concatChunks(chunks))
                } else {
                    _uiState.update {
                        it.copy(lid = it.lid.copy(isRecording = false, isAnalyzing = false))
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        lid = it.lid.copy(isRecording = false, isAnalyzing = false),
                        errorBanner = "LID capture failed: ${e.message}"
                    )
                }
            }
        }
    }

    private fun stopLidRecording() {
        lidJob?.cancel()
        lidJob = null
    }

    fun analyzeLidAudioUri(uri: Uri) {
        if (_uiState.value.lid.isRecording || _uiState.value.lid.isAnalyzing) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(lid = it.lid.copy(isAnalyzing = true, result = null), errorBanner = null)
            }
            try {
                val pcm = AudioPipeline.decodeAudioToMono16k(appContext, uri)
                analyzeLidPcm(pcm)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        lid = it.lid.copy(isAnalyzing = false),
                        errorBanner = "LID decode failed: ${e.message}"
                    )
                }
            }
        }
    }

    private suspend fun analyzeLidPcm(pcm: FloatArray) {
        _uiState.update {
            it.copy(
                lid = it.lid.copy(
                    isRecording = false,
                    isAnalyzing = true,
                    waveform = List(36) { 0.04f }
                )
            )
        }
        try {
            val lidState = _uiState.value.lid
            val restrict = if (lidState.restrictToInstalled) {
                val installedIds = repository.installedPackIds()
                ModelCatalog.packs
                    .filter { it.id in installedIds }
                    .flatMap { it.languages }
                    .distinct()
            } else null

            val result = engine.runLidLab(
                pcm = pcm,
                exactMode = lidState.exactMode,
                restrictCandidates = restrict
            )
            _uiState.update {
                it.copy(lid = it.lid.copy(isAnalyzing = false, result = result))
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    lid = it.lid.copy(isAnalyzing = false),
                    errorBanner = "TinyLID error: ${e.message}"
                )
            }
        }
    }

    fun jumpToLiveWithDetectedLanguage(langCode: String) {
        val installedIds = repository.installedPackIds()
        val pack = ModelCatalog.packForLanguage(langCode, installedIds)
        if (pack != null) {
            val matchedCode = pack.languages.firstOrNull {
                it.equals(langCode, ignoreCase = true) ||
                    it.substringBefore('-').equals(langCode.substringBefore('-'), ignoreCase = true)
            } ?: pack.languages.first()
            selectLiveLanguage(pack, matchedCode)
            selectTab(AppTab.Live)
            showMessage("Switched to ${ModelCatalog.languageName(matchedCode)}")
        } else {
            val availablePack = ModelCatalog.anyPackForLanguage(langCode)
            if (availablePack != null) {
                selectTab(AppTab.Models)
                updateModelSearch(ModelCatalog.languageName(langCode))
                showMessage("Download \"${availablePack.displayName}\" to transcribe in ${ModelCatalog.languageName(langCode)}")
            } else {
                showMessage("No ASR pack available yet for $langCode")
            }
        }
    }

    // ---------------- MODEL MANAGER ----------------

    fun updateModelSearch(query: String) {
        _uiState.update { it.copy(models = it.models.copy(searchQuery = query)) }
    }

    fun downloadModelPack(pack: ModelPack) {
        if (downloadJobs.containsKey(pack.id)) return
        downloadJobs[pack.id] = viewModelScope.launch {
            _uiState.update {
                it.copy(models = it.models.copy(downloadingProgress = it.models.downloadingProgress + (pack.id to 0.01f)))
            }
            val result = repository.downloadPack(pack) { progress ->
                _uiState.update {
                    it.copy(models = it.models.copy(downloadingProgress = it.models.downloadingProgress + (pack.id to progress)))
                }
            }
            downloadJobs.remove(pack.id)
            _uiState.update {
                it.copy(models = it.models.copy(downloadingProgress = it.models.downloadingProgress - pack.id))
            }
            result.onSuccess {
                refreshModelInventory()
                showMessage("${pack.displayName} ready for offline use")
            }.onFailure { err ->
                if (err !is CancellationException) {
                    _uiState.update { it.copy(errorBanner = "Download failed: ${err.message}") }
                }
            }
        }
    }

    fun cancelModelDownload(packId: String) {
        downloadJobs.remove(packId)?.cancel()
        _uiState.update {
            it.copy(models = it.models.copy(downloadingProgress = it.models.downloadingProgress - packId))
        }
    }

    fun deleteModelPack(pack: ModelPack) {
        if (pack.bundled) return
        if (_uiState.value.models.loadedPackId == pack.id) {
            val defaultPack = ModelCatalog.packs.first { it.bundled }
            selectLiveLanguage(defaultPack, defaultPack.languages.first())
        }
        if (repository.deletePack(pack)) {
            refreshModelInventory()
            showMessage("Removed ${pack.displayName}")
        }
    }

    fun activateModelPack(pack: ModelPack) {
        selectLiveLanguage(pack, pack.languages.first())
        selectTab(AppTab.Live)
        showMessage("Loaded ${pack.displayName}")
    }

    private fun refreshModelInventory() {
        _uiState.update {
            it.copy(
                models = it.models.copy(
                    installedPackIds = repository.installedPackIds(),
                    loadedPackId = engine.loadedPackId,
                    totalStorageBytes = repository.totalStorageBytes()
                )
            )
        }
    }

    private fun concatChunks(chunks: List<FloatArray>): FloatArray {
        val total = chunks.sumOf { it.size }
        val out = FloatArray(total)
        var offset = 0
        for (c in chunks) {
            c.copyInto(out, offset)
            offset += c.size
        }
        return out
    }

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "content") {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    cursor.getString(idx)?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Audio File"
    }

    override fun onCleared() {
        liveJob?.cancel()
        fileJob?.cancel()
        lidJob?.cancel()
        downloadJobs.values.forEach { it.cancel() }
        engine.release()
        super.onCleared()
    }
}
