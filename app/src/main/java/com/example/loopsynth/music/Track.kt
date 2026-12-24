package com.example.loopsynth.music

/** Art der Klangerzeugung einer Spur. */
enum class TrackKind { DRUM, TONAL, SAMPLE }

/**
 * Alle Spuren mit Namen und Farbe. Neue Spuren nur anhängen: Loops aus Version 1.2 und 1.3
 * verweisen über die Reihenfolge auf ihre Spur.
 *
 * @param argb Farbe in der Oberfläche.
 * @param octave Oktavlage gegenüber den Notennamen der Tonleiter.
 * @param pan Platz im Stereobild von links (-1) bis rechts (1).
 * @param variants Namen der wählbaren Klangvarianten, siehe [Sound.variant].
 * @param defaultSound Klang, solange der Nutzer nichts eingestellt hat.
 */
enum class Track(
    val label: String,
    val symbol: String,
    val argb: Long,
    val kind: TrackKind,
    val pan: Float,
    val variants: List<String>,
    val defaultSound: Sound,
    val octave: Int = 0
) {
    KICK("Kick", "🥁", 0xFFFF5252, TrackKind.DRUM, 0f, listOf("Rund", "Hart", "Lo-Fi"), Sound(brightness = 1f)),
    SNARE("Snare", "👏", 0xFF00E5FF, TrackKind.DRUM, 0.05f, listOf("Knackig", "Fett", "Clap"), Sound(reverb = 0.18f)),
    HIHAT("Hi-Hat", "✨", 0xFFFFD740, TrackKind.DRUM, 0.3f, listOf("Metall", "Fein", "Shaker"), Sound(reverb = 0.05f)),
    BASS("Bass", "🎸", 0xFFB388FF, TrackKind.TONAL, 0f, listOf("Warm", "Säge", "Sub 808"), Sound(), octave = -1),
    SYNTH(
        "Synth", "🎹", 0xFF69F0AE, TrackKind.TONAL, -0.25f,
        listOf("Zupf", "Glocke", "Lead"), Sound(reverb = 0.2f, echo = 0.25f)
    ),
    MARIMBA(
        "Marimba", "🪵", 0xFFFF9100, TrackKind.TONAL, 0.25f,
        listOf("Holz", "Vibraphon", "Kalimba"), Sound(reverb = 0.25f, echo = 0.1f)
    ),
    PAD(
        "Pad", "🚀", 0xFFFF4081, TrackKind.TONAL, 0f,
        listOf("Weich", "Streicher", "Glas"), Sound(reverb = 0.4f, chorus = 0.3f)
    ),
    MIC1("🎙️ 1", "🎙️", 0xFFAEEA00, TrackKind.SAMPLE, -0.15f, emptyList(), Sound(brightness = 1f)),
    MIC2("🎙️ 2", "🎙️", 0xFF84FFFF, TrackKind.SAMPLE, 0.15f, emptyList(), Sound(brightness = 1f)),
    MIC3("🎙️ 3", "🎙️", 0xFFFFAB40, TrackKind.SAMPLE, -0.3f, emptyList(), Sound(brightness = 1f)),
    MIC4("🎙️ 4", "🎙️", 0xFFEA80FC, TrackKind.SAMPLE, 0.3f, emptyList(), Sound(brightness = 1f));

    /** Ob auf einem Schritt mehrere Töne zugleich klingen können. */
    val isPolyphonic: Boolean get() = kind != TrackKind.DRUM && this != BASS

    companion object {
        val INSTRUMENTS = entries.filter { it.kind != TrackKind.SAMPLE }
        val MICS = entries.filter { it.kind == TrackKind.SAMPLE }
    }
}
