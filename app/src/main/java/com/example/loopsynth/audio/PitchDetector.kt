package com.example.loopsynth.audio

import kotlin.math.log2
import kotlin.math.round
import kotlin.math.sqrt

private const val WINDOW = 2048
private const val LOWEST_HZ = 70f
private const val HIGHEST_HZ = 1000f
private const val MIN_CLARITY = 0.88f
private const val C4_HZ = 261.63f

/**
 * Grundfrequenz eines gesungenen oder gespielten Tons, oder null bei Geräuschen ohne klare Tonhöhe.
 * Vergleicht den Klang mit sich selbst in wachsendem Abstand (normierte Autokorrelation).
 */
internal fun detectPitch(data: FloatArray, rate: Int): Float? {
    val lags = (rate / HIGHEST_HZ).toInt()..(rate / LOWEST_HZ).toInt()
    if (data.size < WINDOW + lags.last + 1) return null
    val pitches = (1..5).mapNotNull { part ->
        pitchAt(data, (data.size - WINDOW - lags.last - 1) * part / 6, rate, lags)
    }
    // Nur wenn sich mehrere Stellen einig sind, war es wirklich ein Ton
    val median = pitches.sorted().getOrNull(pitches.size / 2) ?: return null
    return median.takeIf { pitches.count { p -> kotlin.math.abs(12 * log2(p / median)) < 0.7f } >= 3 }
}

private fun pitchAt(data: FloatArray, start: Int, rate: Int, lags: IntRange): Float? {
    fun similarity(lag: Int): Float {
        var product = 0f
        var energy = 1e-6f
        var shifted = 1e-6f
        for (i in start until start + WINDOW step 2) {
            product += data[i] * data[i + lag]
            energy += data[i] * data[i]
            shifted += data[i + lag] * data[i + lag]
        }
        return product / sqrt(energy * shifted)
    }

    val values = FloatArray(lags.last + 2)
    for (lag in lags.first - 1..lags.last + 1) values[lag] = similarity(lag)
    val peaks = lags.filter { values[it] >= values[it - 1] && values[it] > values[it + 1] && values[it] > MIN_CLARITY }
    val best = peaks.maxOfOrNull { values[it] } ?: return null
    // Vielfache der Periode passen genauso gut; die kürzeste ist der Grundton
    val lag = peaks.first { values[it] > best - 0.05f }
    val before = values[lag - 1]
    val after = values[lag + 1]
    val offset = 0.5f * (before - after) / (before - 2 * values[lag] + after)
    return rate / (lag + offset)
}

/** Kleinste Verschiebung in Halbtönen, die [frequency] zu einem C macht (-6..6). */
internal fun halfStepsToC(frequency: Float): Float {
    val aboveC = 12 * log2(frequency / C4_HZ)
    return 12 * round(aboveC / 12) - aboveC
}
