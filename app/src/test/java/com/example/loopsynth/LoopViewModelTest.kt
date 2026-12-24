package com.example.loopsynth

import com.example.loopsynth.data.Document
import com.example.loopsynth.data.LoopRepository
import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Swing
import com.example.loopsynth.music.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoopViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val LoopViewModel.state get() = uiState.value
    private val LoopViewModel.song get() = uiState.value.song

    @Test
    fun paintedLineIsOneUndoStep() {
        val vm = viewModel()
        vm.clearAll()
        vm.beginGesture()
        for (step in 0..5) vm.paint(step, degree = 5)
        vm.endGesture()
        assertEquals(6, vm.song.notes.size)
        vm.undo()
        assertEquals(0, vm.song.notes.size)
    }

    @Test
    fun gestureWithoutChangeAddsNoUndoStep() {
        val vm = viewModel()
        vm.beginGesture()
        vm.endGesture()
        assertFalse(vm.state.canUndo)
    }

    @Test
    fun tappingCyclesLoudness() {
        val vm = viewModel()
        vm.clearAll()
        vm.paint(0, 5)
        val id = vm.song.notes.single().id
        val seen = List(3) { vm.cycleIntensity(id); vm.song.notes.single().intensity }
        assertEquals(listOf(1f, 0.5f, 0.8f), seen)
    }

    @Test
    fun extendingCopiesTheLoopAndUndoRestoresLength() {
        val vm = viewModel()
        vm.setBars(1)
        val before = vm.song
        vm.setBars(2)
        assertEquals(before.notes.size * 2, vm.song.notes.size)
        assertEquals(vm.song.notes.size, vm.song.notes.map { it.id }.toSet().size)
        vm.undo()
        assertEquals(before, vm.song)
    }

    @Test
    fun editsOnlyAffectTheVisibleBar() {
        val vm = viewModel()
        vm.clearAll()
        vm.setBars(2)
        vm.paint(0, 5)
        vm.setViewBar(1)
        vm.paint(0, 5)
        assertEquals(listOf(0, 1), vm.song.notes.map { it.bar })
        vm.clearTrack(Track.KICK)
        assertEquals(0, vm.song.notes.single().bar)
    }

    @Test
    fun everySettingCanBeUndone() {
        // Fester Ausgangszustand: Der zufällige erste Groove hätte manche Einstellung vielleicht schon
        val store = MemoryStore()
        LoopRepository(store).saveCurrent(Document(Song()))
        val vm = viewModel(store)
        val changes = listOf<(LoopViewModel) -> Unit>(
            { it.setBpm(95) },
            { it.setScale(Scale.JAPANESE) },
            { it.setRoot(5) },
            { it.setSwing(Swing.STRONG) },
            { it.toggleMute(Track.SNARE) },
            { it.setVolume(Track.BASS, 0.4f) },
            { it.setSound(Sound(reverb = 0.5f)) },
            { it.composeTrack(Track.PAD) },
            { it.randomGroove() }
        )
        val history = mutableListOf(vm.state.document)
        for (change in changes) {
            change(vm)
            assertTrue(vm.state.document != history.last())
            history += vm.state.document
        }
        for (expected in history.dropLast(1).asReversed()) {
            vm.undo()
            assertEquals(expected, vm.state.document)
        }
        assertFalse(vm.state.canUndo)
    }

    @Test
    fun draggingASliderIsOneUndoStep() {
        val vm = viewModel()
        val before = vm.song.bpm
        for (bpm in 60..140) vm.setBpm(bpm)
        vm.setVolume(Track.KICK, 0.5f)
        vm.setVolume(Track.KICK, 0.3f)
        vm.undo()
        assertEquals(1f, vm.song.volume(Track.KICK))
        assertEquals(140, vm.song.bpm)
        vm.undo()
        assertEquals(before, vm.song.bpm)
        assertFalse(vm.state.canUndo)
    }

    @Test
    fun pausesBetweenChangesSeparateUndoSteps() {
        var time = 0L
        val history = UndoHistory { time }
        val documents = List(3) { Document(Song(bpm = 100 + it)) }
        history.record(documents[0], "bpm")
        time += 500
        history.record(documents[1], "bpm")
        time += 5000
        history.record(documents[2], "bpm")
        assertEquals(documents[2], history.undo())
        assertEquals(documents[0], history.undo())
        assertNull(history.undo())
    }

    @Test
    fun changesAreSavedWithoutLeavingTheApp() {
        val store = MemoryStore()
        val vm = viewModel(store)
        vm.setBpm(150)
        assertNull(LoopRepository(store).loadCurrent())
        main.dispatcher.scheduler.advanceUntilIdle()
        assertEquals(150, LoopRepository(store).loadCurrent()!!.song.bpm)

        assertTrue(vm.isFirstStart)
        val restarted = viewModel(store)
        assertFalse(restarted.isFirstStart)
        assertEquals(150, restarted.song.bpm)
    }

    @Test
    fun loadingReplacesEverythingAndUndoBringsItBack() {
        val vm = viewModel()
        vm.setBars(1)
        vm.setBpm(80)
        vm.setVolume(Track.BASS, 0.5f)
        vm.setSound(Sound(drive = 0.7f))
        vm.saveLoopAs(" Strophe ")
        val saved = vm.state.document
        assertEquals("Strophe", saved.name)

        vm.randomGroove()
        assertNull("a new groove must not overwrite the saved loop", vm.state.document.name)
        vm.setBars(4)
        vm.setViewBar(3)
        vm.setBpm(139)
        vm.toggleSolo(Track.SNARE)
        val changed = vm.state.document

        vm.loadLoop("Strophe")
        assertEquals(saved, vm.state.document)
        assertEquals(0, vm.state.viewBar)
        assertEquals(0.7f, vm.state.selectedSound.drive)
        assertTrue(vm.state.solo.isEmpty())
        vm.undo()
        assertEquals(changed, vm.state.document)
    }

    @Test
    fun savingDuplicatingAndDeleting() {
        val vm = viewModel()
        vm.saveLoopAs("A")
        vm.saveLoopAs("A")
        vm.saveLoopAs("  ")
        assertEquals(listOf("A"), vm.state.library.map { it.name })
        vm.duplicateLoop("A")
        vm.duplicateLoop("A 2")
        assertEquals(listOf("A 3", "A 2", "A"), vm.state.library.map { it.name })
        assertEquals("A", vm.state.document.name)
        vm.deleteLoop("A")
        assertEquals(listOf("A 3", "A 2"), vm.state.library.map { it.name })
        assertNull(vm.state.document.name)
    }

    @Test
    fun soloAndVolume() {
        val vm = viewModel()
        vm.toggleSolo(Track.SYNTH)
        vm.toggleMute(Track.MARIMBA)
        assertTrue(vm.state.isAudible(Track.SYNTH))
        assertFalse(vm.state.isAudible(Track.KICK))
        vm.toggleSolo(Track.SYNTH)
        assertEquals(listOf(Track.MARIMBA), Track.entries.filterNot(vm.state::isAudible))

        vm.setVolume(Track.SYNTH, 0.52f)
        assertEquals(0.5f, vm.song.volume(Track.SYNTH))
        vm.setVolume(Track.SYNTH, 9f)
        assertEquals(Song.MAX_VOLUME, vm.song.volume(Track.SYNTH))
        vm.setVolume(Track.SYNTH, 1.01f)
        assertTrue(vm.song.volumes.isEmpty())
    }

    @Test
    fun presetsAreStoredByName() {
        val store = MemoryStore()
        val vm = viewModel(store)
        vm.setSound(Sound(chorus = 0.3f))
        vm.savePreset(" Mega;Bass ")
        vm.setSound(Sound())
        vm.loadPreset(viewModel(store).state.presets.single())
        assertEquals(0.3f, vm.state.selectedSound.chorus)
        vm.deletePreset("Mega_Bass")
        assertTrue(viewModel(store).state.presets.isEmpty())
    }

    @Test
    fun tonalTracksPlayChords() {
        val vm = viewModel()
        vm.clearAll()
        vm.select(Track.PAD)
        for (degree in listOf(2, 4, 6)) { // Dreimal antippen
            vm.beginGesture()
            vm.paint(0, degree)
            vm.endGesture()
        }
        vm.beginGesture() // Eine Wischbewegung nach oben bleibt ein Ton
        for (degree in 0..3) vm.paint(8, degree)
        vm.endGesture()
        assertEquals(listOf(0 to 2, 0 to 4, 0 to 6, 8 to 3), vm.song.notes.map(Note::position))

        vm.select(Track.BASS)
        for (degree in listOf(2, 4)) {
            vm.beginGesture()
            vm.paint(0, degree)
            vm.endGesture()
        }
        assertEquals(4, vm.song.notes.single { it.track == Track.BASS }.degree)
    }

    @Test
    fun noteLengthCanBeChangedAndUndone() {
        val vm = viewModel()
        vm.clearAll()
        vm.select(Track.PAD)
        vm.paint(0, 5)
        val id = vm.song.notes.single().id
        vm.beginGesture()
        for (length in 1..99) vm.setNoteLength(id, length)
        vm.endGesture()
        assertEquals(Note.MAX_LENGTH, vm.song.notes.single().length)
        vm.undo()
        assertEquals(Note.NATURAL_LENGTH, vm.song.notes.single().length)
    }

    @Test
    fun movingOntoAnotherNoteKeepsBoth() {
        val vm = viewModel()
        vm.clearAll()
        vm.paint(0, 5)
        vm.paint(4, 5)
        val id = vm.song.notes.first().id
        vm.moveNote(id, step = 4, degree = 7)
        assertEquals(listOf(0 to 7, 4 to 5), vm.song.notes.map(Note::position))
        vm.moveNote(id, step = 8, degree = 7)
        assertEquals(listOf(8 to 7, 4 to 5), vm.song.notes.map(Note::position))
    }
}

private val Note.position get() = step to degree
