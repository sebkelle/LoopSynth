package com.example.loopsynth.audio

/**
 * Reicht Ereignisse vom Audio-Thread an die Anzeige weiter, ohne Speicher anzufordern: genau ein
 * Schreiber, genau ein Leser. Ist der Ring voll, verfallen neue Ereignisse.
 */
internal class MarkRing(private val capacity: Int) {
    private val frames = LongArray(capacity)
    private val values = LongArray(capacity)

    @Volatile
    private var written = 0L

    @Volatile
    private var read = 0L

    fun add(frame: Long, value: Long) {
        val index = written
        if (index - read >= capacity) return
        frames[(index % capacity).toInt()] = frame
        values[(index % capacity).toInt()] = value
        written = index + 1
    }

    /** Entnimmt alle Ereignisse bis einschließlich [frame]. */
    inline fun drainUntil(frame: Long, onMark: (Long) -> Unit) {
        while (read < written) {
            val slot = (read % capacity).toInt()
            if (frames[slot] > frame) return
            onMark(values[slot])
            read++
        }
    }

    fun clear() {
        read = written
    }
}
