package com.example.loopsynth.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tan

internal const val RATE = AudioEngine.SAMPLE_RATE.toFloat()
internal const val TWO_PI = (2.0 * PI).toFloat()

/** Phasen-Oszillator; [frequency] in Hz darf sich mit jedem Sample ändern. */
internal class Oscillator(private var phase: Float = 0f) {
    private fun advance(frequency: Float): Float {
        val step = (frequency / RATE).coerceIn(0f, 0.49f)
        phase += step
        if (phase >= 1f) phase -= 1f
        return step
    }

    fun sine(frequency: Float, modulation: Float = 0f): Float {
        advance(frequency)
        return fastSin(phase + modulation / TWO_PI)
    }

    fun triangle(frequency: Float): Float {
        advance(frequency)
        return 4f * abs(phase - 0.5f) - 1f
    }

    /** Sägezahn ohne hörbares Aliasing (PolyBLEP). */
    fun saw(frequency: Float): Float {
        val step = advance(frequency)
        return 2f * phase - 1f - smoothEdge(phase, step)
    }

    fun square(frequency: Float): Float {
        val step = advance(frequency)
        val half = if (phase < 0.5f) phase + 0.5f else phase - 0.5f
        return (if (phase < 0.5f) 1f else -1f) + smoothEdge(phase, step) - smoothEdge(half, step)
    }

    private fun smoothEdge(phase: Float, step: Float): Float = when {
        step <= 0f -> 0f
        phase < step -> (phase / step).let { it + it - it * it - 1f }
        phase > 1f - step -> ((phase - 1f) / step).let { it * it + it + it + 1f }
        else -> 0f
    }
}

/** Filter mit einstellbarer Resonanz (State-Variable, Zavalishin-Bauform); stabil bei schnellen Änderungen. */
internal class Filter {
    private var state1 = 0f
    private var state2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var a3 = 0f
    private var damping = 0f

    /** @param resonance 0 (keine) bis 1 (kurz vor der Selbstschwingung). */
    fun set(cutoff: Float, resonance: Float = 0.3f) {
        val g = tan(PI.toFloat() * cutoff.coerceIn(20f, RATE * 0.45f) / RATE)
        damping = 2f - 1.9f * resonance
        a1 = 1f / (1f + g * (g + damping))
        a2 = g * a1
        a3 = g * a2
    }

    private inline fun process(input: Float, output: (band: Float, low: Float) -> Float): Float {
        val v3 = input - state2
        val band = a1 * state1 + a2 * v3
        val low = state2 + a2 * state1 + a3 * v3
        state1 = 2f * band - state1
        state2 = 2f * low - state2
        return output(band, low)
    }

    fun low(input: Float): Float = process(input) { _, low -> low }
    fun high(input: Float): Float = process(input) { band, low -> input - damping * band - low }
    fun band(input: Float): Float = process(input) { band, _ -> band * damping }
}

/** Abklingen auf 1/e nach [seconds]. */
internal fun decay(time: Float, seconds: Float): Float {
    // exp(x) als (1 + x/256)^256: auf 1 % genau und viel schneller als exp()
    var value = 1f - time / seconds / 256f
    if (value <= 0f) return 0f
    repeat(8) { value *= value }
    return value
}

/** Sinus einer Phase in Umdrehungen; auf 0,1 % genau und viel schneller als sin(). */
internal fun fastSin(turns: Float): Float {
    val x = turns - floor(turns + 0.5f)
    val y = 16f * x * (0.5f - abs(x))
    return 0.225f * (y * abs(y) - y) + y
}

/** Weiches Einsetzen in [seconds], damit nichts knackt. */
internal fun attack(time: Float, seconds: Float): Float = if (time >= seconds) 1f else time / seconds

internal fun semitones(value: Float): Float = 2f.pow(value / 12f)

/** Verzögerungsleitung mit Zwischenwerten. */
internal class DelayLine(size: Int) {
    private val buffer = FloatArray(size)
    private var position = 0

    fun write(value: Float) {
        buffer[position] = value
        if (++position == buffer.size) position = 0
    }

    /** Wert vor [delay] Samples (mindestens 1). */
    fun read(delay: Float): Float {
        var index = position - delay
        if (index < 0f) index += buffer.size
        val first = index.toInt()
        val next = if (first + 1 >= buffer.size) 0 else first + 1
        val current = buffer[if (first >= buffer.size) 0 else first]
        return current + (index - first) * (buffer[next] - current)
    }
}
