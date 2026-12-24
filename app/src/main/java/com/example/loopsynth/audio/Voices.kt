package com.example.loopsynth.audio

import com.example.loopsynth.music.Note
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Track
import com.example.loopsynth.music.Tuning
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/** Was sich alle Stimmen teilen: Bandgeschwindigkeit (Tape-Stop) und Rauschquelle. */
internal class VoiceContext(val random: Random = Random.Default) {
    var tapeSpeed = 1f
    fun noise(): Float = random.nextFloat() * 2f - 1f
}

/**
 * Ein klingender Ton. Unterklassen liefern in [sample] ein Sample zur Zeit [time].
 *
 * @param dampAfter Sekunden, nach denen ein ausklingender Ton abgedämpft wird.
 */
internal abstract class Voice(protected val context: VoiceContext, private val dampAfter: Float = Float.MAX_VALUE) {
    var startOffset = 0

    /** Sekunden seit dem Anschlag; mit gebremstem Band vergeht sie langsamer. */
    protected var time = 0f

    /** Unterschied zwischen links und rechts, für breite Klänge. */
    protected var side = 0f

    /** Spätestens dann ist der Ton verklungen. */
    protected abstract val duration: Float
    protected abstract fun sample(): Float

    private var fade = 1f
    private var fadeStep = 0f

    val hasStarted: Boolean get() = time > 0f
    val isFinished: Boolean get() = time >= duration || fade <= 0f || time - dampAfter > DAMP_SECONDS * 6f

    /** Lässt den Ton innerhalb weniger Millisekunden verstummen. */
    fun stop() {
        fadeStep = 1f / (0.006f * RATE)
    }

    /** Frequenz bei der aktuellen Bandgeschwindigkeit. */
    protected fun hz(frequency: Float): Float = frequency * context.tapeSpeed

    fun render(buffer: StereoBuffer) {
        val step = context.tapeSpeed / RATE
        val first = startOffset
        startOffset = 0
        for (i in first until AudioEngine.BLOCK_FRAMES) {
            if (isFinished) return
            val damping = if (time > dampAfter) decay(time - dampAfter, DAMP_SECONDS) else 1f
            val gain = fade * damping * min(1f, (duration - time) / END_FADE_SECONDS)
            val value = sample() * gain
            buffer.left[i] += value + side * gain
            buffer.right[i] += value - side * gain
            time += step
            fade -= fadeStep
        }
    }

    private companion object {
        const val END_FADE_SECONDS = 0.02f
        const val DAMP_SECONDS = 0.05f
    }
}

/** Anschlag eines Tons: Lautstärke und Höhe, wie sie die Klangerzeuger brauchen. */
internal class Strike(song: Song, note: Note, val sound: Sound) {
    /** Lautstärke; leise Töne werden etwas deutlicher leiser als ihr Zahlenwert. */
    val level = note.intensity * sqrt(note.intensity)
    val intensity = note.intensity
    val length = sound.length

    /** Eingestellte Haltezeit in Sekunden; null heißt: so lange, wie es für das Instrument typisch ist. */
    private val held = if (note.length == Note.NATURAL_LENGTH) null else note.length * 15f / song.bpm * length
    val dampAfter = held ?: Float.MAX_VALUE

    /** Haltezeit eines Instruments, das ohne Vorgabe [natural] Sekunden klingt. */
    fun gate(natural: Float): Float = held ?: (natural * length)

    /** Abklingzeit eines angeschlagenen Tons; lang gehaltene Töne verklingen langsamer. */
    fun ring(natural: Float): Float = max(natural * length, (held ?: 0f) / 2.5f)

    /** Höhe einer Trommel: 0 (tief) bis 1 (hoch). */
    val height = note.degree / (Song.DEGREES - 1f)
    val pitch = semitones(sound.pitch)
    val frequency = Tuning.frequency(song.scale, song.root, note.degree) * semitones(note.track.octave * 12f) * pitch
}

