package com.example.loopsynth.music

import java.util.concurrent.atomic.AtomicLong

/**
 * Ein Ton im Raster.
 *
 * @param step 16tel im Takt (0..15).
 * @param degree Tonlinie von 0 (tief) bis 9 (hoch).
 * @param intensity Anschlagstärke ([MIN_INTENSITY]..1).
 * @param length Gehaltene 16tel (1..[MAX_LENGTH]) oder [NATURAL_LENGTH].
 */
data class Note(
    val track: Track,
    val bar: Int,
    val step: Int,
    val degree: Int,
    val intensity: Float = MEDIUM,
    val length: Int = NATURAL_LENGTH,
    val id: Long = newId()
) {
    companion object {
        const val MIN_INTENSITY = 0.2f
        const val MEDIUM = 0.8f

        /** Der Ton klingt so lange, wie es für sein Instrument typisch ist. */
        const val NATURAL_LENGTH = 0
        const val MAX_LENGTH = 16

        /** Lautstärkestufen beim Antippen: leise, mittel, laut. */
        val INTENSITY_LEVELS = listOf(0.5f, MEDIUM, 1f)

        private val ids = AtomicLong()
        fun newId(): Long = ids.incrementAndGet()
    }
}

/**
 * Klangeinstellungen einer Spur.
 *
 * @param pitch Halbtöne (-12..12).
 * @param length Tonlänge (0,3..2,5).
 * @param chorus Chorus-Anteil (0..1).
 * @param reverb Hall-Anteil (0..1).
 * @param brightness Klangfarbe von dumpf (0) bis hell (1).
 * @param drive Verzerrung (0..1).
 * @param echo Echo-Anteil im Tempo des Loops (0..1).
 * @param variant Klangvariante, siehe [Track.variants].
 */
data class Sound(
    val pitch: Float = 0f,
    val length: Float = 1f,
    val chorus: Float = 0f,
    val reverb: Float = 0f,
    val brightness: Float = 0.8f,
    val drive: Float = 0f,
    val echo: Float = 0f,
    val variant: Int = 0
)

/** @param ratio Anteil des ersten 16tels an einem 8tel. */
enum class Swing(val label: String, val ratio: Double) {
    OFF("Aus", 0.5),
    LIGHT("Leicht", 0.57),
    STRONG("Stark", 0.64)
}

/**
 * Alles, was einen Loop ausmacht. Fehlende Lautstärken stehen auf 100 %, fehlende Klänge auf Standard.
 *
 * @param root Grundton in Halbtönen über C (0..11).
 * @param style Stil, in dem 🎲 und ＋ weiterspielen; null bei Loops ohne Stil.
 */
data class Song(
    val notes: List<Note> = emptyList(),
    val bars: Int = 1,
    val bpm: Int = 110,
    val scale: Scale = Scale.MAJOR,
    val root: Int = 0,
    val swing: Swing = Swing.OFF,
    val style: Style? = null,
    val muted: Set<Track> = emptySet(),
    val volumes: Map<Track, Float> = emptyMap(),
    val sounds: Map<Track, Sound> = emptyMap()
) {
    fun volume(track: Track): Float = volumes[track] ?: 1f
    fun sound(track: Track): Sound = sounds[track] ?: track.defaultSound

    fun isAudible(track: Track, solo: Set<Track>): Boolean =
        track !in muted && (solo.isEmpty() || track in solo)

    fun withVolume(track: Track, volume: Float): Song =
        copy(volumes = if (volume == 1f) volumes - track else volumes + (track to volume))

    fun withSound(track: Track, sound: Sound): Song =
        copy(sounds = if (sound == track.defaultSound) sounds - track else sounds + (track to sound))

    companion object {
        const val STEPS = 16
        const val DEGREES = 10
        const val MAX_VOLUME = 1.5f
        val BPM = 60..160
        val BAR_OPTIONS = listOf(1, 2, 4)
    }
}
