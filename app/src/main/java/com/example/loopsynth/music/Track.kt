package com.example.loopsynth.music

/** Art der Klangerzeugung einer Spur. */
enum class TrackKind { DRUM, TONAL, SAMPLE }

/**
 * Alle Spuren mit Namen und Farbe. Neue Spuren nur anhängen: Loops aus Version 1.2 und 1.3
 * verweisen über die Reihenfolge auf ihre Spur.
 *
 * @param argb Farbe in der Oberfläche.
 * @param octave Oktavlage gegenüber den Notennamen der Tonleiter.
 */
enum class Track(
    val label: String,
    val symbol: String,
    val argb: Long,
    val kind: TrackKind,
    val octave: Int = 0
) {
    KICK("Kick", "🥁", 0xFFFF5252, TrackKind.DRUM),
    SNARE("Snare", "👏", 0xFF00E5FF, TrackKind.DRUM),
    HIHAT("Hi-Hat", "✨", 0xFFFFD740, TrackKind.DRUM),
    BASS("Bass", "🎸", 0xFFB388FF, TrackKind.TONAL, octave = -1),
    SYNTH("Synth", "🎹", 0xFF69F0AE, TrackKind.TONAL),
    MARIMBA("Marimba", "🪵", 0xFFFF9100, TrackKind.TONAL),
    PAD("Pad", "🚀", 0xFFFF4081, TrackKind.TONAL),
    MIC1("🎙️ 1", "🎙️", 0xFFAEEA00, TrackKind.SAMPLE),
    MIC2("🎙️ 2", "🎙️", 0xFF84FFFF, TrackKind.SAMPLE),
    MIC3("🎙️ 3", "🎙️", 0xFFFFAB40, TrackKind.SAMPLE),
    MIC4("🎙️ 4", "🎙️", 0xFFEA80FC, TrackKind.SAMPLE);

    companion object {
        val INSTRUMENTS = entries.filter { it.kind != TrackKind.SAMPLE }
        val MICS = entries.filter { it.kind == TrackKind.SAMPLE }
    }
}
