package com.example.loopsynth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private fun viewModel(engine: AudioEngine = AudioEngine()) = LoopViewModel(android.app.Application(), engine)
    private val LoopViewModel.state get() = uiState.value

    @Test
    fun entrySurvivesRoundTripWithVolumesAndSounds() {
        val loop = SavedLoop(
            nodes = emptyList(), bars = 2, bpm = 95, scaleMode = 1, swing = 2, mutedInstruments = setOf(2),
            trackVolumes = mapOf(3 to 0.5f, 10 to 1.5f),
            patches = mapOf(0 to SynthPatch(drive = 0.4f), 4 to SynthPatch(pitchOffsetSemitones = -12f, reverb = 1f))
        )
        val entry = LibraryLoop("Mein; Loop|:", 42L, loop)
        assertEquals(entry, LoopStorage.decodeEntry(entry.name, LoopStorage.encodeEntry(entry)))
        assertNull(LoopStorage.decodeEntry("x", "kaputt"))
        assertNull(LoopStorage.decodeEntry("x", "12\nkaputt"))
    }

    @Test
    fun loopsFromVersion12StillLoad() {
        val loop = LoopStorage.decode("v1;1;110;0;0;2,5\n0;0.25;0.46;4;0.8")!!
        assertEquals(setOf(2, 5), loop.mutedInstruments)
        assertEquals(1, loop.nodes.size)
        assertTrue(loop.trackVolumes.isEmpty() && loop.patches.isEmpty())
    }

    @Test
    fun loadingReplacesEverythingAndUndoBringsItBack() {
        val engine = AudioEngine()
        val vm = viewModel(engine)
        vm.setBpm(80)
        vm.setTrackVolume(3, 0.5f)
        vm.updateActivePatch(SynthPatch(drive = 0.7f))
        vm.saveLoopAs(" Strophe ")
        val saved = vm.state

        vm.generateRandomGroove()
        assertNull("a new groove must not overwrite the saved loop", vm.state.currentLoopName)
        vm.setBars(4)
        vm.setViewBar(3)
        vm.setBpm(140)
        vm.setTrackVolume(3, 1.2f)
        vm.resetActivePatch()
        vm.toggleSolo(1)
        val changed = vm.state

        vm.loadLoop("Strophe")
        assertEquals(saved.nodes, vm.state.nodes)
        assertEquals(listOf(80, 1, 0), vm.state.run { listOf(bpm, bars, viewBar) })
        assertEquals(0.5f, engine.volumes[3])
        assertEquals(0.7f, engine.patches[0].drive)
        assertEquals(0.7f, vm.state.activePatch.drive)
        assertTrue(vm.state.soloInstruments.isEmpty())
        assertEquals("Strophe", vm.state.currentLoopName)

        vm.undo()
        assertEquals(changed.nodes, vm.state.nodes)
        assertEquals(listOf(140, 4), vm.state.run { listOf(bpm, bars) })
        assertEquals(1.2f, engine.volumes[3])
        assertEquals(SynthPatch(), engine.patches[0])
        assertNull(vm.state.currentLoopName)
    }

    @Test
    fun savingDuplicatingAndDeleting() {
        val vm = viewModel()
        vm.saveLoopAs("A")
        vm.saveLoopAs("A")
        vm.saveLoopAs("  ")
        assertEquals(listOf("A"), vm.state.savedLoops.map { it.name })
        vm.duplicateLoop("A")
        vm.duplicateLoop("A 2")
        assertEquals(listOf("A 3", "A 2", "A"), vm.state.savedLoops.map { it.name })
        assertEquals("A", vm.state.currentLoopName)
        vm.deleteLoop("A")
        assertEquals(listOf("A 3", "A 2"), vm.state.savedLoops.map { it.name })
        assertNull(vm.state.currentLoopName)
    }

    @Test
    fun soloAndVolume() {
        val vm = viewModel()
        vm.toggleSolo(4)
        vm.toggleMute(5)
        assertTrue(vm.state.isAudible(4))
        assertFalse(vm.state.isAudible(0))
        vm.toggleSolo(4)
        assertEquals(setOf(5), vm.state.silentInstruments)

        vm.setTrackVolume(4, 0.52f)
        assertEquals(0.5f, vm.state.volume(4))
        vm.setTrackVolume(4, 9f)
        assertEquals(LoopViewModel.MAX_VOLUME, vm.state.volume(4))
        vm.setTrackVolume(4, 1.01f)
        assertTrue(vm.state.trackVolumes.isEmpty())
    }
}
