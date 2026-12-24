package com.example.loopsynth.audio

import com.example.loopsynth.music.Sound
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

private const val BLOCK = AudioEngine.BLOCK_FRAMES

/** Linker und rechter Kanal eines Blocks. */
internal class StereoBuffer {
    val left = FloatArray(BLOCK)
    val right = FloatArray(BLOCK)

    fun clear() {
        left.fill(0f)
        right.fill(0f)
    }
}

/** Klangregelung einer Spur: Drive, Klangfarbe, Chorus, Lautstärke und Platz im Stereobild. */
internal class Channel(pan: Float) {
    val buffer = StereoBuffer()
    var isActive = false
    private val toneLeft = Filter()
    private val toneRight = Filter()
    private val chorusLeft = DelayLine(2048)
    private val chorusRight = DelayLine(2048)
    private var lfo = 0f
    private var volume = -1f
    private val gainLeft = sqrt((1f - pan) / 2f) * SQRT_2
    private val gainRight = sqrt((1f + pan) / 2f) * SQRT_2

    /** Bearbeitet den Puffer; Lautstärke-Änderungen laufen über einen Block, damit nichts knackt. */
    fun process(sound: Sound, targetVolume: Float) {
        val left = buffer.left
        val right = buffer.right
        if (sound.drive > 0f) {
            val gain = 1f + sound.drive * sound.drive * 24f
            val makeUp = 0.5f / tanh(0.5f * gain)
            for (i in 0 until BLOCK) {
                left[i] = tanh(left[i] * gain) * makeUp
                right[i] = tanh(right[i] * gain) * makeUp
            }
        }
        if (sound.brightness < 0.99f) {
            val cutoff = 250f * 2f.pow(sound.brightness * 6.5f)
            toneLeft.set(cutoff, 0.31f)
            toneRight.set(cutoff, 0.31f)
            for (i in 0 until BLOCK) {
                left[i] = toneLeft.low(left[i])
                right[i] = toneRight.low(right[i])
            }
        }
        if (sound.chorus > 0f) chorus(sound.chorus)
        if (volume < 0f) volume = targetVolume
        val step = (targetVolume - volume) / BLOCK
        for (i in 0 until BLOCK) {
            volume += step
            left[i] *= volume * gainLeft
            right[i] *= volume * gainRight
        }
        volume = targetVolume
    }

    private fun chorus(amount: Float) {
        val left = buffer.left
        val right = buffer.right
        for (i in 0 until BLOCK) {
            lfo += 0.7f / RATE
            if (lfo >= 1f) lfo -= 1f
            chorusLeft.write(left[i])
            chorusRight.write(right[i])
            val swing = sin(TWO_PI * lfo)
            val wetLeft = chorusLeft.read((0.012f + 0.003f * swing) * RATE)
            val wetRight = chorusRight.read((0.015f - 0.003f * swing) * RATE)
            val dry = 1f - 0.3f * amount
            left[i] = left[i] * dry + wetLeft * amount * 0.7f
            right[i] = right[i] * dry + wetRight * amount * 0.7f
        }
    }

    private companion object {
        const val SQRT_2 = 1.41421356f
    }
}

/** Dichter Stereo-Hall (Schroeder/Moorer mit gedämpften Kammfiltern und Allpässen). */
internal class Reverb {
    private class Comb(size: Int) {
        private val buffer = FloatArray(size)
        private var position = 0
        private var damped = 0f

        fun process(input: Float): Float {
            val output = buffer[position]
            damped = output * 0.65f + damped * 0.35f
            buffer[position] = input + damped * 0.83f
            if (++position == buffer.size) position = 0
            return output
        }
    }

    private class AllPass(size: Int) {
        private val buffer = FloatArray(size)
        private var position = 0

        fun process(input: Float): Float {
            val delayed = buffer[position]
            buffer[position] = input + delayed * 0.5f
            if (++position == buffer.size) position = 0
            return delayed - input
        }
    }

    private class Side(spread: Int) {
        val combs = Array(COMBS.size) { Comb(scaled(COMBS[it] + spread)) }
        val allPasses = Array(ALL_PASSES.size) { AllPass(scaled(ALL_PASSES[it] + spread)) }

        fun process(input: Float): Float {
            var sum = 0f
            for (comb in combs) sum += comb.process(input)
            for (allPass in allPasses) sum = allPass.process(sum)
            return sum
        }

        private fun scaled(size: Int) = (size * RATE / 44100f).toInt()
    }

