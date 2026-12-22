package com.example.loopsynth

/**
 * Ob der Playhead beim Weg von [oldX] nach [rawNewX] (>= 1 nach dem Taktende) auf [nodeX] trifft.
 * Der Startpunkt zählt mit, der Endpunkt nicht: So erklingt auch ein Ton auf Position 0 beim ersten Start.
 */
internal fun isNodeCrossed(nodeX: Float, oldX: Float, rawNewX: Float): Boolean =
    if (rawNewX >= 1f) nodeX >= oldX || nodeX < rawNewX - 1f
    else nodeX >= oldX && nodeX < rawNewX
