package com.example.loopsynth.audio

import com.example.loopsynth.music.Scale
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Tuning
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

internal const val TWO_PI = (2.0 * PI).toFloat()

/** Was sich alle Stimmen teilen: Bandgeschwindigkeit (Tape-Stop) und Rauschquelle. */
internal class VoiceContext(val random: Random = Random.Default) {
    var tapeSpeed = 1f
}

internal interface Voice {
    val isFinished: Boolean
    val sound: Sound

    /** Frame im ersten Block, ab dem die Stimme erklingt. */
    var startOffset: Int

    /** Spurlautstärke. */
    var gain: Float
    fun nextSample(): Float
}

internal abstract class BaseVoice(override val sound: Sound, private val context: VoiceContext) : Voice {
    override var startOffset = 0
    override var gain = 1f
    private var lpState = 0.0f
    private var chorusBuffer: FloatArray? = null
    private var chorusWritePos = 0
    private var chorusLfoPhase = 0.0f

    abstract fun generateRawSample(): Float

    override fun nextSample(): Float {
        if (isFinished) return 0.0f

        var sample = generateRawSample()

        // 1. Soft-clipping Drive
        if (sound.drive > 0.0f) {
            sample = tanh(sample * (1.0f + (sound.drive * 4.0f)))
        }

        // 2. Brightness 1-Pole Low-Pass Filter
        val alpha = (0.04f + (sound.brightness.coerceIn(0.0f, 1.0f) * 0.96f)).coerceIn(0.01f, 1.0f)
        lpState += alpha * (sample - lpState)
        sample = lpState

        // 3. Chorus (15ms delay ~662 samples + 1.5Hz LFO modulation)
        if (sound.chorus > 0.0f) {
            var buf = chorusBuffer
            if (buf == null) {
                buf = FloatArray(1024)
                chorusBuffer = buf
            }
            buf[chorusWritePos] = sample

            val tapeSpeed = context.tapeSpeed
            chorusLfoPhase += (TWO_PI * 1.5f * tapeSpeed) / AudioEngine.SAMPLE_RATE
            if (chorusLfoPhase >= TWO_PI) chorusLfoPhase -= TWO_PI

            val lfoMod = sin(chorusLfoPhase) * 15.0f
            val delaySamples = 661.5f + lfoMod

            var readPosFloat = chorusWritePos.toFloat() - delaySamples
            while (readPosFloat < 0f) readPosFloat += 1024f
            val rIdx1 = readPosFloat.toInt() % 1024
            val rIdx2 = (rIdx1 + 1) % 1024
            val frac = readPosFloat - readPosFloat.toInt()
            val delayedSample = buf[rIdx1] + (frac * (buf[rIdx2] - buf[rIdx1]))

            chorusWritePos = (chorusWritePos + 1) % 1024
            sample += delayedSample * sound.chorus * 0.6f
        }

        return sample
    }
}

/**
 * Voice playback for recorded custom microphone samples (instruments 7..10).
 * Uses linear interpolation to adjust playback rate based on pitch and pitch offset.
 */
internal class CustomSampleVoice(
    private val sample: FloatArray,
    normalizedPitch: Float,
    private val intensity: Float,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val basePlaybackRate = (0.5f + (normalizedPitch.coerceIn(0.0f, 1.0f) * 1.5f)) * pitchFactor
    private var position = 0.0f

    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)
    private val maxPosition = (sample.size * lenMult).coerceAtMost(sample.size.toFloat())

    override val isFinished: Boolean
        get() = (position >= maxPosition) || (position >= sample.size)

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val index = position.toInt()
        val fraction = position - index

        val currentVal = sample[index]
        val nextVal = if ((index + 1) < sample.size) sample[index + 1] else 0.0f
        val interpolated = currentVal + (fraction * (nextVal - currentVal))

        val tapeSpeed = context.tapeSpeed
        position += basePlaybackRate * tapeSpeed
        return interpolated * intensity
    }
}

/**
 * Instrument 0: Kick / Sub
 */