    private val left = Side(0)
    private val right = Side(23)
    private val lowCut = Filter().apply { set(180f, 0.3f) }
    private var quietBlocks = Int.MAX_VALUE

    /** Addiert den Hall von [input] zu [output]. */
    fun process(input: FloatArray, output: StereoBuffer) {
        if (input.any { abs(it) > SILENCE }) quietBlocks = 0 else if (quietBlocks > TAIL_BLOCKS) return else quietBlocks++
        for (i in 0 until BLOCK) {
            // Bässe bleiben trocken, sonst verschwimmt der Mix
            val sample = lowCut.high(input[i]) * 0.055f
            output.left[i] += left.process(sample)
            output.right[i] += right.process(sample)
        }
    }

    private companion object {
        val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALL_PASSES = intArrayOf(556, 441, 341, 225)
    }
}

/** Echo im Tempo: springt im Abstand einer punktierten Achtel zwischen links und rechts. */
internal class Echo {
    private val left = DelayLine((RATE * 1.01f).toInt())
    private val right = DelayLine((RATE * 1.01f).toInt())
    private val toneLeft = Filter()
    private val toneRight = Filter()
    private var delay = 0f
    private var quietBlocks = Int.MAX_VALUE

    init {
        toneLeft.set(3500f, 0.2f)
        toneRight.set(3500f, 0.2f)
    }

    fun process(input: FloatArray, output: StereoBuffer, bpm: Int) {
        if (input.any { abs(it) > SILENCE }) quietBlocks = 0 else if (quietBlocks > TAIL_BLOCKS) return else quietBlocks++
        val target = minOf(45f / bpm, 1f) * RATE
        if (delay == 0f) delay = target
        for (i in 0 until BLOCK) {
            delay += (target - delay) * 0.0002f
            val fromLeft = left.read(delay)
            val fromRight = right.read(delay)
            left.write(input[i] + toneLeft.low(fromRight) * 0.45f)
            right.write(toneRight.low(fromLeft) * 0.75f)
            output.left[i] += fromLeft
            output.right[i] += fromRight
        }
    }
}

/** Dumpfer Klang wie unter Wasser. */
internal class Underwater {
    private val left = Filter()
    private val right = Filter()
    private var amount = 0f

    /** Blendet weich ein und aus. */
    fun process(buffer: StereoBuffer, isOn: Boolean) {
        val target = if (isOn) 1f else 0f
        if (amount == 0f && !isOn) return
        amount += (target - amount) * 0.25f
        if (abs(target - amount) < 0.01f) amount = target
        val cutoff = 18000f * (420f / 18000f).pow(amount)
        left.set(cutoff, 0.55f)
        right.set(cutoff, 0.55f)
        for (i in 0 until BLOCK) {
            buffer.left[i] = left.low(buffer.left[i]) * (1f + 0.3f * amount)
            buffer.right[i] = right.low(buffer.right[i]) * (1f + 0.3f * amount)
        }
    }
}

/** Fängt Spitzen vorausschauend ab, ohne den übrigen Klang zu verzerren. */
internal class Limiter {
    private val left = FloatArray(LOOK_AHEAD)
    private val right = FloatArray(LOOK_AHEAD)
    private val peaks = FloatArray(LOOK_AHEAD)
    private var position = 0
    private var gain = 1f

    fun process(buffer: StereoBuffer) {
        for (i in 0 until BLOCK) {
            val outLeft = left[position]
            val outRight = right[position]
            left[position] = buffer.left[i]
            right[position] = buffer.right[i]
            peaks[position] = max(abs(buffer.left[i]), abs(buffer.right[i]))
            if (++position == LOOK_AHEAD) position = 0

            var peak = 0f
            for (value in peaks) if (value > peak) peak = value
            val target = if (peak > CEILING) CEILING / peak else 1f
            gain += (target - gain) * if (target < gain) ATTACK else RELEASE
            buffer.left[i] = (outLeft * gain).coerceIn(-CEILING, CEILING)
            buffer.right[i] = (outRight * gain).coerceIn(-CEILING, CEILING)
        }
    }

    companion object {
        /** Verzögerung in Samples (gut 1 ms). */
        const val LOOK_AHEAD = 64
        private const val CEILING = 0.97f
        private val ATTACK = 1f - exp(-5f / LOOK_AHEAD)
        private val RELEASE = 1f - exp(-1f / (0.12f * RATE))
    }
}

private const val SILENCE = 1e-5f

/** So lange (rund 5 s) laufen Hall und Echo nach dem letzten Ton weiter. */
private const val TAIL_BLOCKS = 940