/** Baut die Stimme für [note]; null, wenn es für eine 🎙️-Spur noch keine Aufnahme gibt. */
internal fun createVoice(song: Song, note: Note, samples: SampleStore, context: VoiceContext): Voice? {
    val sound = song.sound(note.track)
    val strike = Strike(song, note, sound)
    return when (note.track) {
        Track.KICK -> Kick(strike, KickModel.entries[sound.variant], context)
        Track.SNARE -> if (sound.variant == 2) Clap(strike, context) else Snare(strike, isFat = sound.variant == 1, context)
        Track.HIHAT -> HiHat(strike, HiHatModel.entries[sound.variant], context)
        Track.BASS -> when (sound.variant) {
            0 -> WarmBass(strike, context)
            1 -> SawBass(strike, context)
            else -> SubBass(strike, context)
        }
        Track.SYNTH -> when (sound.variant) {
            0 -> Pluck(strike, context)
            1 -> Bell(strike, context)
            else -> Lead(strike, context)
        }
        Track.MARIMBA -> Mallet(strike, MalletModel.entries[sound.variant], context)
        Track.PAD -> if (sound.variant == 2) GlassPad(strike, context) else StringPad(strike, isBright = sound.variant == 1, context)
        Track.MIC1, Track.MIC2, Track.MIC3, Track.MIC4 -> {
            val sample = samples[note.track] ?: return null
            SamplePlayer(strike, sample, semitones(song.scale.semitone(note.degree) + Tuning.rootShift(song.root) - 12 + sample.tuning), context)
        }
    }
}

/**
 * @param base Grundfrequenz der tiefsten Tonlinie.
 * @param sweep Wievielfach höher der Anschlag beginnt; der hohe Anfang ist auch auf kleinen Lautsprechern hörbar.
 */
private enum class KickModel(
    val base: Float,
    val sweep: Float,
    val sweepSeconds: Float,
    val decaySeconds: Float,
    val punch: Float,
    val click: Float,
    val gain: Float
) {
    ROUND(48f, 6f, 0.022f, 0.14f, 1.8f, 0.5f, 0.85f),
    HARD(52f, 10f, 0.016f, 0.12f, 3.2f, 0.7f, 0.8f),
    LOFI(58f, 5f, 0.020f, 0.10f, 2.2f, 0.3f, 0.85f)
}

private class Kick(private val strike: Strike, private val model: KickModel, context: VoiceContext) : Voice(context) {
    private val base = model.base * (1f + 0.9f * strike.height) * strike.pitch
    private val body = Oscillator()
    private val clickFilter = Filter().apply { set(2600f + 1800f * strike.height, 0.4f) }
    private val seconds = model.decaySeconds * strike.length * (1f - 0.35f * strike.height)
    private var held = 0f
    private var holdPhase = 1f
    override val duration = seconds * 5f

    override fun sample(): Float {
        val frequency = base * (1f + model.sweep * decay(time, model.sweepSeconds))
        val wave = tanh(body.sine(hz(frequency)) * model.punch * attack(time, 0.0008f))
        val tone = (if (model == KickModel.LOFI) crush(wave) else wave) * decay(time, seconds)
        val click = clickFilter.band(context.noise()) * decay(time, 0.004f) * model.click * strike.intensity
        return (tone + click) * strike.level * model.gain
    }

    /** Alter Sampler: niedrige Abtastrate und grobe Stufen. */
    private fun crush(value: Float): Float {
        holdPhase += 9000f / RATE
        if (holdPhase >= 1f) {
            holdPhase -= 1f
            held = round(value * 12f) / 12f
        }
        return held
    }
}

private class Snare(private val strike: Strike, private val isFat: Boolean, context: VoiceContext) : Voice(context) {
    private val tune = (0.85f + 0.6f * strike.height) * strike.pitch * if (isFat) 0.78f else 1f
    private val low = Oscillator()
    private val high = Oscillator()
    private val rattle = Filter().apply { set((if (isFat) 1100f else 2200f) * (0.8f + 0.5f * strike.height), 0.25f) }
    private val top = Filter().apply { set(5000f + 9000f * strike.intensity, 0.3f) }
    private val seconds = (if (isFat) 0.15f else 0.095f) * strike.length * (1.1f - 0.3f * strike.height)
    override val duration = seconds * 6f

    override fun sample(): Float {
        val bend = 1f + 0.9f * decay(time, 0.012f)
        val drum = low.sine(hz(188f * tune * bend)) * decay(time, seconds * 0.7f) * 0.55f +
            high.sine(hz(331f * tune * bend)) * decay(time, seconds * 0.4f) * 0.35f
        val snap = top.low(rattle.high(context.noise())) * (decay(time, seconds) * 0.45f + decay(time, 0.006f) * 0.4f)
        val value = (drum + snap) * attack(time, 0.0006f)
        return (if (isFat) tanh(value * 2.2f) * 0.62f else value * 0.85f) * strike.level
    }
}

/** Mehrere Hände, die kurz nacheinander klatschen. */
private class Clap(private val strike: Strike, context: VoiceContext) : Voice(context) {
    private val hands = Filter().apply { set(1050f * (0.85f + 0.7f * strike.height) * strike.pitch, 0.72f) }
    private val air = Filter().apply { set(700f, 0.2f) }
    private val wide = Filter().apply { set(2300f, 0.5f) }
    private val seconds = 0.085f * strike.length
    override val duration = BURSTS * BURST_SECONDS + seconds * 6f

