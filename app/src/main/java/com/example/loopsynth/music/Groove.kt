package com.example.loopsynth.music

import kotlin.math.abs
import kotlin.random.Random

/** Komponiert Grooves in einem [Style], ganz oder als einzelne Spur passend zu einem laufenden Loop. */
object Groove {
    private const val HALF = Song.STEPS / 2
    private const val MELODY_LOW = 3
    private const val MELODY_HIGH = Song.DEGREES - 1
    private const val ANSWER_INTENSITY = 0.45f

    /**
     * Ersetzt alle Töne von [song]. Skala, Grundton, Länge und Lautstärken bleiben; ein neuer Stil bringt sein Tempo,
     * seinen Swing und seine Klangvarianten mit.
     */
    fun generate(song: Song, style: Style, random: Random = Random.Default): Song {
        val chords = chordRoots(song.scale, style, song.bars, random)
        val melody = listOf(Track.SYNTH, Track.MARIMBA).random(random)
        val other = if (melody == Track.SYNTH) Track.MARIMBA else Track.SYNTH
        val tracks = buildList {
            addAll(listOf(Track.KICK, Track.SNARE, Track.HIHAT, Track.BASS, melody))
            if (random.nextFloat() < style.chordChance) add(Track.PAD)
            if (random.nextFloat() < 0.35f) add(other)
        }
        val styled = if (style == song.style) song else song.withStyle(style, random)
        return tracks.fold(styled.copy(notes = emptyList(), muted = emptySet())) { result, track ->
            result.copy(notes = result.notes + compose(result, track, style, chords, random))
        }
    }

    /** Neue Töne für [track], die zu Akkorden, Beat und Stil der übrigen Spuren passen. */
    fun track(song: Song, track: Track, random: Random = Random.Default): List<Note> {
        val rest = song.copy(notes = song.notes.filter { it.track != track })
        val style = song.style ?: Style.forBpm(song.bpm)
        return compose(rest, track, style, chordsOf(rest) ?: chordRoots(song.scale, style, song.bars, random), random)
    }

    private fun Song.withStyle(style: Style, random: Random): Song =
        style.variants.entries.fold(copy(style = style, bpm = style.bpm.random(random), swing = style.swing)) { song, (track, variant) ->
            song.withSound(track, song.sound(track).copy(variant = variant))
        }

    private fun compose(song: Song, track: Track, style: Style, chords: List<Int>, random: Random): List<Note> = when (track) {
        Track.KICK -> drum(track, song.bars, style.kicks, random) { 0 }
        Track.SNARE -> snare(song.bars, style, random)
        Track.HIHAT -> drum(track, song.bars, style.hats, random) { if (it == 'O') 8 else 4 }
        Track.BASS -> bass(song, style, chords, random)
        Track.PAD -> pad(song, chords)
        Track.SYNTH, Track.MARIMBA -> {
            // Zu einer Melodie passt eine leise Antwort, sonst übernimmt diese Spur selbst die Melodie
            val lead = song.notes.filter { it.track == Track.SYNTH || it.track == Track.MARIMBA }
            if (lead.none { it.intensity > ANSWER_INTENSITY }) melody(song, track, style, chords, random) else answer(song, track, chords, lead, random)
        }
        else -> sample(song, track, random)
    }

    // region Akkorde

    /** Grundstufe für jede Takthälfte; die Folge geht immer genau im Loop auf. */
    internal fun chordRoots(scale: Scale, style: Style, bars: Int, random: Random): List<Int> {
        val progression = scale.progressions.random(random)
        return when (bars) {
            1 -> listOf(progression.first(), if (style.chordBars) progression.first() else progression.last())
            2 -> if (style.chordBars) listOf(0, 0, 3, 3).map(progression::get) else progression
            else -> List(bars * 2) { progression[it / 2 % progression.size] }
        }
    }

    /** Erkennt die Akkorde an den vorhandenen Tönen; null, wenn es noch keine gibt. */
    internal fun chordsOf(song: Song): List<Int>? {
        val scale = song.scale
        val tonal = song.notes.filter { it.track.kind == TrackKind.TONAL }
        if (tonal.isEmpty()) return null
        var previous = scale.progressions.first().first()
        return List(song.bars * 2) { half ->
            val notes = tonal.filter { it.bar * 2 + it.step / HALF == half }
            val best = scale.chordRoots.maxBy { root ->
                val chord = scale.chord(root)
                notes.sumOf { note ->
                    val tone = note.degree % scale.size
                    when {
                        note.track == Track.BASS && tone == root -> 4.0
                        tone in chord -> 1.0
                        else -> -1.0
                    }
                } + if (root == previous) 0.5 else 0.0
            }
            best.also { previous = it }
        }
    }