internal class KickVoice(
    normalizedPitch: Float,
    private val intensity: Float,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val startFreq = (60.0f + (normalizedPitch * 260.0f)) * pitchFactor
    private val endFreq = (30.0f + (normalizedPitch * 50.0f)) * pitchFactor
    private val pitchDecaySpeed = (20.0f + ((1.0f - normalizedPitch) * 12.0f)) / lenMult

    private var phase = 0.0f
    private var timeSeconds = 0.0f
    private val totalDurationSec = (0.35f - (normalizedPitch * 0.12f)) * lenMult

    private val ampDecayRate = (10.0f + ((1.0f - intensity) * 6.0f)) / lenMult

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds
        val progress = (t / totalDurationSec).coerceIn(0.0f, 1.0f)

        val currentFreq = (endFreq + ((startFreq - endFreq) * exp(-t * pitchDecaySpeed))) * tapeSpeed

        phase += (TWO_PI * currentFreq) / AudioEngine.SAMPLE_RATE
        if (phase >= TWO_PI) phase -= TWO_PI

        val ampEnvelope = exp(-t * ampDecayRate) * (1.0f - (progress * progress))

        val click = if ((t < 0.0027f) && (intensity > 0.5f)) {
            ((context.random.nextFloat() * 2.0f) - 1.0f) * (1.0f - (t / 0.0027f)) * 0.3f * intensity
        } else 0.0f

        val rawSample = (sin(phase) * ampEnvelope * intensity * 1.2f) + click

        val output = if (intensity > 0.7f) {
            tanh(rawSample * (1.0f + ((intensity - 0.7f) * 1.5f)))
        } else {
            rawSample
        }

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return output
    }
}

/**
 * Instrument 1: Snare / Percussion
 */
internal class SnareVoice(
    normalizedPitch: Float,
    private val intensity: Float,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val bodyStartFreq = (120.0f + (normalizedPitch * 300.0f)) * pitchFactor
    private val bodyEndFreq = (60.0f + (normalizedPitch * 140.0f)) * pitchFactor

    private var bodyPhase = 0.0f
    private var hpLastInput = 0.0f
    private var hpLastOutput = 0.0f
    private var lpOutput = 0.0f

    private var timeSeconds = 0.0f
    private val totalDurationSec = (0.28f - (normalizedPitch * 0.10f)) * lenMult

    private val hpAlpha = (0.40f + (normalizedPitch * 0.45f)).coerceIn(0.05f, 0.95f)
    private val lpAlpha = (0.15f + (intensity * 0.75f)).coerceIn(0.05f, 0.95f)

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds

        val currentFreq = (bodyEndFreq + ((bodyStartFreq - bodyEndFreq) * exp(-t * (30.0f / lenMult)))) * tapeSpeed
        bodyPhase += (TWO_PI * currentFreq) / AudioEngine.SAMPLE_RATE
        if (bodyPhase >= TWO_PI) bodyPhase -= TWO_PI
        val bodySample = sin(bodyPhase) * exp(-t * (22.0f / lenMult)) * 0.6f

        val rawNoise = context.random.nextFloat() * 2.0f - 1.0f
        val hpNoise = hpAlpha * (hpLastOutput + rawNoise - hpLastInput)
        hpLastInput = rawNoise
        hpLastOutput = hpNoise

        lpOutput += lpAlpha * (hpNoise - lpOutput)

        val noiseEnvelope = exp(-t * ((16.0f + (1.0f - intensity) * 14.0f) / lenMult))
        val noiseSample = lpOutput * noiseEnvelope * 0.7f * intensity

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return (bodySample * (1.1f - intensity * 0.3f) + noiseSample) * intensity * 0.95f
    }
}

/**
 * Instrument 2: Hi-Hat
 */
internal class HiHatVoice(
    normalizedPitch: Float,
    private val intensity: Float,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private var hpLastInput = 0.0f
    private var hpLastOutput = 0.0f

    private val durationSec = (0.04f + (normalizedPitch * 0.31f)) * lenMult
    private val decayRate = (75.0f - (normalizedPitch * 58.0f)) / lenMult

    private val hpAlpha = (0.72f + (normalizedPitch * 0.16f) * pitchFactor).coerceIn(0.2f, 0.98f)

    private var timeSeconds = 0.0f

    override val isFinished: Boolean
        get() = timeSeconds >= durationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds

        val rawNoise = context.random.nextFloat() * 2.0f - 1.0f

        val hpNoise = hpAlpha * (hpLastOutput + rawNoise - hpLastInput)
        hpLastInput = rawNoise
        hpLastOutput = hpNoise

        val ampEnvelope = exp(-t * decayRate)

        val output = hpNoise * ampEnvelope * intensity * 0.75f

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return output
    }
}