    override fun sample(): Float {
        val burst = min((time / BURST_SECONDS).toInt(), BURSTS)
        val since = time - burst * BURST_SECONDS
        val envelope = if (burst < BURSTS) decay(since, 0.0045f) else decay(since, seconds) * 0.85f
        val noise = context.noise()
        side = wide.band(context.noise()) * envelope * 0.3f * strike.level
        return air.high(hands.band(noise) * 2.4f + noise * 0.12f) * envelope * strike.level
    }

    private companion object {
        const val BURSTS = 3
        const val BURST_SECONDS = 0.0105f
    }
}

private enum class HiHatModel { METAL, FINE, SHAKER }

/** Die Tonhöhe bestimmt, wie offen das Becken ist. */
private class HiHat(private val strike: Strike, private val model: HiHatModel, context: VoiceContext) : Voice(context) {
    private val plates = Array(PLATES.size) { Oscillator(it / PLATES.size.toFloat()) }
    private val filter = Filter()
    private val second = Filter()
    private val seconds = (0.018f + 0.19f * strike.height * strike.height) * strike.length *
        if (model == HiHatModel.SHAKER) 1.6f else 1f
    override val duration = seconds * 7f + 0.02f

    init {
        val cutoff = when (model) {
            HiHatModel.METAL -> 7000f
            HiHatModel.FINE -> 8800f
            HiHatModel.SHAKER -> 5200f
        } * strike.pitch.coerceIn(0.4f, 1.7f)
        filter.set(cutoff, 0.35f)
        second.set(if (model == HiHatModel.SHAKER) cutoff * 1.5f else cutoff * 0.8f, 0.3f)
    }

    override fun sample(): Float {
        val noise = context.noise()
        val value = when (model) {
            HiHatModel.METAL -> {
                var metal = 0f
                for (i in PLATES.indices) metal += plates[i].square(hz(PLATES[i] * strike.pitch))
                second.high(filter.high(metal * 0.28f + noise * 0.35f)) * (decay(time, seconds) + decay(time, 0.004f) * 0.5f)
            }
            HiHatModel.FINE -> second.high(filter.high(noise)) * decay(time, seconds)
            HiHatModel.SHAKER -> second.band(filter.high(noise)) * attack(time, 0.014f) * decay(max(0f, time - 0.014f), seconds)
        }
        return value * strike.level * GAINS[model.ordinal]
    }

    private companion object {
        val PLATES = floatArrayOf(419f, 587f, 745f, 1047f, 1171f, 1601f)
        val GAINS = floatArrayOf(0.85f, 0.5f, 0.4f)
    }
}

/** Hüllkurve für gehaltene Töne: einschwingen, halten, ausklingen. */
private class Hold(private val attack: Float, private val gate: Float, private val release: Float) {
    val duration = gate + release * 6f
    fun level(time: Float): Float = attack(time, attack) * if (time < gate) 1f else decay(time - gate, release)
}

private class WarmBass(private val strike: Strike, context: VoiceContext) : Voice(context) {
    private val sine = Oscillator()
    private val saw = Oscillator()
    private val filter = Filter()
    private val hold = Hold(0.004f, strike.gate(0.30f), 0.05f)
    override val duration = hold.duration

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        // Obertöne machen die Tonhöhe auch dort hörbar, wo der Grundton fehlt
        filter.set(min(strike.frequency * 8f, 2000f) + 2200f * strike.intensity * decay(time, 0.06f), 0.35f)
        val value = sine.sine(frequency) * 0.4f + filter.low(saw.saw(frequency)) * 0.75f
        return tanh(value * 1.5f) * 0.52f * hold.level(time) * decay(time, strike.ring(0.7f)) * strike.level
    }
}

private class SawBass(private val strike: Strike, context: VoiceContext) : Voice(context) {
    private val saw = Oscillator()
    private val second = Oscillator(0.5f)
    private val sub = Oscillator()
    private val filter = Filter()
    private val hold = Hold(0.003f, strike.gate(0.26f), 0.04f)
    override val duration = hold.duration

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        filter.set(260f + (700f + 3200f * strike.intensity) * decay(time, 0.10f * strike.length), 0.68f)
        val wave = saw.saw(frequency) * 0.55f + second.square(frequency * 1.004f) * 0.3f
        val value = filter.low(wave) + sub.sine(frequency) * 0.4f
        return tanh(value * 1.4f) * 0.6f * hold.level(time) * strike.level
    }
}

