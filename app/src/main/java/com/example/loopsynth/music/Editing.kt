package com.example.loopsynth.music

/**
 * Setzt einen Ton. Liegt auf dem Schritt schon einer derselben Spur, entsteht ein Akkord; einstimmige Spuren
 * und Töne aus [stroke] (den gerade gemalten) ändern stattdessen ihre Höhe.
 */
fun Song.paint(track: Track, bar: Int, step: Int, degree: Int, stroke: Set<Long> = emptySet()): Song {
    val onStep = notes.filter { it.track == track && it.bar == bar && it.step == step }
    if (onStep.any { it.degree == degree }) return this
    val changed = onStep.find { !track.isPolyphonic || it.id in stroke }
        ?: return copy(notes = notes + Note(track, bar, step, degree))
    return change(changed.id) { it.copy(degree = degree) }
}

/** Verschiebt einen Ton. Ist sein neuer Platz belegt, bleibt er auf seinem Schritt oder ganz stehen. */
fun Song.move(id: Long, step: Int, degree: Int): Song {
    val note = notes.find { it.id == id } ?: return this
    val others = notes.filter { it.id != id && it.track == note.track && it.bar == note.bar }
    fun isFree(newStep: Int) = others.none { it.step == newStep && (!note.track.isPolyphonic || it.degree == degree) }
    val target = listOf(step, note.step).firstOrNull(::isFree) ?: return this
    return change(id) { it.copy(step = target, degree = degree) }
}

/** Schaltet die Lautstärke eines Tons weiter: mittel → laut → leise. */
fun Song.cycleIntensity(id: Long): Song = change(id) { note ->
    val levels = Note.INTENSITY_LEVELS
    note.copy(intensity = levels.firstOrNull { it > note.intensity + 0.01f } ?: levels.first())
}

/** Hält einen Ton [length] Schritte; ohne Vorgabe ([Note.NATURAL_LENGTH]) bestimmt das Instrument die Dauer. */
fun Song.withLength(id: Long, length: Int): Song =
    change(id) { it.copy(length = length.coerceIn(Note.NATURAL_LENGTH, Note.MAX_LENGTH)) }

fun Song.remove(id: Long): Song = copy(notes = notes.filter { it.id != id })

/** Entfernt alle Töne einer Spur in einem Takt. */
fun Song.withoutTrack(track: Track, bar: Int): Song = copy(notes = notes.filter { it.track != track || it.bar != bar })

/** Ersetzt alle Töne einer Spur. */
fun Song.withTrack(track: Track, newNotes: List<Note>): Song = copy(notes = notes.filter { it.track != track } + newNotes)

/** Wechselt die Skala. Hat die neue mehr oder weniger Töne, rückt jeder Ton auf die nächstgelegene Linie. */
fun Song.withScale(newScale: Scale): Song {
    if (newScale.size == scale.size) return copy(scale = newScale)
    val degrees = (0 until Song.DEGREES).map { newScale.nearestDegree(scale.semitone(it)) }
    val moved = notes.map { if (it.track.kind == TrackKind.DRUM) it else it.copy(degree = degrees[it.degree]) }
    return copy(scale = newScale, notes = moved.distinctBy { listOf(it.track, it.bar, it.step, it.degree) })
}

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
