package com.example.loopsynth

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sin

/**
 * LoopNode representing an interactive sound node on a horizontal 2D synth canvas.
 *
 * @param id Unique identifier.
 * @param x Horizontal position [0f..1f] representing time within the loop.
 * @param y Vertical position [0.1f..0.9f] representing pitch (0.1f = high pitch, 0.9f = low pitch).
 * @param instrumentType Instrument category index (0 = Kick, 1 = Snare, 2 = Warm Bass, 3 = Cosmic Pluck-Synth, ... 7..10 = Custom Slots 0..3).
 * @param intensity Dynamic volume/intensity multiplier [0.2f..1.0f].
 * @param lastTriggeredTime Timestamp (ms) when this node was last triggered (used for visual vibration effects).
 * @param bar Takt (0-basiert), in dem der Ton liegt.
 */
data class LoopNode(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float,
    val instrumentType: Int,
    val intensity: Float = 0.8f,
    val lastTriggeredTime: Long = 0L,
    val bar: Int = 0
) {
    val angle: Float get() = x * 360f
    val radius: Float get() = y
    val sweepAngle: Float get() = 30f
    val size: Float get() = intensity
}

typealias SoundOrb = LoopNode

/**
 * UI state snapshot for the 2D Loop Synthesizer.
 *
 * @param nodes List of active [LoopNode] objects.
 * @param playheadX Smooth horizontal playhead position [0f..1f].
 * @param bpm Playback tempo in Beats Per Minute (60..160).
 * @param isPlaying Playback state.
 * @param selectedInstrument Currently selected instrument index for new nodes.
 * @param isQuantizeEnabled Whether 16-step grid quantization for X axis is enabled.
 * @param canUndo Whether an undo action is currently available.
 * @param scaleMode Active scale mode index (0 = Dur-Pentatonik, 1 = Moll-Pentatonik, 2 = Hirajoshi).
 * @param mutedInstruments Set of instrument indices currently muted.
 * @param kickPulseTimestamp Timestamp (ms) of the last triggered active kick sound.
 * @param recordedCustomSlots Set of custom microphone slot indices (0..3) for which a recording exists.
 * @param recordingSlotIndex Slot index (0..3) currently actively recording, or null if inactive.
 * @param activePatch Currently active [SynthPatch] configuration for the selected instrument.
 * @param savedPresets List of user-saved named synth patches [Pair(name, patch)].
 * @param bars Länge des Loops in Takten (1, 2 oder 4).
 * @param viewBar Angezeigter und bearbeiteter Takt.
 * @param playBar Gerade gespielter Takt.
 * @param swing Swing-Stufe (0 = gerade, 1 = leicht, 2 = stark).
 * @param soloInstruments Spuren auf Solo; ist die Menge nicht leer, schweigen alle anderen.
 * @param trackVolumes Lautstärke je Spur (0..[LoopViewModel.MAX_VOLUME]); fehlende Spuren stehen auf 100 %.
 * @param savedLoops Bibliothek der gespeicherten Loops, neueste zuerst.
 * @param currentLoopName Name, unter dem der aktuelle Loop zuletzt gespeichert oder geladen wurde.
 * @param isExporting Ob gerade eine Audiodatei gerendert wird.
 * @param activeDjEffect Currently active DJ performance pad effect (null = Off, 0 = Freeze/Stutter, 1 = Underwater, 2 = Tape-Stop).
 */
data class LoopUiState(
    val nodes: List<LoopNode> = emptyList(),
    val playheadX: Float = 0f,
    val bpm: Int = 110,
    val isPlaying: Boolean = false,
    val selectedInstrument: Int = 0,
    val isQuantizeEnabled: Boolean = true,
    val canUndo: Boolean = false,
    val scaleMode: Int = 0,
    val mutedInstruments: Set<Int> = emptySet(),
    val kickPulseTimestamp: Long = 0L,
    val recordedCustomSlots: Set<Int> = emptySet(),
    val recordingSlotIndex: Int? = null,
    val activePatch: SynthPatch = SynthPatch(),
    val savedPresets: List<Pair<String, SynthPatch>> = emptyList(),
    val activeDjEffect: Int? = null,
    val bars: Int = 1,
    val viewBar: Int = 0,
    val playBar: Int = 0,
    val swing: Int = 0,
    val soloInstruments: Set<Int> = emptySet(),
    val trackVolumes: Map<Int, Float> = emptyMap(),
    val savedLoops: List<LibraryLoop> = emptyList(),
    val currentLoopName: String? = null,
    val isExporting: Boolean = false
) {
    /** Töne des angezeigten Takts. */
    val orbs: List<LoopNode> get() = nodes.filter { it.bar == viewBar }
    val playheadAngle: Float get() = playheadX * 360f

    fun isAudible(instrumentType: Int): Boolean =
        instrumentType !in mutedInstruments && (soloInstruments.isEmpty() || instrumentType in soloInstruments)

    fun volume(instrumentType: Int): Float = trackVolumes[instrumentType] ?: 1f

    /** Spuren, die durch Stummschaltung oder Solo gerade nicht erklingen. */
    val silentInstruments: Set<Int> get() = (0..10).filterNot(::isAudible).toSet()

    val hasAudibleNodes: Boolean get() = nodes.any { isAudible(it.instrumentType) && volume(it.instrumentType) > 0f }
}

/** Erster freier Name der Form "Name 2", "Name 3" usw. */
internal fun freeLoopName(name: String, existing: List<LibraryLoop>): String {
    val taken = existing.map { it.name }.toSet()
    val base = name.replace(Regex(" \\d+$"), "")
    return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in taken }
}

/**
 * ViewModel managing dynamic 2D [LoopNode] objects, smooth playhead navigation,
 * real-time audio triggering via [AudioEngine], preset pattern generation, undo history,
 * scale mode selection, track muting, custom microphone recording slots, per-track [SynthPatch] storage,
 * and live DJ performance pads (Stutter, Underwater filter, Tape-Stop).
 */
