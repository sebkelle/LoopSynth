package com.example.loopsynth

/**
 * Ob der Playhead beim Weg von [oldX] in Takt [playBar] nach [rawNewX] (>= 1: Übergang in [nextBar])
 * auf einen Ton trifft. Der Startpunkt zählt mit, der Endpunkt nicht: So erklingt auch ein Ton auf
 * Position 0 beim ersten Start.
 */
internal fun isNodeCrossed(
    nodeX: Float,
    nodeBar: Int,
    oldX: Float,
    rawNewX: Float,
    playBar: Int = 0,
    nextBar: Int = 0
): Boolean =
    (nodeBar == playBar && nodeX >= oldX && nodeX < rawNewX) ||
        (nodeBar == nextBar && nodeX < rawNewX - 1f)

/** Anteil des ersten 16tels an einem 8tel je Swing-Stufe (gerade, leicht, stark). */
internal val SWING_RATIOS = floatArrayOf(0.5f, 0.57f, 0.64f)

/** Rasterposition [0..1) → Zeitposition im Takt: Das zweite 16tel jedes 8tels kommt später. */
internal fun gridToTime(x: Float, swing: Int): Float = warpEighths(x, 0.5f, SWING_RATIOS[swing])

/** Umkehrung von [gridToTime]. */
internal fun timeToGrid(time: Float, swing: Int): Float = warpEighths(time, SWING_RATIOS[swing], 0.5f)

private fun warpEighths(x: Float, from: Float, to: Float): Float {
    val eighths = x * 8f
    val whole = kotlin.math.floor(eighths)
    val part = eighths - whole
    val warped = if (part < from) part / from * to else to + (part - from) / (1f - from) * (1f - to)
    return (whole + warped) / 8f
}
