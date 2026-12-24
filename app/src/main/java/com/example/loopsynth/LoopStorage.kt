package com.example.loopsynth

/**
 * Alles, was einen Loop ausmacht und den Neustart der App überleben soll.
 *
 * @param trackVolumes Lautstärke je Spur; fehlende Spuren stehen auf 100 %.
 * @param patches Klangeinstellungen je Spur, die vom Standard abweichen.
 */
data class SavedLoop(
    val nodes: List<LoopNode>,
    val bars: Int,
    val bpm: Int,
    val scaleMode: Int,
    val swing: Int,
    val mutedInstruments: Set<Int>,
    val trackVolumes: Map<Int, Float> = emptyMap(),
    val patches: Map<Int, SynthPatch> = emptyMap()
)

/** Benannter Loop aus der Bibliothek des Nutzers. */
data class LibraryLoop(val name: String, val savedAt: Long, val loop: SavedLoop)

/** Textformat für [SavedLoop]: Kopfzeile, danach eine Zeile pro Ton. */
object LoopStorage {
    private const val VERSION = "v1"
    private val INSTRUMENTS = 0..10

    fun encode(loop: SavedLoop): String = buildString {
        append(
            listOf(
                VERSION, loop.bars, loop.bpm, loop.scaleMode, loop.swing,
                loop.mutedInstruments.joinToString(","),
                loop.trackVolumes.entries.joinToString(",") { "${it.key}:${it.value}" },
                loop.patches.entries.joinToString("|") { "${it.key}:${encodePatch(it.value)}" }
            ).joinToString(";")
        )
        loop.nodes.forEach { append("\n${it.bar};${it.x};${it.y};${it.instrumentType};${it.intensity}") }
    }

    /** Liefert null, wenn [text] nicht lesbar ist. Lautstärken und Klänge fehlen in Loops aus Version 1.2. */
    fun decode(text: String): SavedLoop? = try {
        val lines = text.lines()
        val head = lines.first().split(";")
        require(head[0] == VERSION)
        val bars = head[1].toInt().also { require(it in LoopViewModel.BAR_OPTIONS) }
        SavedLoop(
            bars = bars,
            bpm = head[2].toInt().coerceIn(LoopViewModel.MIN_BPM, LoopViewModel.MAX_BPM),
            scaleMode = head[3].toInt().coerceIn(0, 2),
            swing = head[4].toInt().coerceIn(0, 2),
            mutedInstruments = head[5].split(",").filter { it.isNotEmpty() }.map { it.toInt() }.toSet(),
            trackVolumes = decodeTracks(head.getOrNull(6), ",") { it.toFloat().coerceIn(0f, LoopViewModel.MAX_VOLUME) },
            patches = decodeTracks(head.getOrNull(7), "|", ::decodePatch),
            nodes = lines.drop(1).map { line ->
                val f = line.split(";")
                LoopNode(
                    bar = f[0].toInt().also { require(it in 0 until bars) },
                    x = f[1].toFloat().coerceIn(0f, 0.99f),
                    y = f[2].toFloat().coerceIn(LoopViewModel.MIN_Y, LoopViewModel.MAX_Y),
                    instrumentType = f[3].toInt().also { require(it in INSTRUMENTS) },
                    intensity = f[4].toFloat().coerceIn(LoopViewModel.MIN_INTENSITY, LoopViewModel.MAX_INTENSITY)
                )
            }
        )
    } catch (_: RuntimeException) {
        null
    }

    /** Liest "spur:wert"-Paare. */
    private fun <T> decodeTracks(text: String?, separator: String, value: (String) -> T): Map<Int, T> =
        text.orEmpty().split(separator).filter { it.isNotEmpty() }.associate { entry ->
            val (track, content) = entry.split(":")
            track.toInt().also { require(it in INSTRUMENTS) } to value(content)
        }

    fun encodePatch(patch: SynthPatch): String =
        "${patch.pitchOffsetSemitones},${patch.lengthMultiplier},${patch.chorus},${patch.reverb},${patch.brightness},${patch.drive}"

    /** Liefert den Standardklang, wenn [text] nicht lesbar ist. */
    fun decodePatch(text: String): SynthPatch {
        val parts = text.split(",").map { it.toFloatOrNull() ?: return SynthPatch() }
        if (parts.size < 6) return SynthPatch()
        return SynthPatch(
            pitchOffsetSemitones = parts[0],
            lengthMultiplier = parts[1],
            chorus = parts[2],
            reverb = parts[3],
            brightness = parts[4],
            drive = parts[5]
        )
    }

    /** Bibliothekseintrag: erste Zeile Speicherzeitpunkt, danach der Loop. */
    fun encodeEntry(entry: LibraryLoop): String = "${entry.savedAt}\n${encode(entry.loop)}"

    fun decodeEntry(name: String, text: String): LibraryLoop? {
        val savedAt = text.substringBefore('\n').toLongOrNull() ?: return null
        return decode(text.substringAfter('\n'))?.let { LibraryLoop(name, savedAt, it) }
    }
}