class LoopViewModel(
    application: Application,
    private val audioEngine: AudioEngine = AudioEngine()
) : AndroidViewModel(application) {

    constructor(audioEngine: AudioEngine = AudioEngine()) : this(
        application = Application(),
        audioEngine = audioEngine
    )

    private val _uiState = MutableStateFlow(LoopUiState())
    val uiState: StateFlow<LoopUiState> = _uiState.asStateFlow()

    val activePatch: SynthPatch get() = _uiState.value.activePatch

    private val _pulseTrigger = MutableStateFlow(0f)
    /** StateFlow (0f..1f) pulsing on beat hits to drive visual animations. */
    val pulseTrigger: StateFlow<Float> = _pulseTrigger.asStateFlow()

    private var playheadJob: Job? = null
    private var pulseJob: Job? = null

    // Undo stack keeping up to MAX_UNDO_STEPS snapshots of nodes
    /** @param replaced Vollständiger Loop, falls er durch einen aus der Bibliothek ersetzt wurde. */
    private data class Snapshot(
        val nodes: List<LoopNode>,
        val bars: Int,
        val loopName: String?,
        val replaced: SavedLoop? = null
    )

    private val undoStack = ArrayDeque<Snapshot>()
    private var gestureStart: Snapshot? = null
    private var wasPlayingBeforeRecord: Boolean = false
    private var isAudioActive: Boolean = false
    private var resumeOnStart: Boolean = false
    private var resumeOnFocusGain: Boolean = false

    /** Läuft ausschließlich im Audio-Thread (siehe [renderSequencer]). */
    private val sequencer = Sequencer(AudioEngine.SAMPLE_RATE)

    /** Vom Audio-Thread vorausberechnet; die Anzeige übernimmt sie, sobald [frame] zu hören ist. */
    private class PlayheadMark(val frame: Long, val bar: Int, val x: Float)
    private class NoteMark(val frame: Long, val nodeId: String, val isKick: Boolean)

    private val playheadMarks = ConcurrentLinkedQueue<PlayheadMark>()
    private val noteMarks = ConcurrentLinkedQueue<NoteMark>()

    private val prefs: SharedPreferences? by lazy {
        try {
            getApplication<Application>().getSharedPreferences("loop_synth_prefs", Context.MODE_PRIVATE)
        } catch (e: Exception) {
            null
        }
    }

    /** null ohne echten App-Kontext (Vorschau, Unit-Tests). */
    private val audioFocus: AudioFocus? by lazy {
        try {
            AudioFocus(getApplication<Application>(), ::onAudioFocusLost, ::onAudioFocusGained)
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val MIN_BPM = 60
        const val MAX_BPM = 160
        const val DEFAULT_BPM = 110

        const val MIN_X = 0f
        const val MAX_X = 1f

        const val MIN_Y = 0.1f
        const val MAX_Y = 0.9f

        const val MIN_INTENSITY = 0.2f
        const val MAX_INTENSITY = 1.0f

        /** Lautstärkestufen leise, mittel, laut. */
        val INTENSITY_LEVELS = listOf(0.5f, 0.8f, 1.0f)

        const val MAX_VOLUME = 1.5f

        const val MAX_UNDO_STEPS = 20

        private const val LIBRARY_PREFIX = "loop:"

        /** 10 harmonische Tonstufen (2 Oktaven C-Dur-Pentatonik) */
        val scaleYLevels = Tuning.Y_LEVELS

        /** Wählbare Loop-Längen in Takten. */
        val BAR_OPTIONS = listOf(1, 2, 4)
    }

    init {
        try {
            val filesDir = getApplication<Application>().filesDir
            if (filesDir != null) {
                audioEngine.initStorage(filesDir)
                _uiState.update { it.copy(recordedCustomSlots = audioEngine.recordedSlots()) }
            }
        } catch (e: Exception) {
            // Unattached application context in fallback constructor
        }

        audioEngine.onRenderBlock = ::renderSequencer

        loadPatchesFromPrefs()
        loadSavedPresetsFromPrefs()
        loadLibraryFromPrefs()

        // Letzten Loop fortsetzen, beim ersten Start direkt einen fertigen Beat erzeugen
        if (!restoreLoop()) generateRandomGroove()

        // Clear initial setup from undo stack so board starts clean
        undoStack.clear()
        _uiState.update { it.copy(canUndo = false) }
    }

    fun startAudio() {
        audioEngine.start()
        isAudioActive = true
        if (resumeOnStart) {
            resumeOnStart = false
            setIsPlaying(true)
        }
    }

    /** Hält Ton und Loop an; [startAudio] setzt eine laufende Wiedergabe fort. */
    fun pauseAudio() {
        isAudioActive = false
        if (_uiState.value.isPlaying) {
            resumeOnStart = true
            setIsPlaying(false)
        }
        audioEngine.release()
        // Die Frame-Zählung beginnt beim nächsten Start neu
        playheadMarks.clear()
        noteMarks.clear()
        saveLoop()
    }

    private fun saveLoop() {
        prefs?.edit()
            ?.putString("current_loop", LoopStorage.encode(currentLoop()))
            ?.putString("current_loop_name", _uiState.value.currentLoopName)
            ?.apply()
    }

    private fun restoreLoop(): Boolean {
        val loop = prefs?.getString("current_loop", null)?.let(LoopStorage::decode) ?: return false
        applyLoop(loop, prefs?.getString("current_loop_name", null))
        return true
    }

    private fun currentLoop(): SavedLoop {
        val state = _uiState.value
        return SavedLoop(
            nodes = state.nodes,
            bars = state.bars,
            bpm = state.bpm,
            scaleMode = state.scaleMode,
            swing = state.swing,
            mutedInstruments = state.mutedInstruments,
            trackVolumes = state.trackVolumes,
            patches = audioEngine.patches.withIndex().filter { it.value != SynthPatch() }.associate { it.index to it.value }
        )
    }

    /** Ersetzt den aktuellen Loop vollständig, ohne die Klangeinstellungen ([applyPatches]). */
    private fun applyLoop(loop: SavedLoop, name: String?) {
        audioEngine.currentScaleMode = loop.scaleMode
        audioEngine.volumes.indices.forEach { audioEngine.volumes[it] = loop.trackVolumes[it] ?: 1f }
        _uiState.update {
            it.copy(
                nodes = loop.nodes,
                bars = loop.bars,
                bpm = loop.bpm,
                scaleMode = loop.scaleMode,
                swing = loop.swing,
                mutedInstruments = loop.mutedInstruments,
                trackVolumes = loop.trackVolumes,
                soloInstruments = emptySet(),
                viewBar = it.viewBar.coerceAtMost(loop.bars - 1),
                playBar = it.playBar.coerceAtMost(loop.bars - 1),
                currentLoopName = name
            )
        }
    }

    /** Stellt die Klänge aller Spuren ein; fehlende Spuren erhalten den Standardklang. */
    private fun applyPatches(patches: Map<Int, SynthPatch>) {
        val editor = prefs?.edit()
        audioEngine.patches.indices.forEach { track ->
            val patch = patches[track] ?: SynthPatch()
            audioEngine.patches[track] = patch
            editor?.putString("current_patch_$track", LoopStorage.encodePatch(patch))
        }
        editor?.apply()
        _uiState.update { it.copy(activePatch = audioEngine.patches.getOrElse(it.selectedInstrument) { SynthPatch() }) }
    }

    // =========================================================================
    // Loop-Bibliothek
    // =========================================================================

    private fun loadLibraryFromPrefs() {
        val loops = prefs?.all.orEmpty().mapNotNull { (key, value) ->
            if (!key.startsWith(LIBRARY_PREFIX) || value !is String) return@mapNotNull null
            LoopStorage.decodeEntry(key.removePrefix(LIBRARY_PREFIX), value)
        }
        _uiState.update { it.copy(savedLoops = loops.sortedByDescending(LibraryLoop::savedAt)) }
    }

    private fun storeInLibrary(entry: LibraryLoop) {
        prefs?.edit()?.putString(LIBRARY_PREFIX + entry.name, LoopStorage.encodeEntry(entry))?.apply()
        _uiState.update { state ->
            state.copy(savedLoops = listOf(entry) + state.savedLoops.filterNot { it.name == entry.name })
        }
    }

    /** Speichert den aktuellen Loop samt Klängen; ein Loop mit demselben Namen wird überschrieben. */
    fun saveLoopAs(name: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        storeInLibrary(LibraryLoop(cleanName, System.currentTimeMillis(), currentLoop()))
        _uiState.update { it.copy(currentLoopName = cleanName) }
    }

    /** Ersetzt den aktuellen Loop durch einen gespeicherten (per Undo umkehrbar). */
    fun loadLoop(name: String) {
        val entry = _uiState.value.savedLoops.find { it.name == name } ?: return
        gestureStart = null
        pushUndo(snapshot().copy(replaced = currentLoop()))
        applyLoop(entry.loop, name)
        applyPatches(entry.loop.patches)
    }

    fun duplicateLoop(name: String) {
        val state = _uiState.value
        val entry = state.savedLoops.find { it.name == name } ?: return
        storeInLibrary(entry.copy(name = freeLoopName(name, state.savedLoops), savedAt = System.currentTimeMillis()))
    }

    fun deleteLoop(name: String) {
        prefs?.edit()?.remove(LIBRARY_PREFIX + name)?.apply()
        _uiState.update { state ->
            state.copy(
                savedLoops = state.savedLoops.filterNot { it.name == name },
                currentLoopName = state.currentLoopName.takeIf { it != name }
            )
        }
    }

    // =========================================================================
    // Audio-Export
    // =========================================================================

    /**
     * Rendert den Loop so, wie er gerade klingt, und schreibt ihn als WAV in den Stream aus [open].
     * [onDone] läuft im Main-Thread und meldet, ob es geklappt hat.
     */
    fun exportWav(length: ExportLength, open: () -> OutputStream, onDone: (Boolean) -> Unit) {
        val state = _uiState.value
        if (state.isExporting) return
        _uiState.update { it.copy(isExporting = true) }
        val engine = audioEngine.offlineCopy()
        viewModelScope.launch {
            val succeeded = withContext(Dispatchers.Default) {
                try {
                    val pcm = LoopExport.render(state, engine, length)
                    open().use { LoopExport.writeWav(pcm, it) }
                    true
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            _uiState.update { it.copy(isExporting = false) }
            onDone(succeeded)
        }
    }

    // =========================================================================
    // Unterbrechungen durch andere Apps
    // =========================================================================

    private fun onAudioFocusLost(temporary: Boolean) {
        val wasPlaying = _uiState.value.isPlaying
        if (wasPlaying) stopPlayback()
        resumeOnFocusGain = temporary && (wasPlaying || resumeOnFocusGain)
    }

    private fun onAudioFocusGained() {
        if (!resumeOnFocusGain) return
        resumeOnFocusGain = false
        if (isAudioActive) {
            setIsPlaying(true)
        } else {
            resumeOnStart = true
            audioFocus?.abandon()
        }
    }

    private fun resumeAfterRecording() {
        if (!wasPlayingBeforeRecord) return
        wasPlayingBeforeRecord = false
        if (isAudioActive) setIsPlaying(true) else resumeOnStart = true
    }

    // =========================================================================
    // DJ Performance Pad Effects (0 = Freeze/Stutter, 1 = Unterwasser, 2 = Tape-Stop)
    // =========================================================================

    /**
     * Steuert die 3 Live-DJ-Performance-Pads (activeDjEffect: Int? mit null = Aus, 0 = Freeze/Stutter, 1 = Unterwasser, 2 = Tape-Stop).
     *
     * @param effectIndex Index des DJ-Effekts (null = Aus, 0 = Freeze/Stutter, 1 = Unterwasser, 2 = Tape-Stop).
     */
    fun setDjEffect(effectIndex: Int?) {
        val validEffect = if (effectIndex in 0..2) effectIndex else null

        if (validEffect != 2) {
            audioEngine.masterTapePitchFactor = 1.0f
        }

        audioEngine.masterUnderwaterFilter = (validEffect == 1)

        _uiState.update { it.copy(activeDjEffect = validEffect) }
    }

    // =========================================================================
    // Synth Patch Management & Persistence
    // =========================================================================

    /**
     * Aktualisiert den [SynthPatch] für das aktuell ausgewählte Instrument in [AudioEngine.patches],
     * speichert ihn in [SharedPreferences] unter `"current_patch_$selectedInstrument"`, aktualisiert den
     * State [LoopUiState.activePatch] und spielt optional einen kurzen Vorschau-Ton ab.
     *
     * @param newPatch Der neue [SynthPatch].
     * @param playPreview Ob ein kurzer Vorschau-Ton abgespielt werden soll (z.B. beim Loslassen eines Reglers).
     */
    fun updateActivePatch(newPatch: SynthPatch, playPreview: Boolean = false) {
        val inst = _uiState.value.selectedInstrument
        if (inst in audioEngine.patches.indices) {
            audioEngine.patches[inst] = newPatch
        }
        _uiState.update { it.copy(activePatch = newPatch) }
        savePatchToPrefs("current_patch_$inst", newPatch)

        if (playPreview) {
            audioEngine.triggerSound(
                instrumentType = inst,
                normalizedPitch = 0.5f,
                intensity = 0.8f
            )
        }
    }

    /**
     * Setzt den Klang der aktuellen Spur auf den Standard-[SynthPatch] zurück.
     */
    fun resetActivePatch() {
        val defaultPatch = SynthPatch()
        updateActivePatch(defaultPatch, playPreview = false)
    }

    /**
     * Speichert den aktuellen [SynthPatch] der ausgewählten Spur unter dem Namen [name]
     * in [SharedPreferences] und fügt ihn zu [LoopUiState.savedPresets] hinzu.
     *
     * @param name Name des User-Presets.
     */
    fun saveCurrentPatchAs(name: String) {
        if (name.isBlank()) return
        val currentPatch = _uiState.value.activePatch
        val currentList = _uiState.value.savedPresets
        val updatedList = currentList.filterNot { it.first == name } + (name to currentPatch)
        _uiState.update { it.copy(savedPresets = updatedList) }
        savePresetsToPrefs(updatedList)
    }

    /**
     * Wendet einen gespeicherten [SynthPatch] auf das aktuell ausgewählte Instrument an
     * und spielt einen kurzen Vorschau-Ton ab.
     *
     * @param patch Der anzuwendende [SynthPatch].
     */
    fun loadSavedPatch(patch: SynthPatch) {
        updateActivePatch(patch, playPreview = true)
    }

    /**
     * Löscht das gespeicherte User-Preset mit dem Namen [name] aus [SharedPreferences]
     * und aktualisiert [LoopUiState.savedPresets].
     *
     * @param name Name des zu löschenden Presets.
     */
    fun deleteSavedPatch(name: String) {
        val updatedList = _uiState.value.savedPresets.filterNot { it.first == name }
        _uiState.update { it.copy(savedPresets = updatedList) }
        savePresetsToPrefs(updatedList)
    }

    private fun loadPatchesFromPrefs() {
        val p = prefs ?: return
        for (i in 0..10) {
            val savedStr = p.getString("current_patch_$i", null)
            if (savedStr != null) {
                val patch = LoopStorage.decodePatch(savedStr)
                if (i in audioEngine.patches.indices) {
                    audioEngine.patches[i] = patch
                }
            }
        }
        val currentSelected = _uiState.value.selectedInstrument
        val active = if (currentSelected in audioEngine.patches.indices) {
            audioEngine.patches[currentSelected]
        } else {
            SynthPatch()
        }
        _uiState.update { it.copy(activePatch = active) }
    }

    /** Ob das Onboarding bereits gezeigt wurde (false, wenn keine Preferences verfügbar sind). */
    fun isOnboardingDone(): Boolean = prefs?.getBoolean("onboarding_done", false) ?: true

    fun setOnboardingDone() {
        prefs?.edit()?.putBoolean("onboarding_done", true)?.apply()
    }

    private fun loadSavedPresetsFromPrefs() {
        val p = prefs ?: return
        val rawPresets = p.getString("saved_presets", null) ?: return
        val presets = parsePresetsString(rawPresets)
        _uiState.update { it.copy(savedPresets = presets) }
    }

    private fun savePatchToPrefs(key: String, patch: SynthPatch) {
        val p = prefs ?: return
        p.edit().putString(key, LoopStorage.encodePatch(patch)).apply()
    }

    private fun savePresetsToPrefs(presets: List<Pair<String, SynthPatch>>) {
        val p = prefs ?: return
        p.edit().putString("saved_presets", formatPresetsString(presets)).apply()
    }

    private fun formatPresetsString(presets: List<Pair<String, SynthPatch>>): String {
        return presets.joinToString(";") { (name, patch) ->
            val safeName = name.replace(";", "_").replace("|", "_")
            "$safeName|${LoopStorage.encodePatch(patch)}"
        }
    }

    private fun parsePresetsString(str: String): List<Pair<String, SynthPatch>> {
        if (str.isBlank()) return emptyList()
        return str.split(";").mapNotNull { item ->
            val parts = item.split("|")
            if (parts.size == 2) {
                val name = parts[0]
                val patch = LoopStorage.decodePatch(parts[1])
                name to patch
            } else null
        }
    }

    // =========================================================================
    // Custom Slot Microphone Recording
    // =========================================================================

    /**
     * Startet die Mikrofon-Aufnahme für den angegebenen Custom-Slot (0..3).
     * Setzt [LoopUiState.recordingSlotIndex] auf [slotIndex] und ruft [AudioEngine.recordCustomSample] auf.
     * Pausiert vorher den Loop, falls er lief, und stellt den Zustand nach der Aufnahme wieder her.
     * Nach Abschluss der Aufnahme wird [slotIndex] zu [LoopUiState.recordedCustomSlots] hinzugefügt,
     * [recordingSlotIndex] auf null zurückgesetzt und das entsprechende Instrument (7 + slotIndex) ausgewählt.
     *
     * @param slotIndex Slot-Index (0..3).
     */
    fun startRecordingCustomSlot(slotIndex: Int) {
        if (slotIndex !in 0..3) return
        // Nach dem Berechtigungsdialog wartet die Wiedergabe evtl. noch auf startAudio()
        wasPlayingBeforeRecord = _uiState.value.isPlaying || resumeOnStart
        resumeOnStart = false
        setIsPlaying(false)
        _uiState.update { it.copy(recordingSlotIndex = slotIndex) }
        audioEngine.recordCustomSample(slotIndex) {
            _uiState.update { state ->
                state.copy(
                    recordedCustomSlots = audioEngine.recordedSlots(),
                    recordingSlotIndex = null
                )
            }
            selectInstrument(7 + slotIndex)
            resumeAfterRecording()
        }
    }

    /**
     * Stoppt eine laufende Custom-Sample-Aufnahme vorzeitig.
     */
    fun stopRecordingEarly() {
        audioEngine.stopRecordingEarly()
        _uiState.update { it.copy(recordingSlotIndex = null) }
        resumeAfterRecording()
    }

    // =========================================================================
    // Undo Stack Management
    // =========================================================================

    /**
     * Speichert den aktuellen Zustand der [LoopNode]-Liste in den Undo-Stack (max. 20 Schritte).
     * Während einer Geste übernimmt das [endGesture], damit eine Geste genau ein Undo-Schritt ist.
     */
    fun saveUndoSnapshot() {
        if (gestureStart == null) pushUndo(snapshot())
    }

    private fun snapshot() = _uiState.value.let { Snapshot(it.nodes, it.bars, it.currentLoopName) }

    private fun pushUndo(snapshot: Snapshot) {
        if (undoStack.size >= MAX_UNDO_STEPS) {
            undoStack.removeFirst()
        }
        undoStack.addLast(snapshot)
        _uiState.update { it.copy(canUndo = true) }
    }

    /** Beginn einer Touch-Geste auf dem Spielfeld. */
    fun beginGesture() {
        gestureStart = snapshot()
    }

    /** Ende einer Touch-Geste: legt nur dann einen Undo-Schritt an, wenn sich Töne geändert haben. */
    fun endGesture() {
        val before = gestureStart ?: return
        gestureStart = null
        fun List<LoopNode>.content() = map { it.copy(lastTriggeredTime = 0L) }
        if (before.nodes.content() != _uiState.value.nodes.content()) pushUndo(before)
    }

    /**
     * Stellt den vorherigen Zustand der [LoopNode]-Liste aus dem Undo-Stack wieder her.
     */
    fun undo() {
        gestureStart = null
        if (undoStack.isNotEmpty()) {
            val previous = undoStack.removeLast()
            previous.replaced?.let { loop ->
                applyLoop(loop, previous.loopName)
                applyPatches(loop.patches)
            }
            _uiState.update { state ->
                state.copy(
                    nodes = previous.nodes,
                    bars = previous.bars,
                    viewBar = state.viewBar.coerceAtMost(previous.bars - 1),
                    playBar = state.playBar.coerceAtMost(previous.bars - 1),
                    currentLoopName = previous.loopName,
                    canUndo = undoStack.isNotEmpty()
                )
            }
        }
    }

    // =========================================================================
    // Stimmungs-Welten (Scale Modes)
    // =========================================================================

    /**
     * Schaltet [LoopUiState.scaleMode] rotierend zwischen 0, 1 und 2 um und aktualisiert [AudioEngine.currentScaleMode].
     */
    fun cycleScaleMode() {
        val nextMode = (_uiState.value.scaleMode + 1) % 3
        audioEngine.currentScaleMode = nextMode
        _uiState.update { it.copy(scaleMode = nextMode) }
    }

    /**
     * Setzt den [LoopUiState.scaleMode] direkt (0..2) und aktualisiert [AudioEngine.currentScaleMode].
     */
    fun setScaleMode(mode: Int) {
        val validMode = mode.coerceIn(0, 2)
        audioEngine.currentScaleMode = validMode
        _uiState.update { it.copy(scaleMode = validMode) }
    }

    // =========================================================================
    // Loop-Länge & Swing
    // =========================================================================

    /**
     * Ändert die Loop-Länge. Beim Verlängern wird der bisherige Loop in die neuen Takte kopiert,
     * beim Verkürzen entfallen die hinteren Takte (per Undo wiederherstellbar).
     */
    fun setBars(bars: Int) {
        if (bars !in BAR_OPTIONS || bars == _uiState.value.bars) return
        saveUndoSnapshot()
        _uiState.update { state ->
            val nodes = (0 until bars).flatMap { bar ->
                val source = state.nodes.filter { it.bar == bar % state.bars }
                if (bar < state.bars) source
                else source.map { it.copy(id = UUID.randomUUID().toString(), bar = bar, lastTriggeredTime = 0L) }
            }
            state.copy(
                nodes = nodes,
                bars = bars,
                viewBar = state.viewBar.coerceAtMost(bars - 1),
                playBar = state.playBar.coerceAtMost(bars - 1)
            )
        }
    }

    /** Wählt den angezeigten und bearbeiteten Takt. */
    fun setViewBar(bar: Int) {
        _uiState.update { it.copy(viewBar = bar.coerceIn(0, it.bars - 1)) }
    }

    fun setSwing(swing: Int) {
        _uiState.update { it.copy(swing = swing.coerceIn(0, 2)) }
    }

    // =========================================================================
    // Spur-Mute & Kick-Puls
    // =========================================================================

    /**
     * Schaltet die Stummschaltung für einen Instrumenten-Typ um.
     * Stummgeschaltete Instrumente werden bei der Wiedergabe übersprungen.
     *
     * @param instrumentType Instrument-Index.
     */
    fun toggleMute(instrumentType: Int) {
        _uiState.update { state ->
            val currentMuted = state.mutedInstruments
            val updatedMuted = if (currentMuted.contains(instrumentType)) {
                currentMuted - instrumentType
            } else {
                currentMuted + instrumentType
            }
            state.copy(mutedInstruments = updatedMuted)
        }
    }

    /** Schaltet Solo für eine Spur um. */
    fun toggleSolo(instrumentType: Int) {
        _uiState.update { state ->
            val solo = state.soloInstruments
            state.copy(soloInstruments = if (instrumentType in solo) solo - instrumentType else solo + instrumentType)
        }
    }

    /** Setzt die Lautstärke einer Spur (0..[MAX_VOLUME]), gerundet auf 5 %. */
    fun setTrackVolume(instrumentType: Int, volume: Float) {
        if (instrumentType !in audioEngine.volumes.indices) return
        val rounded = round(volume.coerceIn(0f, MAX_VOLUME) * 20f) / 20f
        audioEngine.volumes[instrumentType] = rounded
        _uiState.update { state ->
            val others = state.trackVolumes - instrumentType
            state.copy(trackVolumes = if (rounded == 1f) others else others + (instrumentType to rounded))
        }
    }

    // =========================================================================
    // Grid & Quantization Helpers
    // =========================================================================

    /**
     * Rastet einen rohen X-Wert (0f..1f) auf das nächstgelegene 16tel-Raster ein, wenn [LoopUiState.isQuantizeEnabled] aktiv ist.
     * Andernfalls wird der Wert unrasterisiert (0f..0.99f) zurückgegeben.
     */
    fun snapToGridX(rawX: Float): Float {
        return if (_uiState.value.isQuantizeEnabled) {
            (round(rawX * 16f) / 16f).coerceIn(0f, 0.9375f)
        } else {
            rawX.coerceIn(0f, 0.99f)
        }
    }

    /**
     * Rastet einen rohen Y-Wert auf die nächstgelegene Tonstufe aus [scaleYLevels] ein.
     */
    fun snapToScaleY(rawY: Float): Float {
        return scaleYLevels.minByOrNull { abs(it - rawY) } ?: rawY
    }

    /**
     * Toggelt das 16-Step-Taktraster für die X-Achse.
     */
    fun toggleQuantize() {
        _uiState.update { state ->
            state.copy(isQuantizeEnabled = !state.isQuantizeEnabled)
        }
    }

    /**
     * Wählt das aktive Instrument für neu erstellte Punkte aus und synchronisiert das [activePatch].
     *
     * @param type Instrument-Index (0 = Kick, 1 = Snare, 2 = Bass, 3 = Synth, ... 7..10 = Custom Slots 0..3).
     */
    fun selectInstrument(type: Int) {
        val active = if (type in audioEngine.patches.indices) audioEngine.patches[type] else SynthPatch()
        _uiState.update { state ->
            state.copy(
                selectedInstrument = type,
                activePatch = active
            )
        }
    }

    // =========================================================================
    // Playback & Smooth Playhead Loop
    // =========================================================================

    /**
     * Toggles playback between playing and paused.
     */
    fun togglePlay() {
        setIsPlaying(!_uiState.value.isPlaying)
    }

    /**
     * Starts or stops loop playback.
     *
     * @param playing true to start playback timer, false to pause.
     */
    fun setIsPlaying(playing: Boolean) {
        if (_uiState.value.isPlaying == playing) return
        if (playing) {
            if (audioFocus?.request() == false) return
            resumeOnFocusGain = false
            _uiState.update { it.copy(isPlaying = true) }
            startPlayheadDisplay()
        } else {
            stopPlayback()
            audioFocus?.abandon()
        }
    }

    /** Hält den Loop an, behält aber den Audio-Fokus. */
    private fun stopPlayback() {
        _uiState.update { it.copy(isPlaying = false) }
    }

    /**
     * Updates the BPM tempo, keeping it within valid range (60..160).
     */
    fun setBpm(bpm: Int) {
        val newBpm = bpm.coerceIn(MIN_BPM, MAX_BPM)
        if (_uiState.value.bpm == newBpm) return
        _uiState.update { it.copy(bpm = newBpm) }
    }

    /** Audio-Thread: startet die Töne des nächsten Blocks samplegenau und merkt sie für die Anzeige vor. */
    private fun renderSequencer(startFrame: Long, frames: Int) {
        val state = _uiState.value
        if (!state.isPlaying) return
        sequencer.advance(state, frames) { node, offset ->
            audioEngine.trigger(node, offset)
            noteMarks.add(NoteMark(startFrame + offset, node.id, node.instrumentType == 0))
        }
        audioEngine.masterTapePitchFactor = sequencer.tapeFactor
        playheadMarks.add(PlayheadMark(startFrame + frames, sequencer.bar, sequencer.x))
    }

    /**
     * Führt Playhead und Ton-Animationen dem hörbaren Klang nach. Läuft nach dem Pausieren weiter,
     * bis die bereits gepufferten Töne verklungen sind.
     */
    private fun startPlayheadDisplay() {
        playheadJob?.cancel()
        playheadJob = viewModelScope.launch(Dispatchers.Default) {
            while (isActive && (_uiState.value.isPlaying || playheadMarks.isNotEmpty())) {
                val heard = audioEngine.playedFrames()

                var position: PlayheadMark? = null
                while (true) {
                    val mark = playheadMarks.peek()?.takeIf { it.frame <= heard } ?: break
                    playheadMarks.poll()
                    position = mark
                }
                val triggeredIds = mutableSetOf<String>()
                var triggeredKick = false
                while (true) {
                    val mark = noteMarks.peek()?.takeIf { it.frame <= heard } ?: break
                    noteMarks.poll()
                    triggeredIds += mark.nodeId
                    triggeredKick = triggeredKick || mark.isKick
                }

                if (triggeredIds.isNotEmpty()) triggerBeatPulse()
                if (position != null || triggeredIds.isNotEmpty()) {
                    val nowMs = System.currentTimeMillis()
                    _uiState.update { state ->
                        state.copy(
                            playheadX = position?.x ?: state.playheadX,
                            playBar = (position?.bar ?: state.playBar).coerceAtMost(state.bars - 1),
                            nodes = if (triggeredIds.isEmpty()) {
                                state.nodes
                            } else {
                                state.nodes.map {
                                    if (it.id in triggeredIds) it.copy(lastTriggeredTime = nowMs) else it
                                }
                            },
                            kickPulseTimestamp = if (triggeredKick) nowMs else state.kickPulseTimestamp
                        )
                    }
                }

                delay(8L)
            }
        }
    }

    /**
     * Triggers a fast pulse animation spike (1.0f -> 0.0f) on sound triggers.
     */
    private fun triggerBeatPulse() {
        pulseJob?.cancel()
        pulseJob = viewModelScope.launch(Dispatchers.Default) {
            val totalSteps = 8
            val pulseDurationMs = 100L
            val stepDelayMs = pulseDurationMs / totalSteps

            for (i in totalSteps downTo 0) {
                _pulseTrigger.value = i / totalSteps.toFloat()
                delay(stepDelayMs)
            }
            _pulseTrigger.value = 0f
        }
    }

    // =========================================================================
    // LoopNode Manipulation Methods
    // =========================================================================

    /**
     * Adds a new LoopNode to the 2D sequencer.
     * Speichert vorher einen Undo-Snapshot.
     * Snaps [x] to 16th grid via [snapToGridX] and [y] to the nearest harmonic level in [scaleYLevels].
     * If a node for [instrumentType] already exists on [snappedX], moves that existing node to [snappedY]
     * instead of adding a duplicate.
     *
     * @param x Horizontal position [0f..1f].
     * @param y Vertical position [0.1f..0.9f] (0.1f = high, 0.9f = low).
     * @param instrumentType Instrument category index.
     * @param intensity Dynamic volume/intensity multiplier [0.2f..1.0f].
     * @return The created or updated [LoopNode].
     */
    fun addNode(
        x: Float,
        y: Float,
        instrumentType: Int = 0,
        intensity: Float = 0.8f
    ): LoopNode {
        saveUndoSnapshot()

        val snappedX = snapToGridX(x)
        val targetY = if (instrumentType in 7..10) y.coerceIn(MIN_Y, MAX_Y) else snapToScaleY(y.coerceIn(MIN_Y, MAX_Y))

        val bar = _uiState.value.viewBar
        val existingNode = _uiState.value.nodes.find { node ->
            node.bar == bar && node.instrumentType == instrumentType && abs(node.x - snappedX) < 0.001f
        }

        return if (existingNode != null) {
            val updatedNode = existingNode.copy(
                y = targetY,
                intensity = intensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY)
            )
            _uiState.update { state ->
                state.copy(
                    nodes = state.nodes.map { if (it.id == existingNode.id) updatedNode else it }
                )
            }
            updatedNode
        } else {
            val node = LoopNode(
                x = snappedX,
                y = targetY,
                instrumentType = instrumentType,
                intensity = intensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY),
                bar = bar
            )
            _uiState.update { state ->
                state.copy(nodes = state.nodes + node)
            }
            node
        }
    }

    /**
     * Wird beim Wischen über freie Fläche aufgerufen. Berechnet snappedX und snappedY.
     * Wenn auf snappedX für selectedInstrument noch KEIN Punkt liegt, wird er hinzugefügt;
     * liegt dort schon einer, wird er auf snappedY verschoben.
     *
     * @param rawX Rohe X-Position [0f..1f].
     * @param rawY Rohe Y-Position [0.1f..0.9f].
     * @return Das erstellte oder aktualisierte [LoopNode].
     */
    fun paintNodeAt(rawX: Float, rawY: Float): LoopNode {
        saveUndoSnapshot()

        val instrumentType = _uiState.value.selectedInstrument
        val snappedX = snapToGridX(rawX)
        val targetY = if (instrumentType in 7..10) {
            rawY.coerceIn(MIN_Y, MAX_Y)
        } else {
            snapToScaleY(rawY.coerceIn(MIN_Y, MAX_Y))
        }

        val bar = _uiState.value.viewBar
        val existingNode = _uiState.value.nodes.find { node ->
            node.bar == bar && node.instrumentType == instrumentType && abs(node.x - snappedX) < 0.001f
        }

        val isMuted = _uiState.value.mutedInstruments.contains(instrumentType)
        val shouldPlayPreview = !isMuted && (existingNode == null || existingNode.y != targetY)
        if (shouldPlayPreview) {
            audioEngine.triggerSound(
                instrumentType = instrumentType,
                normalizedPitch = (1f - targetY).coerceIn(0f, 1f),
                intensity = 0.8f
            )
        }

        return if (existingNode != null) {
            val updatedNode = existingNode.copy(
                y = targetY
            )
            _uiState.update { state ->
                state.copy(
                    nodes = state.nodes.map { if (it.id == existingNode.id) updatedNode else it }
                )
            }
            updatedNode
        } else {
            val node = LoopNode(
                x = snappedX,
                y = targetY,
                instrumentType = instrumentType,
                intensity = 0.8f,
                bar = bar
            )
            _uiState.update { state ->
                state.copy(nodes = state.nodes + node)
            }
            node
        }
    }

    /** Schaltet die Lautstärke eines Tons weiter (mittel → laut → leise) und spielt ihn zur Kontrolle an. */
    fun cycleIntensity(id: String) {
        val node = _uiState.value.nodes.find { it.id == id } ?: return
        val next = INTENSITY_LEVELS.firstOrNull { it > node.intensity + 0.01f } ?: INTENSITY_LEVELS.first()
        saveUndoSnapshot()
        _uiState.update { state ->
            state.copy(nodes = state.nodes.map { if (it.id == id) it.copy(intensity = next) else it })
        }
        if (node.instrumentType !in _uiState.value.mutedInstruments) {
            audioEngine.triggerSound(node.instrumentType, (1f - node.y).coerceIn(0f, 1f), next)
        }
    }

    /**
     * Moves an existing LoopNode to a new 2D position (x, y).
     * Updates exclusively the element matching [id] via `.map { if (it.id == id) ... else it }`.
     * Snaps [newX] via [snapToGridX] and [newY] to [scaleYLevels].
     * If [snappedX] collides with another node of the same instrument, retains the node's previous valid x.
     * Triggers a live preview sound ONLY if snappedY changes and instrument is unmuted.
     *
     * @param id Unique ID of the target LoopNode.
     * @param newX New horizontal position [0f..1f].
     * @param newY New vertical position [0.1f..0.9f].
     */
    fun moveNode(id: String, newX: Float, newY: Float) {
        saveUndoSnapshot()

        val snappedX = snapToGridX(newX)

        val currentState = _uiState.value
        val targetNode = currentState.nodes.find { it.id == id } ?: return
        val targetY = if (targetNode.instrumentType in 7..10) newY.coerceIn(MIN_Y, MAX_Y) else snapToScaleY(newY.coerceIn(MIN_Y, MAX_Y))

        val hasCollision = currentState.nodes.any { node ->
            node.id != id &&
            node.bar == targetNode.bar &&
            node.instrumentType == targetNode.instrumentType &&
            abs(node.x - snappedX) < 0.001f
        }

        val finalX = if (hasCollision) targetNode.x else snappedX

        val oldY = targetNode.y
        if (oldY != targetY) {
            if (!currentState.mutedInstruments.contains(targetNode.instrumentType)) {
                audioEngine.triggerSound(
                    instrumentType = targetNode.instrumentType,
                    normalizedPitch = (1f - targetY).coerceIn(0f, 1f),
                    intensity = targetNode.intensity
                )
            }
        }

        _uiState.update { state ->
            val updatedNodes = state.nodes.map { node ->
                if (node.id == id) {
                    node.copy(x = finalX, y = targetY)
                } else {
                    node
                }
            }
            state.copy(nodes = updatedNodes)
        }
    }

    /**
     * Removes a LoopNode by its unique ID.
     * Speichert vorher einen Undo-Snapshot.
     *
     * @param id Unique ID of the LoopNode to remove.
     */
    fun removeNode(id: String) {
        saveUndoSnapshot()
        _uiState.update { state ->
            state.copy(nodes = state.nodes.filter { it.id != id })
        }
    }

    /**
     * Erzeugt ein rhythmisches/melodisches Standard-Muster für das angegebene Instrument [instrumentType].
     * Speichert vorher einen Undo-Snapshot.
     * Die Y-Positionen (Tonhöhen) werden je nach Instrumenten-Typ an sinnvolle Frequenzbereiche
     * und Melodie-/Rhythmusverläufe angepasst. Für Custom-Mikrofon-Spuren (7..10) wird ein 4er-Rhythmus
     * auf mittlerer Tonhöhe (y = 0.5f) erzeugt.
     *
     * @param instrumentType Target instrument index (0..10).
     * @param count Number of nodes to generate.
     */
    fun generatePresetPattern(instrumentType: Int, count: Int = 4) {
        saveUndoSnapshot()

        val bar = _uiState.value.viewBar
        if (count <= 0) {
            _uiState.update { state ->
                state.copy(nodes = state.nodes.filter { it.instrumentType != instrumentType || it.bar != bar })
            }
            return
        }
        val validCount = count.coerceIn(1, 16)

        val newNodes = List(validCount) { i ->
            val stepX = snapToGridX(
                if (instrumentType == 1 && validCount == 2) {
                    (i + 0.5f) / validCount
                } else {
                    i.toFloat() / validCount
                }
            )

            val melodicY = if (instrumentType in 7..10) {
                0.5f
            } else {
                val type = abs(instrumentType) % 7
                when (type) {
                    0 -> { // Kick: tiefe Y-Positionen (0.70f..0.86f)
                        if (i % 2 == 0) 0.86f else 0.78f
                    }
                    1 -> { // Snare: tiefe Y-Positionen (0.70f..0.86f)
                        if (i % 2 == 0) 0.78f else 0.70f
                    }
                    2 -> { // Hi-Hat: gleichmäßige Patterns im oberen Bereich (0.14f..0.30f)
                        when (i % 4) {
                            0 -> 0.14f
                            2 -> 0.22f
                            else -> 0.30f
                        }
                    }
                    3 -> { // Bass: tiefe, groovige Basslinie (0.62f..0.86f)
                        val bassSteps = listOf(0.86f, 0.78f, 0.70f, 0.62f, 0.78f, 0.86f, 0.70f, 0.78f)
                        bassSteps[i % bassSteps.size]
                    }
                    4 -> { // Pluck: harmonische, aufsteigende Melodie im mittleren bis oberen Bereich (0.14f..0.54f)
                        val arpeggioSteps = listOf(0.54f, 0.46f, 0.38f, 0.30f, 0.22f, 0.14f, 0.30f, 0.46f)
                        arpeggioSteps[i % arpeggioSteps.size]
                    }
                    5 -> { // Marimba: wellenförmige Melodie im mittleren bis oberen Bereich (0.14f..0.54f)
                        val wave = 0.34f + 0.18f * sin(2.0 * PI * i / validCount).toFloat()
                        wave.coerceIn(0.14f, 0.54f)
                    }
                    6 -> { // Space-Pad: harmonische Wellenmelodie im mittleren bis oberen Bereich (0.14f..0.54f)
                        val wave = 0.34f + 0.20f * sin(2.0 * PI * i / validCount + PI / 3.0).toFloat()
                        wave.coerceIn(0.14f, 0.54f)
                    }
                    else -> 0.46f
                }
            }

            LoopNode(
                x = stepX,
                y = if (instrumentType in 7..10) 0.5f else snapToScaleY(melodicY),
                instrumentType = instrumentType,
                intensity = 0.8f,
                bar = bar
            )
        }

        _uiState.update { state ->
            val remainingNodes = state.nodes.filter { it.instrumentType != instrumentType || it.bar != bar }
            state.copy(nodes = remainingNodes + newNodes)
        }
    }

    /**
     * Ersetzt den Loop durch einen neuen Groove in der gewählten Skala und Länge (siehe [Groove]).
     */
    fun generateRandomGroove() {
        saveUndoSnapshot()
        _uiState.update { state ->
            state.copy(
                nodes = Groove.generate(state.scaleMode, state.bars),
                mutedInstruments = emptySet(),
                soloInstruments = emptySet(),
                currentLoopName = null
            )
        }
    }

    /**
     * Clears all nodes for a specific instrument line in the visible bar.
     * Speichert vorher einen Undo-Snapshot.
     */
    fun clearInstrument(instrumentType: Int) {
        saveUndoSnapshot()
        _uiState.update { state ->
            state.copy(nodes = state.nodes.filter { it.instrumentType != instrumentType || it.bar != state.viewBar })
        }
    }

    /**
     * Clears all active LoopNodes.
     * Speichert vorher einen Undo-Snapshot.
     */
    fun clearAll() {
        saveUndoSnapshot()
        _uiState.update { it.copy(nodes = emptyList(), currentLoopName = null) }
    }

    // =========================================================================
    // Backward Compatibility Helpers (Orb <-> Node Mapping)
    // =========================================================================

    fun addOrb(angle: Float, radius: Float, size: Float, instrumentType: Int): LoopNode {
        return addNode(x = angle / 360f, y = radius, instrumentType = instrumentType, intensity = size)
    }

    fun paintOrbAt(angle: Float, radius: Float): LoopNode {
        return paintNodeAt(rawX = angle / 360f, rawY = radius)
    }

    fun moveOrb(id: String, angle: Float, radius: Float) {
        moveNode(id, newX = angle / 360f, newY = radius)
    }

    fun removeOrb(id: String) {
        removeNode(id)
    }

    fun updateOrbArc(id: String, angle: Float, radius: Float, sweep: Float) {
        moveNode(id, newX = angle / 360f, newY = radius)
    }

    fun mutateOrbs() {
        saveUndoSnapshot()
        _uiState.update { state ->
            val mutated = state.nodes.map { node ->
                val deltaX = (kotlin.random.Random.nextFloat() - 0.5f) * 0.15f
                val deltaY = (kotlin.random.Random.nextFloat() - 0.5f) * 0.15f
                val newY = (node.y + deltaY).coerceIn(MIN_Y, MAX_Y)
                node.copy(
                    x = (node.x + deltaX).coerceIn(MIN_X, MAX_X),
                    y = if (node.instrumentType in 7..10) newY else snapToScaleY(newY)
                )
            }
            state.copy(nodes = mutated)
        }
    }

    fun generateEuclideanRing(instrumentIndex: Int, hits: Int) {
        generatePresetPattern(instrumentIndex, hits)
    }

    override fun onCleared() {
        super.onCleared()
        playheadJob?.cancel()
        pulseJob?.cancel()
        audioFocus?.abandon()
        audioEngine.release()
    }
}
