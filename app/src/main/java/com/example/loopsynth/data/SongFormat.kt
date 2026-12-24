package com.example.loopsynth.data

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Style
import com.example.loopsynth.music.Swing
import com.example.loopsynth.music.Track
import kotlin.math.roundToInt

/**
 * Textformat für [Song]: Versionszeile, dann `name=wert`-Zeilen und eine `note=`-Zeile je Ton.
 * Unbekannte Namen werden übersprungen, damit das Format ohne neue Version wachsen kann.
 */
object SongFormat {
    private const val VERSION = "v2"
    private const val VERSION_1 = "v1"

    fun encode(song: Song): String = buildList {
        add(VERSION)
        add("bars=${song.bars}")
        add("bpm=${song.bpm}")
        add("scale=${song.scale.name}")
        add("swing=${song.swing.name}")
        add("root=${song.root}")
        song.style?.let { add("style=${it.name}") }
        song.muted.forEach { add("mute=${it.name}") }
        song.volumes.forEach { (track, volume) -> add("volume=${track.name};$volume") }
        song.sounds.forEach { (track, sound) -> add("sound=${track.name};${encodeSound(sound)}") }
        song.notes.forEach { add("note=${it.track.name};${it.bar};${it.step};${it.degree};${it.intensity};${it.length}") }
    }.joinToString("\n")

    /** Liefert null, wenn [text] nicht lesbar ist. */
    fun decode(text: String): Song? = try {
        if (text.startsWith("$VERSION_1;")) decodeVersion1(text) else decodeVersion2(text)
    } catch (_: RuntimeException) {
        null
    }

    private fun decodeVersion2(text: String): Song {
        val lines = text.lines()
        require(lines.first() == VERSION)
        val fields = lines.drop(1).groupBy({ it.substringBefore('=') }, { it.substringAfter('=').split(";") })
        fun single(name: String) = fields[name]?.first()?.first()
        val bars = requireNotNull(single("bars")).toInt()
        return Song(
            bars = bars.also { require(it in Song.BAR_OPTIONS) },
            bpm = requireNotNull(single("bpm")).toInt().coerceIn(Song.BPM),
            scale = Scale.valueOf(requireNotNull(single("scale"))),
            swing = Swing.valueOf(requireNotNull(single("swing"))),
            root = single("root")?.toInt()?.coerceIn(0, 11) ?: 0,
            style = single("style")?.let { name -> Style.entries.find { it.name == name } },
            muted = fields["mute"].orEmpty().map { Track.valueOf(it[0]) }.toSet(),
            volumes = fields["volume"].orEmpty().associate { Track.valueOf(it[0]) to volume(it[1]) },
            sounds = fields["sound"].orEmpty().associate { Track.valueOf(it[0]) to decodeSound(it[1]) },
            notes = fields["note"].orEmpty().map { f ->
                Note(
                    track = Track.valueOf(f[0]),
                    bar = f[1].toInt().also { require(it in 0 until bars) },
                    step = f[2].toInt().also { require(it in 0 until Song.STEPS) },
                    degree = f[3].toInt().also { require(it in 0 until Song.DEGREES) },
                    intensity = intensity(f[4]),
                    length = f.getOrNull(5)?.toInt()?.coerceIn(0, Note.MAX_LENGTH) ?: Note.NATURAL_LENGTH // Fehlt bis 1.5
                )
            }
        )
    }

    /** Loops aus Version 1.2 und 1.3: eine Kopfzeile, danach je Ton Takt, Position (0..1), Höhe (0..1), Spur, Stärke. */
    private fun decodeVersion1(text: String): Song {
        val lines = text.lines()
        val head = lines.first().split(";")
        val bars = head[1].toInt().also { require(it in Song.BAR_OPTIONS) }
        fun <T> tracks(index: Int, separator: String, value: (String) -> T): Map<Track, T> =
            head.getOrNull(index).orEmpty().split(separator).filter { it.isNotEmpty() }.associate { entry ->
                val (track, content) = entry.split(":")
                Track.entries[track.toInt()] to value(content)
            }
        return Song(
            bars = bars,
            bpm = head[2].toInt().coerceIn(Song.BPM),
            scale = Scale.entries[head[3].toInt().coerceIn(0, 2)],
            swing = Swing.entries[head[4].toInt().coerceIn(0, 2)],
            muted = head[5].split(",").filter { it.isNotEmpty() }.map { Track.entries[it.toInt()] }.toSet(),
            volumes = tracks(6, ",", ::volume),
            sounds = tracks(7, "|", ::decodeSound),
            notes = lines.drop(1).map { line ->
                val f = line.split(";")
                Note(
                    bar = f[0].toInt().also { require(it in 0 until bars) },
                    step = (f[1].toFloat() * Song.STEPS).roundToInt().coerceIn(0, Song.STEPS - 1),
                    degree = ((0.86f - f[2].toFloat()) / 0.08f).roundToInt().coerceIn(0, Song.DEGREES - 1),
                    track = Track.entries[f[3].toInt()],
                    intensity = intensity(f[4])
                )
            }
        )
    }

    private fun volume(text: String) = text.toFloat().coerceIn(0f, Song.MAX_VOLUME)
    private fun intensity(text: String) = text.toFloat().coerceIn(Note.MIN_INTENSITY, 1f)

    fun encodeSound(sound: Sound): String =
        "${sound.pitch},${sound.length},${sound.chorus},${sound.reverb},${sound.brightness},${sound.drive},${sound.echo},${sound.variant}"

    /** Liefert den Standardklang, wenn [text] nicht lesbar ist. Echo und Variante fehlen bis Version 1.4. */
    fun decodeSound(text: String): Sound {
        val parts = text.split(",").map { it.toFloatOrNull() ?: return Sound() }
        if (parts.size < 6) return Sound()
        return Sound(
            pitch = parts[0].coerceIn(-12f, 12f),
            length = parts[1].coerceIn(0.3f, 2.5f),
            chorus = parts[2].coerceIn(0f, 1f),
            reverb = parts[3].coerceIn(0f, 1f),
            brightness = parts[4].coerceIn(0f, 1f),
            drive = parts[5].coerceIn(0f, 1f),
            echo = parts.getOrElse(6) { 0f }.coerceIn(0f, 1f),
            variant = parts.getOrElse(7) { 0f }.toInt().coerceIn(0, 2)
        )
    }
}