/** Langer, tiefer Ton mit kurzem Anschlag, wie aus einer alten Drum-Maschine. */
private class SubBass(private val strike: Strike, context: VoiceContext) : Voice(context, strike.dampAfter) {
    private val body = Oscillator()
    private val seconds = strike.ring(0.42f)
    override val duration = seconds * 5f

    override fun sample(): Float {
        val bend = 1f + 1.6f * decay(time, 0.014f)
        val drive = 2.4f + 2.5f * decay(time, 0.09f)
        return tanh(body.sine(hz(strike.frequency * bend)) * drive + 0.25f) * 0.6f *
            decay(time, seconds) * attack(time, 0.002f) * strike.level
    }
}

private class Pluck(private val strike: Strike, context: VoiceContext) : Voice(context, strike.dampAfter) {
    private val first = Oscillator()
    private val second = Oscillator(0.3f)
    private val third = Oscillator(0.6f)
    private val filter = Filter()
    private val sideFilter = Filter()
    private val seconds = strike.ring(0.26f)
    override val duration = seconds * 5f

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        val cutoff = strike.frequency * 1.5f + (900f + 5200f * strike.intensity) * decay(time, 0.09f * strike.length)
        filter.set(cutoff, 0.45f)
        sideFilter.set(cutoff, 0.45f)
        val left = second.saw(frequency * 1.005f)
        val right = third.saw(frequency * 0.995f)
        val envelope = decay(time, seconds) * attack(time, 0.002f) * strike.level * 0.55f
        side = sideFilter.low(left - right) * envelope * 0.4f
        return filter.low(first.square(frequency) * 0.45f + (left + right) * 0.4f) * envelope
    }
}

/** FM-Glocke: Ein Oszillator verbiegt den anderen; das Metallische verklingt zuerst. */
private class Bell(private val strike: Strike, context: VoiceContext) : Voice(context, strike.dampAfter) {
    private val carrier = Oscillator()
    private val modulator = Oscillator()
    private val detuned = Oscillator()
    private val seconds = strike.ring(0.5f)
    override val duration = seconds * 5f

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        val metal = modulator.sine(frequency * 3f) * (0.5f + 2.2f * strike.intensity) * decay(time, seconds * 0.45f)
        val envelope = decay(time, seconds) * attack(time, 0.0015f) * strike.level * 0.42f
        side = detuned.sine(frequency * 2.004f) * envelope * 0.18f
        return carrier.sine(frequency, metal) * envelope
    }
}

private class Lead(private val strike: Strike, context: VoiceContext) : Voice(context) {
    private val saws = Array(3) { Oscillator(it * 0.31f) }
    private val filter = Filter()
    private val sideFilter = Filter()
    private val hold = Hold(0.008f, strike.gate(0.22f), 0.09f * strike.length)
    override val duration = hold.duration

    override fun sample(): Float {
        val vibrato = 1f + 0.004f * fastSin(5.5f * time) * attack(time, 0.25f)
        val frequency = hz(strike.frequency) * vibrato
        val cutoff = strike.frequency * 2f + 1200f + 3200f * strike.intensity * decay(time, 0.2f)
        filter.set(cutoff, 0.4f)
        sideFilter.set(cutoff, 0.4f)
        val left = saws[1].saw(frequency * 1.007f)
        val right = saws[2].saw(frequency * 0.993f)
        val envelope = hold.level(time) * strike.level * 0.27f
        side = sideFilter.low(left - right) * envelope * 0.5f
        return filter.low(saws[0].saw(frequency) + (left + right) * 0.6f) * envelope
    }
}

/**
 * Angeschlagene Stäbe schwingen in mehreren Obertönen, die unterschiedlich schnell verklingen.
 *
 * @param tremolo Lautstärkeschwankung zwischen links und rechts.
 */
private enum class MalletModel(
    val ratios: FloatArray,
    val levels: FloatArray,
    val seconds: FloatArray,
    val knock: Float,
    val tremolo: Float
) {
    WOOD(floatArrayOf(1f, 3.93f, 9.2f), floatArrayOf(0.8f, 0.46f, 0.2f), floatArrayOf(0.24f, 0.075f, 0.022f), 0.4f, 0f),
    VIBRAPHONE(floatArrayOf(1f, 4f, 10f), floatArrayOf(0.75f, 0.24f, 0.05f), floatArrayOf(0.85f, 0.36f, 0.07f), 0.15f, 0.35f),
    KALIMBA(floatArrayOf(1f, 3f, 5.95f), floatArrayOf(0.75f, 0.26f, 0.2f), floatArrayOf(0.36f, 0.16f, 0.05f), 0.3f, 0f)
}