    // endregion
    // region Schlagzeug

    private fun intensity(char: Char): Float = when (char) {
        'X' -> 1f
        'o' -> 0.4f
        else -> 0.8f
    }

    private fun pattern(track: Track, bar: Int, pattern: String, degree: (Char) -> Int): List<Note> =
        pattern.mapIndexedNotNull { step, char -> if (char == '.') null else Note(track, bar, step, degree(char), intensity(char)) }

    /** Ein Grundmuster; in Vier-Takt-Loops spielt jeder zweite Takt eine Variante. */
    private fun drum(track: Track, bars: Int, patterns: List<String>, random: Random, degree: (Char) -> Int): List<Note> {
        val main = patterns.random(random)
        val variation = if (bars > 1) patterns.random(random) else main
        return (0 until bars).flatMap { bar -> pattern(track, bar, if (bar % 2 == 1) variation else main, degree) }
    }

    private fun snare(bars: Int, style: Style, random: Random): List<Note> {
        val main = style.snares.random(random)
        val last = if (bars > 1 && random.nextFloat() < 0.8f) style.fills.random(random) else main
        return (0 until bars).flatMap { bar -> pattern(Track.SNARE, bar, if (bar == bars - 1) last else main) { 2 } }
    }

    // endregion
    // region Bass und Akkorde

    /** Grundtöne im Rhythmus des Stils oder (`K`) genau auf der Kick; dazwischen ab und zu Oktave oder Quinte. */
    private fun bass(song: Song, style: Style, chords: List<Int>, random: Random): List<Note> {
        val scale = song.scale
        val rhythm = style.basses.random(random)
        val color = listOf(0f, 0.25f, 0.5f).random(random)
        val kicks = song.notes.filter { it.track == Track.KICK }.groupBy({ it.bar }, { it.step })
        val shape = List(Song.STEPS) { random.nextFloat() < color } // In jedem Takt gleich, damit eine Linie entsteht
        val notes = (0 until song.bars).flatMap { bar ->
            val written = rhythm.indices.filter { rhythm[it] in "xXo" }
            val steps = if (rhythm.startsWith('K')) (kicks[bar] ?: listOf(0, 10)) + written else written
            steps.distinct().sorted().map { step ->
                val root = chords[bar * 2 + step / HALF]
                val colored = listOf(root + scale.size, scale.chord(root).last()).filter { it < Song.DEGREES }
                val isPlain = step % 8 == 0 || !shape[step] || colored.isEmpty()
                val quiet = rhythm.getOrNull(step) == 'o'
                Note(Track.BASS, bar, step, if (isPlain) root else colored[step % colored.size], if (quiet) 0.55f else 0.85f)
            }
        }
        return notes.withLengths(song.bars, longest = if (rhythm.startsWith('K') || style == Style.LO_FI) 6 else 2)
    }

    /** Dreiklänge, die so liegen, dass sich von Akkord zu Akkord möglichst wenig bewegt. */
    private fun pad(song: Song, chords: List<Int>): List<Note> {
        val scale = song.scale
        var previous = listOf(3, 5, 7)
        val starts = chords.indices.filter { it == 0 || chords[it] != chords[it - 1] || it % 2 == 0 }
        return starts.flatMapIndexed { index, half ->
            val tones = scale.chord(chords[half])
            val places = tones.map { tone -> (2 until Song.DEGREES).filter { it % scale.size == tone } }
            val voicing = places.fold(listOf(emptyList<Int>())) { all, options -> all.flatMap { v -> options.map { v + it } } }
                .minBy { v -> v.sorted().zip(previous.sorted()) { a, b -> abs(a - b) }.sum() + (v.max() - v.min()) / 4 }
            previous = voicing
            val end = starts.getOrElse(index + 1) { chords.size }
            voicing.map { Note(Track.PAD, half / 2, half % 2 * HALF, it, 0.6f, length = (end - half) * HALF) }
        }
    }

    // endregion
    // region Melodie

