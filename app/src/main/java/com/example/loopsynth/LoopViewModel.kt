package com.example.loopsynth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.loopsynth.audio.AudioEngine
import com.example.loopsynth.audio.AudioFocus
import com.example.loopsynth.audio.ExportLength
import com.example.loopsynth.audio.LoopExport
import com.example.loopsynth.audio.MicRecorder
import com.example.loopsynth.audio.Playback
import com.example.loopsynth.audio.SampleStore
import com.example.loopsynth.data.Document
import com.example.loopsynth.data.LibraryLoop
import com.example.loopsynth.data.LoopRepository
import com.example.loopsynth.data.Preset
import com.example.loopsynth.data.freeLoopName
import com.example.loopsynth.music.Groove
import com.example.loopsynth.music.LiveEffect
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Style
import com.example.loopsynth.music.Swing
import com.example.loopsynth.music.Track
import com.example.loopsynth.music.cycleIntensity
import com.example.loopsynth.music.move
import com.example.loopsynth.music.paint
import com.example.loopsynth.music.remove
import com.example.loopsynth.music.withBars
import com.example.loopsynth.music.withLength
import com.example.loopsynth.music.withScale
import com.example.loopsynth.music.withTrack
import com.example.loopsynth.music.withoutTrack
import java.io.IOException
import java.io.OutputStream
import kotlin.math.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Verbindet Oberfläche, Audio und Speicher. Alle Funktionen gehören in den Main-Thread. */
class LoopViewModel(
    private val repository: LoopRepository,
    private val samples: SampleStore = SampleStore(),
    private val engine: AudioEngine = AudioEngine(samples),
    private val recorder: MicRecorder = MicRecorder(),
    private val audioFocus: AudioFocus? = null
) : ViewModel() {
    private val history = UndoHistory()
    private val _uiState: MutableStateFlow<LoopUiState>
    val uiState: StateFlow<LoopUiState>
    val display = PlaybackDisplay(engine)

    private val state get() = _uiState.value
    private var autosave: Job? = null

    /** Töne, die der Finger gerade malt. */
    private var stroke = emptySet<Long>()

    private var isAudioActive = false
    private var resumeOnStart = false
    private var resumeOnFocusGain = false
    private var resumeAfterRecording = false

    /** Ob es noch keinen gespeicherten Loop gab. */
    val isFirstStart: Boolean

    init {
        val saved = repository.loadCurrent()
        isFirstStart = saved == null
        _uiState = MutableStateFlow(
            LoopUiState(
                document = saved ?: Document(Groove.generate(Song(bars = 2), Style.entries.random())),
                recorded = samples.recorded(),
                library = repository.loadLibrary(),
                presets = repository.loadPresets()
            )
        )
        uiState = _uiState.asStateFlow()
        audioFocus?.onLoss = ::onAudioFocusLost
        audioFocus?.onGain = ::onAudioFocusGained
        updatePlayback()
    }

    private fun update(change: (LoopUiState) -> LoopUiState) {
        _uiState.value = change(state)
        updatePlayback()
    }

    private fun updatePlayback() {
        engine.playback = Playback(state.song, state.solo, state.effect, state.isPlaying)
    }

    // region Bearbeiten

    /** Ändert den Loop und merkt den vorherigen Stand für [undo]; [mergeKey] siehe [UndoHistory.record]. */
    private fun edit(mergeKey: Any? = null, name: String? = state.document.name, change: (Song) -> Song) {
        val before = state.document
        val after = Document(change(before.song), name)
        if (after == before) return
        history.record(before, mergeKey)
        show(after)
    }

    private fun show(document: Document) {
        update {
            it.copy(
                document = document,
                canUndo = history.canUndo,
                viewBar = it.viewBar.coerceAtMost(document.song.bars - 1)
            )
        }
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MILLIS)
            repository.saveCurrent(state.document)
        }
    }

    fun undo() {
        show(history.undo() ?: return)
    }

    /** Alle Änderungen bis [endGesture] werden gemeinsam rückgängig gemacht. */
    fun beginGesture() {
        stroke = emptySet()
        history.beginGesture(state.document)
    }

    fun endGesture() {
        history.endGesture(state.document)
        update { it.copy(canUndo = history.canUndo) }
    }

    /** Setzt einen Ton der gewählten Spur in den angezeigten Takt und spielt ihn an. */
    fun paint(step: Int, degree: Int) {
        val before = state.song
        edit { it.paint(state.selected, state.viewBar, step, degree, stroke) }
        val painted = (state.song.notes - before.notes.toSet()).singleOrNull() ?: return
        stroke += painted.id
        preview(painted)
    }

    fun moveNote(id: Long, step: Int, degree: Int) {
        val before = note(id) ?: return
        edit { it.move(id, step, degree) }
        note(id)?.takeIf { it.degree != before.degree }?.let(::preview)
    }

    fun cycleIntensity(id: Long) {
        edit { it.cycleIntensity(id) }
        note(id)?.let(::preview)
    }

    fun setNoteLength(id: Long, length: Int) = edit { it.withLength(id, length) }

    fun removeNote(id: Long) = edit { it.remove(id) }

    /** Gibt einer Spur in allen Takten neue Töne, die zum übrigen Loop passen. */
    fun composeTrack(track: Track) = edit { it.withTrack(track, Groove.track(it, track)) }

    fun clearTrack(track: Track) = edit { it.withoutTrack(track, state.viewBar) }

    fun clearAll() = edit(name = null) { it.copy(notes = emptyList()) }

    /** Ersetzt den Loop durch einen neuen Groove; Skala, Grundton und Länge bleiben. */
    fun randomGroove(style: Style = state.song.style ?: Style.forBpm(state.song.bpm)) {
        edit(name = null) { Groove.generate(it, style) }
        update { it.copy(solo = emptySet()) }
    }

    fun setBpm(bpm: Int) = edit("bpm") { it.copy(bpm = bpm.coerceIn(Song.BPM)) }
    fun setScale(scale: Scale) = edit { it.withScale(scale) }
    fun setRoot(root: Int) = edit { it.copy(root = root) }
    fun setSwing(swing: Swing) = edit { it.copy(swing = swing) }
    fun setBars(bars: Int) = edit { it.withBars(bars) }

    fun toggleMute(track: Track) = edit { it.copy(muted = it.muted.toggle(track)) }

    /** Setzt die Lautstärke einer Spur, gerundet auf 5 %. */
    fun setVolume(track: Track, volume: Float) = edit("volume" to track) {
        it.withVolume(track, round(volume.coerceIn(0f, Song.MAX_VOLUME) * 20f) / 20f)
    }

    /** Ändert den Klang der gewählten Spur. */
    fun setSound(sound: Sound) = edit("sound" to state.selected) { it.withSound(state.selected, sound) }

    // endregion
    // region Auswahl und Live-Bedienung

    fun select(track: Track) = update { it.copy(selected = track) }
    fun setViewBar(bar: Int) = update { it.copy(viewBar = bar.coerceIn(0, it.song.bars - 1)) }
    fun toggleSolo(track: Track) = update { it.copy(solo = it.solo.toggle(track)) }
    fun setEffect(effect: LiveEffect?) = update { it.copy(effect = effect) }

    private fun note(id: Long) = state.song.notes.find { it.id == id }

    private fun preview(note: Note) {
        if (note.track !in state.song.muted) engine.preview(state.song, note)
    }

    /** Spielt die gewählte Spur mit einem mittleren Ton an. */
    fun previewSound() = engine.preview(state.song, Note(state.selected, bar = 0, step = 0, degree = 4))

    // endregion
    // region Bibliothek und Klänge

    /** Speichert den aktuellen Loop; ein Loop mit demselben Namen wird überschrieben. */
    fun saveLoopAs(name: String) {
        val cleanName = name.trim().ifEmpty { return }
        store(LibraryLoop(cleanName, System.currentTimeMillis(), state.song))
        show(state.document.copy(name = cleanName))
    }

    fun loadLoop(name: String) {
        val loop = state.library.find { it.name == name } ?: return
        edit(name = name) { loop.song }
        update { it.copy(solo = emptySet()) }
    }

    fun duplicateLoop(name: String) {
        val loop = state.library.find { it.name == name } ?: return
        store(loop.copy(name = freeLoopName(name, state.library), savedAt = System.currentTimeMillis()))
    }

    fun deleteLoop(name: String) {
        repository.deleteFromLibrary(name)
        update { it.copy(library = it.library.filterNot { loop -> loop.name == name }) }
        if (state.document.name == name) show(state.document.copy(name = null))
    }

    private fun store(loop: LibraryLoop) {
        repository.saveToLibrary(loop)
        update { it.copy(library = listOf(loop) + it.library.filterNot { other -> other.name == loop.name }) }
    }

    fun savePreset(name: String) {
        val cleanName = LoopRepository.presetName(name).ifEmpty { return }
        setPresets(state.presets.filterNot { it.name == cleanName } + Preset(cleanName, state.selectedSound))
    }

    fun loadPreset(preset: Preset) {
        setSound(preset.sound)
        previewSound()
    }

    fun deletePreset(name: String) = setPresets(state.presets.filterNot { it.name == name })

    private fun setPresets(presets: List<Preset>) {
        repository.savePresets(presets)
        update { it.copy(presets = presets) }
    }

    /**
     * Rendert den Loop so, wie er gerade klingt, und schreibt ihn als WAV in den Stream aus [open].
     * [onDone] meldet, ob es geklappt hat.
     */
    fun exportWav(length: ExportLength, open: () -> OutputStream, onDone: (Boolean) -> Unit) {
        if (state.isExporting) return
        val song = state.song
        val solo = state.solo
        update { it.copy(isExporting = true) }
        viewModelScope.launch {
            val succeeded = withContext(Dispatchers.Default) {
                try {
                    val pcm = LoopExport.render(song, solo, samples, length)
                    open().use { LoopExport.writeWav(pcm, it) }
                    true
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            update { it.copy(isExporting = false) }
            onDone(succeeded)
        }
    }

    // endregion
    // region Wiedergabe

    fun togglePlay() = setPlaying(!state.isPlaying)

    fun setPlaying(playing: Boolean) {
        if (state.isPlaying == playing) return
        if (playing) {
            if (audioFocus?.request() == false) return
            resumeOnFocusGain = false
        } else {
            audioFocus?.abandon()
        }
        update { it.copy(isPlaying = playing) }
    }

    /** Die App ist sichtbar: Ton einschalten und eine unterbrochene Wiedergabe fortsetzen. */
    fun startAudio() {
        engine.start()
        isAudioActive = true
        if (resumeOnStart) {
            resumeOnStart = false
            setPlaying(true)
        }
    }

    /** Hält Ton und Loop an; [startAudio] setzt eine laufende Wiedergabe fort. */
    fun pauseAudio() {
        isAudioActive = false
        if (state.isPlaying) {
            resumeOnStart = true
            setPlaying(false)
        }
        engine.release()
        autosave?.cancel()
        repository.saveCurrent(state.document)
    }

    private fun onAudioFocusLost(temporary: Boolean) {
        val wasPlaying = state.isPlaying
        if (wasPlaying) update { it.copy(isPlaying = false) } // Den Fokus behalten, um das Ende zu erfahren
        resumeOnFocusGain = temporary && (wasPlaying || resumeOnFocusGain)
    }

    private fun onAudioFocusGained() {
        if (!resumeOnFocusGain) return
        resumeOnFocusGain = false
        if (isAudioActive) {
            setPlaying(true)
        } else {
            resumeOnStart = true
            audioFocus?.abandon()
        }
    }

    // endregion
    // region Mikrofon

    /** Nimmt einen Klang für [track] auf; ein laufender Loop pausiert so lange. */
    fun record(track: Track) {
        if (state.recording != null) return
        // Nach dem Berechtigungsdialog wartet die Wiedergabe evtl. noch auf startAudio()
        resumeAfterRecording = state.isPlaying || resumeOnStart
        resumeOnStart = false
        setPlaying(false)
        update { it.copy(recording = track) }
        viewModelScope.launch {
            val sample = recorder.record()
            if (sample != null) withContext(Dispatchers.IO) { samples[track] = sample }
            val recorded = samples.recorded()
            // Blieb der Slot leer, wären dort gemalte Töne stumm
            update { it.copy(recording = null, recorded = recorded, selected = if (track in recorded) track else it.selected) }
            if (resumeAfterRecording) {
                resumeAfterRecording = false
                if (isAudioActive) setPlaying(true) else resumeOnStart = true
            }
        }
    }

    fun stopRecording() = recorder.stop()

    // endregion

    override fun onCleared() {
        recorder.stop()
        audioFocus?.abandon()
        engine.release()
    }

    private companion object {
        const val AUTOSAVE_DELAY_MILLIS = 500L
    }
}

private fun <T> Set<T>.toggle(element: T): Set<T> = if (element in this) this - element else this + element