/**
 * Instrument 3: Warm Bass
 */
internal class WarmBassVoice(
    degree: Int,
    private val intensity: Float,
    scale: Scale,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val baseFreq = (Tuning.frequency(scale, degree) / 2.0f) * pitchFactor

    private var phase = 0.0f
    private var lpOutput = 0.0f
    private var timeSeconds = 0.0f
    private val totalDurationSec = 0.55f * lenMult

    private val baseCutoffAlpha = (0.03f + intensity * intensity * 0.35f).coerceAtMost(0.8f)

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds
        val currentFreq = baseFreq * tapeSpeed

        phase += TWO_PI * currentFreq / AudioEngine.SAMPLE_RATE
        if (phase >= TWO_PI) phase -= TWO_PI

        val sineWave = sin(phase)
        val normPhase = phase / TWO_PI
        val triWave = 2.0f * abs(2.0f * (normPhase - kotlin.math.floor(normPhase + 0.5f))) - 1.0f

        val sineWeight = 0.8f - intensity * 0.4f
        val triWeight = 0.2f + intensity * 0.4f
        val rawSample = sineWave * sineWeight + triWave * triWeight

        val filterEnv = exp(-t * (6.0f / lenMult)) * intensity * 0.25f
        val currentAlpha = (baseCutoffAlpha + filterEnv).coerceIn(0.02f, 0.9f)

        lpOutput += currentAlpha * (rawSample - lpOutput)

        val attack = (t / 0.006f).coerceAtMost(1.0f)
        val decay = exp(-t * ((3.5f + (1.0f - intensity) * 3.0f) / lenMult))
        val ampEnvelope = attack * decay

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return lpOutput * ampEnvelope * intensity * 0.9f
    }
}

/**
 * Instrument 4: Pluck-Synth
 */
internal class CosmicPluckVoice(
    degree: Int,
    private val intensity: Float,
    scale: Scale,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val fundamentalFreq = Tuning.frequency(scale, degree) * pitchFactor
    private val detunedFreq = fundamentalFreq * 1.004f

    private var phase1 = 0.0f
    private var phase2 = 0.0f
    private var phase3 = 0.0f
    private var phase4 = 0.0f
    private var phaseDetune = 0.0f

    private var lpOutput = 0.0f
    private var timeSeconds = 0.0f
    private val totalDurationSec = 0.65f * lenMult

    private val filterAlpha = (0.05f + intensity * intensity * 0.80f).coerceIn(0.04f, 0.92f)

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds
        val f1 = fundamentalFreq * tapeSpeed
        val fd = detunedFreq * tapeSpeed

        phase1 += TWO_PI * f1 / AudioEngine.SAMPLE_RATE
        if (phase1 >= TWO_PI) phase1 -= TWO_PI

        phase2 += TWO_PI * (f1 * 2.0f) / AudioEngine.SAMPLE_RATE
        if (phase2 >= TWO_PI) phase2 -= TWO_PI

        phase3 += TWO_PI * (f1 * 3.0f) / AudioEngine.SAMPLE_RATE
        if (phase3 >= TWO_PI) phase3 -= TWO_PI

        phase4 += TWO_PI * (f1 * 4.0f) / AudioEngine.SAMPLE_RATE
        if (phase4 >= TWO_PI) phase4 -= TWO_PI

        phaseDetune += TWO_PI * fd / AudioEngine.SAMPLE_RATE
        if (phaseDetune >= TWO_PI) phaseDetune -= TWO_PI

        val env1 = exp(-t * (3.0f / lenMult))
        val env2 = exp(-t * (6.0f / lenMult))
        val env3 = exp(-t * (10.0f / lenMult))
        val env4 = exp(-t * (15.0f / lenMult))

        val h1 = sin(phase1) * env1 * 0.55f
        val h2 = sin(phase2) * env2 * 0.25f * intensity
        val h3 = sin(phase3) * env3 * 0.15f * intensity
        val h4 = sin(phase4) * env4 * 0.08f * intensity
        val shimmer = sin(phaseDetune) * env1 * 0.15f * intensity

        val rawSample = h1 + h2 + h3 + h4 + shimmer

        lpOutput += filterAlpha * (rawSample - lpOutput)

        val attack = (t / 0.003f).coerceAtMost(1.0f)
        val output = lpOutput * attack * intensity * 0.85f

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return output
    }
}