    /**
     * Ein Motiv aus Rhythmus und Bewegung, das über den Akkorden wiederkehrt: Takt 2 und 4 enden anders,
     * Takt 3 beginnt höher. Auf den Schlägen liegen Akkordtöne, der Schluss landet auf dem Grundton der Skala.
     */
    private fun melody(song: Song, track: Track, style: Style, chords: List<Int>, random: Random): List<Note> {
        val scale = song.scale
        val rhythm = style.melodies.random(random)
        val steps = rhythm.indices.filter { rhythm[it] != '.' }
        val endingSteps = style.melodies.random(random).let { other -> steps.filter { it < HALF } + other.indices.filter { it >= HALF && other[it] != '.' } }
        val moves = List(Song.STEPS) { MOVES.random(random) }
        val endingMoves = List(Song.STEPS) { MOVES.random(random) }
        val start = (4..7).random(random)

        val notes = (0 until song.bars).flatMap { bar ->
            val isEnding = bar % 2 == 1 || (song.bars > 1 && bar == song.bars - 1)
            val barSteps = (if (isEnding) endingSteps else steps).ifEmpty { steps }
            var degree = start + if (bar == 2) 2 else 0
            barSteps.mapIndexed { i, step ->
                val move = if (isEnding && step >= HALF) endingMoves[i] else moves[i]
                if (i > 0) degree += move
                if (degree > MELODY_HIGH || degree < MELODY_LOW) degree -= 2 * move
                degree = degree.coerceIn(MELODY_LOW, MELODY_HIGH)
                if (i == 0 || step % 4 == 0) degree = nearest(scale.chord(chords[bar * 2 + step / HALF]), scale, degree)
                val level = if (step == 0) 0.9f else if (step % 4 == 0) 0.8f else 0.65f
                Note(track, bar, step, degree, level)
            }
        }
        val last = notes.last()
        return (notes.dropLast(1) + last.copy(degree = nearest(listOf(0), scale, last.degree)))
            .withLengths(song.bars, longest = 4)
    }

    /** Leise zweite Stimme aus Akkordtönen, dort, wo die Melodie Pause macht. */
    private fun answer(song: Song, track: Track, chords: List<Int>, melody: List<Note>, random: Random): List<Note> {
        val scale = song.scale
        val busy = melody.map { it.bar * Song.STEPS + it.step }.toSet()
        fun free(bar: Int, grid: Int) = (0 until Song.STEPS step grid).filter { bar * Song.STEPS + it !in busy }
        val grid = listOf(2, 3, 4).shuffled(random).firstOrNull { free(0, it).isNotEmpty() } ?: 1
        val isRising = random.nextBoolean()
        return (0 until song.bars).flatMap { bar ->
            free(bar, grid).mapIndexed { i, step ->
                val chord = scale.chord(chords[bar * 2 + step / HALF])
                val tones = (MELODY_LOW..MELODY_HIGH).filter { it % scale.size in chord }
                val index = i % tones.size
                Note(track, bar, step, if (isRising) tones[index] else tones[tones.lastIndex - index], ANSWER_INTENSITY)
            }
        }
    }

    /** Aufnahmen setzen sparsame Akzente in ihrer Originalhöhe. */
    private fun sample(song: Song, track: Track, random: Random): List<Note> {
        val rhythm = listOf("x.......x.......", "....x.......x...", "x.....x.....x...", "..x.......x.....").random(random)
        val original = song.scale.size
        return (0 until song.bars).flatMap { bar -> pattern(track, bar, rhythm) { original } }
    }

    private fun nearest(tones: List<Int>, scale: Scale, degree: Int): Int =
        (MELODY_LOW..MELODY_HIGH).filter { it % scale.size in tones }.minBy { abs(it - degree) }

    /** Jeder Ton klingt bis zum nächsten, höchstens aber [longest] Schritte. */
    private fun List<Note>.withLengths(bars: Int, longest: Int): List<Note> {
        fun position(note: Note) = note.bar * Song.STEPS + note.step
        return mapIndexed { i, note ->
            val next = getOrNull(i + 1)?.let(::position) ?: (bars * Song.STEPS + position(first()))
            note.copy(length = (next - position(note)).coerceIn(1, longest))
        }
    }

    /** Schritte überwiegen, Wiederholungen und kleine Sprünge lockern auf. */
    private val MOVES = listOf(-3, -2, -1, -1, -1, 0, 1, 1, 1, 2, 3)

    // endregion
}
