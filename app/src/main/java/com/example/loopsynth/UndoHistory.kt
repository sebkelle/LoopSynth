package com.example.loopsynth

import com.example.loopsynth.data.Document

/** Merkt sich frühere Stände des Loops. */
internal class UndoHistory(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val steps = ArrayDeque<Document>()
    private var gestureStart: Document? = null
    private var lastKey: Any? = null
    private var lastTime = 0L

    val canUndo: Boolean get() = steps.isNotEmpty()

    /**
     * Merkt den Stand [before] vor einer Änderung. Folgen Änderungen mit demselben [mergeKey] dicht
     * aufeinander, etwa beim Ziehen eines Reglers, bilden sie einen gemeinsamen Schritt.
     */
    fun record(before: Document, mergeKey: Any? = null) {
        if (gestureStart != null) return
        val time = now()
        val merge = mergeKey != null && mergeKey == lastKey && time - lastTime < MERGE_MILLIS && canUndo
        lastKey = mergeKey
        lastTime = time
        if (!merge) push(before)
    }

    /** Alle Änderungen bis [endGesture] bilden einen Schritt. */
    fun beginGesture(current: Document) {
        gestureStart = current
    }

    fun endGesture(current: Document) {
        val before = gestureStart ?: return
        gestureStart = null
        lastKey = null
        if (before != current) push(before)
    }

    fun undo(): Document? {
        gestureStart = null
        lastKey = null
        return steps.removeLastOrNull()
    }

    private fun push(document: Document) {
        if (steps.size >= MAX_STEPS) steps.removeFirst()
        steps.addLast(document)
    }

    private companion object {
        const val MAX_STEPS = 50
        const val MERGE_MILLIS = 1000L
    }
}