/**
 * Instrument 5: Marimba / Xylophon
 */
internal class MarimbaVoice(
    degree: Int,
    private val intensity: Float,
    scale: Scale,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val baseFreq = Tuning.frequency(scale, degree) * pitchFactor

    private var phase1 = 0.0f
    private var phase4 = 0.0f

    private var timeSeconds = 0.0f
    private val totalDurationSec = 0.50f * lenMult

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds
        val f1 = baseFreq * tapeSpeed

        phase1 += TWO_PI * f1 / AudioEngine.SAMPLE_RATE
        if (phase1 >= TWO_PI) phase1 -= TWO_PI

        phase4 += TWO_PI * (f1 * 4.0f) / AudioEngine.SAMPLE_RATE
        if (phase4 >= TWO_PI) phase4 -= TWO_PI

        val envFundamental = exp(-t * ((6.5f + (1.0f - intensity) * 2.0f) / lenMult))
        val envOvertone = exp(-t * (38.0f / lenMult))

        val malletClick = if (t < 0.0025f) {
            (context.random.nextFloat() * 2.0f - 1.0f) * (1.0f - t / 0.0025f) * 0.25f
        } else 0.0f

        val fundamental = sin(phase1) * envFundamental * 0.7f
        val overtone4 = sin(phase4) * envOvertone * 0.35f * intensity

        val attack = (t / 0.0015f).coerceAtMost(1.0f)
        val output = (fundamental + overtone4 + malletClick) * attack * intensity * 0.9f

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return output
    }
}

/**
 * Instrument 6: Space-Pad / Bell
 */
internal class SpacePadVoice(
    degree: Int,
    private val intensity: Float,
    scale: Scale,
    sound: Sound,
    private val context: VoiceContext,
) : BaseVoice(sound, context) {

    private val pitchFactor = 2.0f.pow(sound.pitch / 12.0f)
    private val lenMult = sound.length.coerceIn(0.3f, 2.5f)

    private val baseFreq = Tuning.frequency(scale, degree) * pitchFactor
    private val detunedFreq = baseFreq * 1.005f + 0.4f

    private var phase1 = 0.0f
    private var phase2 = 0.0f
    private var lpOutput = 0.0f

    private var timeSeconds = 0.0f
    private val totalDurationSec = 1.50f * lenMult

    override val isFinished: Boolean
        get() = timeSeconds >= totalDurationSec

    override fun generateRawSample(): Float {
        if (isFinished) return 0.0f

        val tapeSpeed = context.tapeSpeed
        val t = timeSeconds
        val f1 = baseFreq * tapeSpeed
        val fd = detunedFreq * tapeSpeed

        phase1 += TWO_PI * f1 / AudioEngine.SAMPLE_RATE
        if (phase1 >= TWO_PI) phase1 -= TWO_PI

        phase2 += TWO_PI * fd / AudioEngine.SAMPLE_RATE
        if (phase2 >= TWO_PI) phase2 -= TWO_PI

        val fmModulation = sin(phase2) * 0.25f * intensity
        val sineWave1 = sin(phase1 + fmModulation)

        val normPhase2 = phase2 / TWO_PI
        val triWave2 = 2.0f * abs(2.0f * (normPhase2 - kotlin.math.floor(normPhase2 + 0.5f))) - 1.0f

        val rawMix = sineWave1 * 0.6f + triWave2 * 0.4f

        val lpAlpha = 0.25f + intensity * 0.35f
        lpOutput += lpAlpha * (rawMix - lpOutput)

        val attack = (1.0f - exp(-t * 22.0f))
        val release = exp(-t * (1.75f / lenMult))
        val ampEnvelope = attack * release

        val output = lpOutput * ampEnvelope * intensity * 0.75f

        timeSeconds += tapeSpeed / AudioEngine.SAMPLE_RATE.toFloat()
        return output
    }
}
