package com.example.loopsynth

/** Alles, was einen Loop ausmacht und den Neustart der App überleben soll. */
data class SavedLoop(
    val nodes: List<LoopNode>,
    val bars: Int,
    val bpm: Int,
    val scaleMode: Int,
    val swing: Int,
    val mutedInstruments: Set<Int>
)

/** Textformat für [SavedLoop]: Kopfzeile, danach eine Zeile pro Ton. */
object LoopStorage {
    private const val VERSION = "v1"

    fun encode(loop: SavedLoop): String = buildString {
        append(listOf(VERSION, loop.bars, loop.bpm, loop.scaleMode, loop.swing, loop.mutedInstruments.joinToString(",")).joinToString(";"))
        loop.nodes.forEach { append("\n${it.bar};${it.x};${it.y};${it.instrumentType};${it.intensity}") }
    }

    /** Liefert null, wenn [text] nicht lesbar ist. */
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
            nodes = lines.drop(1).map { line ->
                val f = line.split(";")
                LoopNode(
                    bar = f[0].toInt().also { require(it in 0 until bars) },
                    x = f[1].toFloat().coerceIn(0f, 0.99f),
                    y = f[2].toFloat().coerceIn(LoopViewModel.MIN_Y, LoopViewModel.MAX_Y),
                    instrumentType = f[3].toInt().also { require(it in 0..10) },
                    intensity = f[4].toFloat().coerceIn(LoopViewModel.MIN_INTENSITY, LoopViewModel.MAX_INTENSITY)
                )
            }
        )
    } catch (_: RuntimeException) {
        null
    }
}