private class Mallet(private val strike: Strike, private val model: MalletModel, context: VoiceContext) : Voice(context, strike.dampAfter) {
    private val bars = Array(3) { Oscillator() }
    private val knock = Filter().apply { set(1800f, 0.5f) }
    // Lange Stäbe klingen länger als kurze
    private val register = sqrt(262f / strike.frequency.coerceIn(100f, 1200f))
    private val scale = strike.ring(model.seconds[0]) / model.seconds[0] * register
    override val duration = model.seconds[0] * scale * 5f

    override fun sample(): Float {
        var value = 0f
        for (i in bars.indices) {
            val hardness = if (i == 0) 1f else 0.4f + 0.75f * strike.intensity
            value += bars[i].sine(hz(strike.frequency * model.ratios[i])) * model.levels[i] * hardness *
                decay(time, model.seconds[i] * scale)
        }
        value = value * attack(time, 0.001f) + knock.band(context.noise()) * model.knock * decay(time, 0.006f)
        value *= strike.level * 0.6f
        side = value * model.tremolo * fastSin(5f * time)
        return value
    }
}

/** Breite, langsam einschwingende Fläche aus verstimmten Sägezähnen. */
private class StringPad(private val strike: Strike, private val isBright: Boolean, context: VoiceContext) : Voice(context) {
    private val saws = Array(6) { Oscillator((it * 0.37f) % 1f) }
    private val filter = Filter()
    private val sideFilter = Filter()
    private val hold = Hold(if (isBright) 0.07f else 0.14f, strike.gate(1.1f), 0.28f * strike.length)
    override val duration = hold.duration

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        val sway = fastSin(0.4f * time)
        val cutoff = (if (isBright) 3400f else 1100f) * (0.7f + 0.5f * strike.intensity) * (1f + 0.25f * sway)
        filter.set(cutoff, 0.25f)
        sideFilter.set(cutoff, 0.25f)
        var left = 0f
        var right = 0f
        for (i in 0 until 3) {
            left += saws[i].saw(frequency * DETUNE[i])
            right += saws[i + 3].saw(frequency / DETUNE[i])
        }
        val envelope = hold.level(time) * strike.level * if (isBright) 0.15f else 0.2f
        side = sideFilter.low(left - right) * envelope * 0.5f
        return filter.low(left + right) * envelope * 0.5f
    }

    private companion object {
        val DETUNE = floatArrayOf(1.0008f, 1.0052f, 1.0101f)
    }
}

/** Gläserne Fläche aus reinen Tönen, die gegeneinander schweben. */
private class GlassPad(private val strike: Strike, context: VoiceContext) : Voice(context) {
    private val partials = Array(8) { Oscillator((it * 0.29f) % 1f) }
    private val hold = Hold(0.09f, strike.gate(1.1f), 0.4f * strike.length)
    override val duration = hold.duration

    override fun sample(): Float {
        val frequency = hz(strike.frequency)
        var left = 0f
        var right = 0f
        for (i in 0 until 4) {
            val shimmer = 0.65f + 0.35f * fastSin((0.9f + 0.7f * i) * time + i * 0.16f)
            val level = LEVELS[i] * if (i == 0) 1f else shimmer
            left += partials[i].sine(frequency * RATIOS[i] * 1.0025f) * level
            right += partials[i + 4].sine(frequency * RATIOS[i] * 0.9975f) * level
        }
        val envelope = hold.level(time) * strike.level * 0.2f
        side = (left - right) * envelope * 0.5f
        return (left + right) * envelope * 0.5f
    }

    private companion object {
        val RATIOS = floatArrayOf(1f, 2f, 3f, 5f)
        val LEVELS = floatArrayOf(1f, 0.55f, 0.4f, 0.22f)
    }
}

/** Spielt eine Aufnahme schneller oder langsamer ab; [speed] 1 ist die Originalhöhe. */
private class SamplePlayer(private val strike: Strike, sample: Sample, speed: Float, context: VoiceContext) : Voice(context, strike.dampAfter) {
    private val data = sample.data
    private val rate = speed * strike.pitch * MicRecorder.RATE / RATE
    private val seconds = data.size / rate / RATE
    private var position = 0f

    // Kürzer als 100 % blendet früher aus, länger geht nicht über die Aufnahme hinaus
    override val duration = seconds * min(1f, strike.length)

    override fun sample(): Float {
        val index = position.toInt()
        if (index >= data.size - 1) return 0f
        val value = data[index] + (position - index) * (data[index + 1] - data[index])
        position += rate * context.tapeSpeed
        return value * strike.level * 0.8f
    }
}
