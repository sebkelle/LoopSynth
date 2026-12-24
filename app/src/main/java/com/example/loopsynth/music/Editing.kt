package com.example.loopsynth.music

/** Setzt einen Ton; liegt auf dem Schritt schon einer derselben Spur, wird nur seine Höhe geändert. */
fun Song.paint(track: Track, bar: Int, step: Int, degree: Int): Song {
    val existing = notes.find { it.track == track && it.bar == bar && it.step == step }
        ?: return copy(notes = notes + Note(track, bar, step, degree))
    return change(existing.id) { it.copy(degree = degree) }
}

/** Verschiebt einen Ton. Ist der neue Schritt in seiner Spur belegt, ändert sich nur die Höhe. */
fun Song.move(id: Long, step: Int, degree: Int): Song {
    val note = notes.find { it.id == id } ?: return this
    val occupied = notes.any { it.id != id && it.track == note.track && it.bar == note.bar && it.step == step }
    return change(id) { it.copy(step = if (occupied) it.step else step, degree = degree) }
}

/** Schaltet die Lautstärke eines Tons weiter: mittel → laut → leise. */
fun Song.cycleIntensity(id: Long): Song = change(id) { note ->
    val levels = Note.INTENSITY_LEVELS
    note.copy(intensity = levels.firstOrNull { it > note.intensity + 0.01f } ?: levels.first())
}

fun Song.remove(id: Long): Song = copy(notes = notes.filter { it.id != id })

/** Ersetzt alle Töne einer Spur in einem Takt. */
fun Song.withTrack(track: Track, bar: Int, newNotes: List<Note>): Song =
    copy(notes = notes.filter { it.track != track || it.bar != bar } + newNotes)

/** Beim Verlängern wird der bisherige Loop in die neuen Takte kopiert, beim Verkürzen entfallen die hinteren. */
fun Song.withBars(newBars: Int): Song {
    require(newBars in Song.BAR_OPTIONS)
    if (newBars == bars) return this
    val newNotes = (0 until newBars).flatMap { bar ->
        val source = notes.filter { it.bar == bar % bars }
        if (bar < bars) source else source.map { it.copy(id = Note.newId(), bar = bar) }
    }
    return copy(notes = newNotes, bars = newBars)
}

private fun Song.change(id: Long, change: (Note) -> Note): Song =
    copy(notes = notes.map { if (it.id == id) change(it) else it })
