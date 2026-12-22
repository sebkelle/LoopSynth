package com.example.loopsynth

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditingTest {
    private fun viewModel() = LoopViewModel(android.app.Application())

    @Test
    fun paintedLineIsOneUndoStep() {
        val vm = viewModel()
        vm.clearAll()
        vm.beginGesture()
        for (i in 0..5) vm.paintNodeAt(i / 16f, 0.46f)
        vm.endGesture()
        assertEquals(6, vm.uiState.value.nodes.size)
        vm.undo()
        assertEquals(0, vm.uiState.value.nodes.size)
    }

    @Test
    fun gestureWithoutChangeAddsNoUndoStep() {
        val vm = viewModel()
        vm.beginGesture()
        vm.endGesture()
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun tappingCyclesLoudness() {
        val vm = viewModel()
        vm.clearAll()
        val id = vm.paintNodeAt(0f, 0.46f).id
        val seen = List(3) { vm.cycleIntensity(id); vm.uiState.value.nodes.single().intensity }
        assertEquals(listOf(1.0f, 0.5f, 0.8f), seen)
        assertTrue(vm.uiState.value.canUndo)
    }

    @Test
    fun selectedInstrumentWinsHitTest() {
        val own = LoopNode(x = 0.20f, y = 0.5f, instrumentType = 4)
        val other = LoopNode(x = 0.11f, y = 0.5f, instrumentType = 0)
        fun hit(x: Float) = findHitNode(listOf(other, own), 4, 0.1f, 0.05f) { abs(it.x - x) }
        assertEquals(own, hit(0.12f))
        assertEquals(other, hit(0.08f))
        assertNull(hit(0.04f))
    }
}
